package com.renea.arete_social.data.network.wifi

import android.content.Context
import android.util.Base64
import android.util.Log
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.feature.comunidades.ArchivoComunidad
import com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Gestor de transferencia de archivos pesados de comunidad a través de Wi-Fi LAN (TCP).
 * Evita la saturación del ancho de banda y las limitaciones de MTU del Bluetooth BLE.
 */
class GestorArchivosLan(
    private val context: Context,
    private val router: MessageRouter,
    private val miIdProveedor: () -> String?,
    private val esMiembroComunidad: (suspend (comunidadId: String, usuarioId: String) -> Boolean)? = null,
    ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO
) {
    companion object {
        private const val TAG = "GestorArchivosLan"
        const val CHAT_PREFIX = "com-files-lan:"
        private const val CHUNK_SIZE_BYTES = 8_000 // Espacio para dos capas de Base64 y la envoltura cifrada.
        private const val MAX_TOTAL_CHUNKS = 6_750 // ~54 MB
        private const val MAX_CONCURRENT_TRANSFERS = 16
        private const val MAX_BUFFER_BYTES = 64L * 1024 * 1024
        private const val CHUNK_TTL_MS = 60_000L       // 60 segundos antes de podar descargas incompletas
        private const val SOLICITUD_TTL_MS = 120_000L
        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{1,64}$")
        private val SHA256_REGEX = Regex("^[a-f0-9]{64}$")
        private val SOLO_LAN = setOf("wifi")
    }

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // Buffer de ensamblado aislado por remitente:comunidad:archivo
    private val bufferChunks = ConcurrentHashMap<String, ConcurrentHashMap<Int, ByteArray>>()
    private val totalChunksEsperados = ConcurrentHashMap<String, Int>()
    private val hashEsperado = ConcurrentHashMap<String, String>()
    private val ultimoChunkTimestamp = ConcurrentHashMap<String, Long>()
    private val descargasSolicitadas = ConcurrentHashMap<String, Long>()
    private var jobEscucha: kotlinx.coroutines.Job? = null

    fun iniciar() {
        if (jobEscucha?.isActive == true) return
        jobEscucha = scope.launch {
            router.todosLosPaquetesEntrantes()
                .filter { it.chatId.startsWith(CHAT_PREFIX) }
                .catch { Log.w(TAG, "Error en flujo de archivos LAN", it) }
                .collect { paquete -> procesarPaquete(paquete) }
        }
    }

    fun detener() {
        jobEscucha?.cancel()
        jobEscucha = null
        bufferChunks.clear()
        totalChunksEsperados.clear()
        hashEsperado.clear()
        ultimoChunkTimestamp.clear()
        descargasSolicitadas.clear()
    }

    private fun esIdSeguro(id: String): Boolean = SAFE_ID_REGEX.matches(id)

    private fun podarBuffersIncompletos() {
        val ahora = System.currentTimeMillis()
        val expirados = ultimoChunkTimestamp.filter { ahora - it.value > CHUNK_TTL_MS }.keys
        for (archId in expirados) {
            bufferChunks.remove(archId)
            totalChunksEsperados.remove(archId)
            hashEsperado.remove(archId)
            ultimoChunkTimestamp.remove(archId)
            Log.d(TAG, "Buffer incompleto podado por timeout: $archId")
        }
    }

    private suspend fun esAutorizado(comunidadId: String, remitenteId: String): Boolean {
        val verificador = esMiembroComunidad ?: return true
        return runCatching { verificador(comunidadId, remitenteId) }.getOrDefault(false)
    }

    private suspend fun procesarPaquete(paquete: PaqueteMesh) {
        val payload = paquete.contenido
        when {
            payload.startsWith("REQ_LIST:") -> {
                val comunidadId = payload.removePrefix("REQ_LIST:").trim()
                if (esIdSeguro(comunidadId) && esAutorizado(comunidadId, paquete.remitenteId)) {
                    responderListaArchivos(comunidadId, paquete.remitenteId)
                }
            }
            payload.startsWith("RESP_LIST:") -> {
                val resto = payload.removePrefix("RESP_LIST:")
                val primerSeparador = resto.indexOf(':')
                if (primerSeparador > 0) {
                    val comunidadId = resto.substring(0, primerSeparador)
                    val rawJson = resto.substring(primerSeparador + 1)
                    if (esIdSeguro(comunidadId) && esAutorizado(comunidadId, paquete.remitenteId)) {
                        procesarListaRecibida(comunidadId, rawJson)
                    }
                }
            }
            payload.startsWith("REQ_FILE:") -> {
                // REQ_FILE:<comunidadId>:<archivoId>
                val partes = payload.removePrefix("REQ_FILE:").split(':')
                if (partes.size >= 2) {
                    val comunidadId = partes[0]
                    val archivoId = partes[1]
                    if (esIdSeguro(comunidadId) && esIdSeguro(archivoId) && esAutorizado(comunidadId, paquete.remitenteId)) {
                        enviarArchivoEnChunks(comunidadId, archivoId, paquete.remitenteId)
                    }
                }
            }
            payload.startsWith("CHUNK_FILE:") -> {
                // CHUNK_FILE:<comunidadId>:<archivoId>:<chunkIndex>:<totalChunks>:<sha256>:<base64>
                val partes = payload.removePrefix("CHUNK_FILE:").split(':', limit = 6)
                if (partes.size == 6) {
                    val comunidadId = partes[0]
                    val archivoId = partes[1]
                    val chunkIndex = partes[2].toIntOrNull() ?: return
                    val totalChunks = partes[3].toIntOrNull() ?: return
                    val hash = partes[4]
                    if (esIdSeguro(comunidadId) && esIdSeguro(archivoId) && esAutorizado(comunidadId, paquete.remitenteId)) {
                        recibirChunk(paquete.remitenteId, comunidadId, archivoId, chunkIndex, totalChunks, hash, partes[5])
                    }
                }
            }
        }
    }

    /** Solicita el inventario de archivos de una comunidad a un peer por LAN. */
    fun solicitarListaArchivos(comunidadId: String, destinoPeerId: String) {
        val miId = miIdProveedor() ?: return
        val paquete = PaqueteMesh(
            id = UUID.randomUUID().toString(),
            chatId = "$CHAT_PREFIX$comunidadId",
            remitenteId = miId,
            destinatarioId = destinoPeerId,
            contenido = "REQ_LIST:$comunidadId",
            timestamp = System.currentTimeMillis()
        )
        scope.launch { router.enviarPorTransporte(destinoPeerId, paquete, SOLO_LAN) }
    }

    /** Solicita la descarga directa de un archivo binario por LAN. */
    fun descargarArchivo(comunidadId: String, archivoId: String, destinoPeerId: String) {
        val miId = miIdProveedor() ?: return
        val ahora = System.currentTimeMillis()
        descargasSolicitadas["$destinoPeerId:$comunidadId:$archivoId"] = ahora
        val paquete = PaqueteMesh(
            id = UUID.randomUUID().toString(),
            chatId = "$CHAT_PREFIX$comunidadId",
            remitenteId = miId,
            destinatarioId = destinoPeerId,
            contenido = "REQ_FILE:$comunidadId:$archivoId",
            timestamp = ahora
        )
        scope.launch { router.enviarPorTransporte(destinoPeerId, paquete, SOLO_LAN) }
    }

    private suspend fun responderListaArchivos(comunidadId: String, destinatarioId: String) {
        GestorMuroComunidades.inicializar(context)
        val archivos = GestorMuroComunidades.obtenerArchivos(comunidadId)
        if (archivos.isEmpty()) return
        val miId = miIdProveedor() ?: return
        val rawJson = runCatching { json.encodeToString(archivos.map { it.copy(url = "") }) }.getOrNull() ?: return

        val paquete = PaqueteMesh(
            id = UUID.randomUUID().toString(),
            chatId = "$CHAT_PREFIX$comunidadId",
            remitenteId = miId,
            destinatarioId = destinatarioId,
            contenido = "RESP_LIST:$comunidadId:$rawJson",
            timestamp = System.currentTimeMillis()
        )
        router.enviarPorTransporte(destinatarioId, paquete, SOLO_LAN)
    }

    private fun procesarListaRecibida(comunidadId: String, rawJson: String) {
        GestorMuroComunidades.inicializar(context)
        val recibidos = runCatching { json.decodeFromString<List<ArchivoComunidad>>(rawJson) }.getOrDefault(emptyList())
        val existentes = GestorMuroComunidades.obtenerArchivos(comunidadId).associateBy { it.id }
        for (archivo in recibidos.filter { esIdSeguro(it.id) }) {
            GestorMuroComunidades.guardarArchivo(comunidadId, archivo.copy(url = existentes[archivo.id]?.url.orEmpty()))
        }
    }

    private suspend fun enviarArchivoEnChunks(comunidadId: String, archivoId: String, destinatarioId: String) {
        val baseDir = File(context.filesDir, "media/comunidades").canonicalFile
        val dir = File(baseDir, comunidadId).canonicalFile
        val file = File(dir, "$archivoId.dat").canonicalFile
        // Validación estricta contra Path Traversal
        if (dir.parentFile != baseDir || file.parentFile != dir || !file.isFile ||
            file.length() !in 0L..(CHUNK_SIZE_BYTES.toLong() * MAX_TOTAL_CHUNKS)
        ) return

        val miId = miIdProveedor() ?: return
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return
        val hash = com.renea.arete_social.data.local.media.AlmacenMediaPerfil.calcularHashSha256(bytes)
        val totalChunks = ((bytes.size + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES).coerceAtLeast(1)
        if (totalChunks > MAX_TOTAL_CHUNKS) {
            Log.w(TAG, "Archivo local $archivoId excede el límite máximo de chunks ($totalChunks > $MAX_TOTAL_CHUNKS)")
            return
        }

        for (i in 0 until totalChunks) {
            val start = i * CHUNK_SIZE_BYTES
            val end = minOf(start + CHUNK_SIZE_BYTES, bytes.size)
            val chunk = bytes.copyOfRange(start, end)
            val base64 = Base64.encodeToString(chunk, Base64.NO_WRAP)

            val paquete = PaqueteMesh(
                id = UUID.randomUUID().toString(),
                chatId = "$CHAT_PREFIX$comunidadId",
                remitenteId = miId,
                destinatarioId = destinatarioId,
                contenido = "CHUNK_FILE:$comunidadId:$archivoId:$i:$totalChunks:$hash:$base64",
                timestamp = System.currentTimeMillis()
            )
            if (!router.enviarPorTransporte(destinatarioId, paquete, SOLO_LAN)) return
        }
    }

    private fun recibirChunk(
        remitenteId: String,
        comunidadId: String,
        archivoId: String,
        chunkIndex: Int,
        totalChunks: Int,
        hash: String,
        base64Data: String
    ) {
        val ahora = System.currentTimeMillis()
        val solicitudKey = "$remitenteId:$comunidadId:$archivoId"
        val tsSolicitud = descargasSolicitadas[solicitudKey]
        if (tsSolicitud == null || ahora - tsSolicitud > SOLICITUD_TTL_MS) {
            descargasSolicitadas.remove(solicitudKey)
            Log.w(TAG, "Chunk rechazado: transferencia $solicitudKey no fue solicitada o expiró")
            return
        }

        // Validación de límites y de chunks
        if (totalChunks !in 1..MAX_TOTAL_CHUNKS || chunkIndex !in 0 until totalChunks || !SHA256_REGEX.matches(hash)) {
            Log.w(TAG, "Chunk rechazado: índices fuera de rango (idx=$chunkIndex total=$totalChunks)")
            return
        }

        podarBuffersIncompletos()

        val transferKey = solicitudKey
        // Límite de transferencias concurrentes para mitigar ataques DoS de memoria
        if (!bufferChunks.containsKey(transferKey) && bufferChunks.size >= MAX_CONCURRENT_TRANSFERS) {
            Log.w(TAG, "Transferencia rechazada: alcanzado límite de $MAX_CONCURRENT_TRANSFERS transferencias concurrentes")
            return
        }

        val bytes = runCatching { Base64.decode(base64Data, Base64.NO_WRAP) }.getOrNull() ?: return
        if (bytes.size > CHUNK_SIZE_BYTES || (chunkIndex < totalChunks - 1 && bytes.size != CHUNK_SIZE_BYTES)) {
            Log.w(TAG, "Chunk rechazado: tamaño excede límite permitido (${bytes.size} bytes)")
            return
        }

        if (bufferChunks[transferKey]?.containsKey(chunkIndex) == true) return
        val bytesEnBuffer = bufferChunks.values.sumOf { chunks -> chunks.values.sumOf { it.size.toLong() } }
        if (bytesEnBuffer + bytes.size > MAX_BUFFER_BYTES) return
        val previoTotal = totalChunksEsperados.putIfAbsent(transferKey, totalChunks)
        val previoHash = hashEsperado.putIfAbsent(transferKey, hash)
        if ((previoTotal != null && previoTotal != totalChunks) || (previoHash != null && previoHash != hash)) return
        val map = bufferChunks.getOrPut(transferKey) { ConcurrentHashMap() }
        map[chunkIndex] = bytes
        ultimoChunkTimestamp[transferKey] = ahora
        descargasSolicitadas[solicitudKey] = ahora

        if (map.size == totalChunks) {
            val tamano = map.values.sumOf { it.size.toLong() }
            bufferChunks.remove(transferKey)
            totalChunksEsperados.remove(transferKey)
            hashEsperado.remove(transferKey)
            ultimoChunkTimestamp.remove(transferKey)
            descargasSolicitadas.remove(solicitudKey)

            val baseDir = File(context.filesDir, "media/comunidades").canonicalFile
            val dir = File(baseDir, comunidadId).canonicalFile
            if (!dir.exists()) dir.mkdirs()
            val destFile = File(dir, "$archivoId.dat").canonicalFile

            // Garantizar que la ruta no escape del directorio base
            if (dir.parentFile != baseDir || destFile.parentFile != dir) {
                Log.w(TAG, "Ruta de archivo rechazada por violación de directorio base: ${destFile.canonicalPath}")
                return
            }

            runCatching {
                val tempFile = Files.createTempFile(dir.toPath(), "arete-", ".part")
                try {
                    val digest = MessageDigest.getInstance("SHA-256")
                    Files.newOutputStream(tempFile).use { salida ->
                        for (i in 0 until totalChunks) {
                            val chunk = checkNotNull(map[i])
                            digest.update(chunk)
                            salida.write(chunk)
                        }
                    }
                    val calculado = digest.digest().joinToString("") { "%02x".format(it) }
                    check(calculado == hash) { "El archivo no coincide con el SHA-256 anunciado" }
                    Files.move(tempFile, destFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } finally {
                    Files.deleteIfExists(tempFile)
                }
            }.onFailure {
                Log.e(TAG, "Error escribiendo archivo ensamblado $archivoId", it)
                return
            }

            // Actualizar URL del archivo en GestorMuroComunidades si ya existe en la lista
            GestorMuroComunidades.inicializar(context)
            val actuales = GestorMuroComunidades.obtenerArchivos(comunidadId)
            val archivoExistente = actuales.firstOrNull { it.id == archivoId }
            if (archivoExistente != null) {
                GestorMuroComunidades.guardarArchivo(
                    comunidadId,
                    archivoExistente.copy(url = destFile.absolutePath, tamanoBytes = tamano)
                )
            }
            Log.i(TAG, "Archivo recibido y verificado por Wi-Fi LAN ($tamano bytes)")
        }
    }
}
