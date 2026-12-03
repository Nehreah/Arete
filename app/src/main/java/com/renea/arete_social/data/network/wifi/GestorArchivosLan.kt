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
import java.io.ByteArrayOutputStream
import java.io.File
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
        private const val CHUNK_SIZE_BYTES = 9_000 // Cabe dentro de PaqueteMesh.MAX_CONTENIDO_MESH_CHARS (16,000) tras Base64 y prefijo
        private const val MAX_TOTAL_CHUNKS = 6000  // ~54 MB máx
        private const val MAX_CONCURRENT_TRANSFERS = 16
        private const val CHUNK_TTL_MS = 60_000L       // 60 segundos antes de podar descargas incompletas
        private const val SOLICITUD_TTL_MS = 120_000L
        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{1,64}$")
    }

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // Buffer de ensamblado aislado por remitente:comunidad:archivo
    private val bufferChunks = ConcurrentHashMap<String, ConcurrentHashMap<Int, ByteArray>>()
    private val totalChunksEsperados = ConcurrentHashMap<String, Int>()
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
                // CHUNK_FILE:<comunidadId>:<archivoId>:<chunkIndex>:<totalChunks>:<base64>
                val partes = payload.removePrefix("CHUNK_FILE:").split(':', limit = 5)
                if (partes.size == 5) {
                    val comunidadId = partes[0]
                    val archivoId = partes[1]
                    val chunkIndex = partes[2].toIntOrNull() ?: return
                    val totalChunks = partes[3].toIntOrNull() ?: return
                    val base64Data = partes[4]
                    if (esIdSeguro(comunidadId) && esIdSeguro(archivoId) && esAutorizado(comunidadId, paquete.remitenteId)) {
                        recibirChunk(paquete.remitenteId, comunidadId, archivoId, chunkIndex, totalChunks, base64Data)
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
        scope.launch { router.enviarADestino(destinoPeerId, paquete) }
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
        scope.launch { router.enviarADestino(destinoPeerId, paquete) }
    }

    private suspend fun responderListaArchivos(comunidadId: String, destinatarioId: String) {
        GestorMuroComunidades.inicializar(context)
        val archivos = GestorMuroComunidades.obtenerArchivos(comunidadId)
        if (archivos.isEmpty()) return
        val miId = miIdProveedor() ?: return
        val rawJson = runCatching { json.encodeToString(archivos) }.getOrNull() ?: return

        val paquete = PaqueteMesh(
            id = UUID.randomUUID().toString(),
            chatId = "$CHAT_PREFIX$comunidadId",
            remitenteId = miId,
            destinatarioId = destinatarioId,
            contenido = "RESP_LIST:$comunidadId:$rawJson",
            timestamp = System.currentTimeMillis()
        )
        router.enviarADestino(destinatarioId, paquete)
    }

    private fun procesarListaRecibida(comunidadId: String, rawJson: String) {
        GestorMuroComunidades.inicializar(context)
        val recibidos = runCatching { json.decodeFromString<List<ArchivoComunidad>>(rawJson) }.getOrDefault(emptyList())
        for (archivo in recibidos) {
            GestorMuroComunidades.guardarArchivo(comunidadId, archivo)
        }
    }

    private suspend fun enviarArchivoEnChunks(comunidadId: String, archivoId: String, destinatarioId: String) {
        val baseDir = File(context.filesDir, "media/comunidades").canonicalFile
        val dir = File(baseDir, comunidadId).canonicalFile
        val file = File(dir, "$archivoId.dat").canonicalFile
        // Validación estricta contra Path Traversal
        if (!file.canonicalPath.startsWith(baseDir.canonicalPath) || !file.exists()) return

        val miId = miIdProveedor() ?: return
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return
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
                contenido = "CHUNK_FILE:$comunidadId:$archivoId:$i:$totalChunks:$base64",
                timestamp = System.currentTimeMillis()
            )
            router.enviarADestino(destinatarioId, paquete)
        }
    }

    private fun recibirChunk(
        remitenteId: String,
        comunidadId: String,
        archivoId: String,
        chunkIndex: Int,
        totalChunks: Int,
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
        if (totalChunks !in 1..MAX_TOTAL_CHUNKS || chunkIndex !in 0 until totalChunks) {
            Log.w(TAG, "Chunk rechazado: índices fuera de rango (idx=$chunkIndex total=$totalChunks)")
            return
        }

        podarBuffersIncompletos()

        val transferKey = solicitudKey
        val previoTotal = totalChunksEsperados.putIfAbsent(transferKey, totalChunks)
        if (previoTotal != null && previoTotal != totalChunks) {
            Log.w(TAG, "Chunk rechazado: totalChunks inconsistente ($totalChunks != $previoTotal) en $transferKey")
            return
        }

        // Límite de transferencias concurrentes para mitigar ataques DoS de memoria
        if (!bufferChunks.containsKey(transferKey) && bufferChunks.size >= MAX_CONCURRENT_TRANSFERS) {
            Log.w(TAG, "Transferencia rechazada: alcanzado límite de $MAX_CONCURRENT_TRANSFERS transferencias concurrentes")
            return
        }

        val bytes = runCatching { Base64.decode(base64Data, Base64.NO_WRAP) }.getOrNull() ?: return
        if (bytes.size > CHUNK_SIZE_BYTES * 2) {
            Log.w(TAG, "Chunk rechazado: tamaño excede límite permitido (${bytes.size} bytes)")
            return
        }

        val map = bufferChunks.getOrPut(transferKey) { ConcurrentHashMap() }
        map[chunkIndex] = bytes
        ultimoChunkTimestamp[transferKey] = ahora
        descargasSolicitadas[solicitudKey] = ahora

        if (map.size == totalChunks) {
            // Todos los chunks recibidos: reensamblar y escribir en disco
            val bos = ByteArrayOutputStream()
            for (i in 0 until totalChunks) {
                val b = map[i] ?: return
                bos.write(b)
            }
            val completo = bos.toByteArray()
            bufferChunks.remove(transferKey)
            totalChunksEsperados.remove(transferKey)
            ultimoChunkTimestamp.remove(transferKey)
            descargasSolicitadas.remove(solicitudKey)

            val baseDir = File(context.filesDir, "media/comunidades").canonicalFile
            val dir = File(baseDir, comunidadId).canonicalFile
            if (!dir.exists()) dir.mkdirs()
            val destFile = File(dir, "$archivoId.dat").canonicalFile
            val tempFile = File(dir, "$archivoId.dat.tmp").canonicalFile

            // Garantizar que la ruta no escape del directorio base
            if (!destFile.canonicalPath.startsWith(baseDir.canonicalPath)) {
                Log.w(TAG, "Ruta de archivo rechazada por violación de directorio base: ${destFile.canonicalPath}")
                return
            }

            // Escritura atómica vía archivo temporal
            runCatching {
                tempFile.writeBytes(completo)
                if (destFile.exists()) destFile.delete()
                tempFile.renameTo(destFile)
            }.onFailure {
                Log.e(TAG, "Error escribiendo archivo ensamblado $archivoId", it)
                tempFile.delete()
                return
            }

            // Actualizar URL del archivo en GestorMuroComunidades si ya existe en la lista
            GestorMuroComunidades.inicializar(context)
            val actuales = GestorMuroComunidades.obtenerArchivos(comunidadId)
            val archivoExistente = actuales.firstOrNull { it.id == archivoId }
            if (archivoExistente != null) {
                GestorMuroComunidades.guardarArchivo(
                    comunidadId,
                    archivoExistente.copy(url = destFile.absolutePath, tamanoBytes = completo.size.toLong())
                )
            }
            Log.i(TAG, "Archivo $archivoId recibido y ensamblado con éxito sobre Wi-Fi LAN (${completo.size} bytes)")
        }
    }
}
