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
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import com.renea.arete_social.domain.util.toHex
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore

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
        private const val MAX_TEMP_BYTES = 64L * 1024 * 1024
        private const val SOLICITUD_TTL_MS = 30 * 60_000L
        private const val REINTENTO_MS = 15_000L
        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{1,64}$")
        private val SHA256_REGEX = Regex("^[a-f0-9]{64}$")
        private val SOLO_LAN = setOf("wifi")
    }

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private data class DescargaId(val cuenta: String, val peer: String, val comunidad: String, val archivo: String)
    private data class Progreso(val hash: String, val totalChunks: Int, val siguiente: Int)
    private class Descarga(val archivo: File) {
        val marca = File("${archivo.path}.meta")
        @Volatile var progreso: Progreso? = null
        @Volatile var ultimaActividad = System.currentTimeMillis()
        @Volatile var ultimoIntento = 0L
    }
    private val descargasSolicitadas = ConcurrentHashMap<DescargaId, Descarga>()
    private val cuposEnvio = Semaphore(4)
    private var jobEscucha: kotlinx.coroutines.Job? = null
    private var jobReintento: kotlinx.coroutines.Job? = null

    fun iniciar() {
        if (jobEscucha?.isActive == true) return
        jobEscucha = scope.launch {
            router.todosLosPaquetesEntrantes()
                .filter { it.chatId.startsWith(CHAT_PREFIX) }
                .catch { Log.w(TAG, "Error en flujo de archivos LAN", it) }
                .collect { paquete ->
                    try {
                        procesarPaquete(paquete)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "No se pudo procesar una transferencia LAN", e)
                    }
                }
        }
        jobReintento = scope.launch {
            while (true) {
                delay(REINTENTO_MS)
                val ahora = System.currentTimeMillis()
                for ((id, descarga) in descargasSolicitadas) {
                    if (ahora - descarga.ultimaActividad > SOLICITUD_TTL_MS || miIdProveedor() != id.cuenta) {
                        if (descargasSolicitadas.remove(id, descarga)) borrarParcial(descarga)
                    } else if (ahora - maxOf(descarga.ultimoIntento, descarga.ultimaActividad) >= REINTENTO_MS) {
                        solicitarTramo(id, descarga)
                    }
                }
                limpiarParcialesExpirados(ahora)
            }
        }
    }

    fun detener() {
        jobEscucha?.cancel()
        jobEscucha = null
        jobReintento?.cancel()
        jobReintento = null
        for ((id, descarga) in descargasSolicitadas) {
            // El siguiente intento explícito de esta cuenta puede recuperar el parcial.
            descargasSolicitadas.remove(id, descarga)
        }
    }

    private fun esIdSeguro(id: String): Boolean = SAFE_ID_REGEX.matches(id)

    private suspend fun esAutorizado(comunidadId: String, remitenteId: String): Boolean {
        val verificador = esMiembroComunidad ?: return true
        return runCatching { verificador(comunidadId, remitenteId) }.getOrDefault(false)
    }

    private suspend fun procesarPaquete(paquete: PaqueteMesh) {
        val miId = miIdProveedor() ?: return
        val comunidad = paquete.chatId.removePrefix(CHAT_PREFIX)
        if (!esIdSeguro(comunidad) || !esAutorizado(comunidad, miId)) return
        val payload = paquete.contenido
        when {
            payload.startsWith("REQ_LIST:") -> {
                val comunidadId = payload.removePrefix("REQ_LIST:").trim()
                if (comunidadId == comunidad && esAutorizado(comunidadId, paquete.remitenteId)) {
                    responderListaArchivos(comunidadId, paquete.remitenteId)
                }
            }
            payload.startsWith("RESP_LIST:") -> {
                val resto = payload.removePrefix("RESP_LIST:")
                val primerSeparador = resto.indexOf(':')
                if (primerSeparador > 0) {
                    val comunidadId = resto.substring(0, primerSeparador)
                    val rawJson = resto.substring(primerSeparador + 1)
                    if (comunidadId == comunidad && esAutorizado(comunidadId, paquete.remitenteId)) {
                        procesarListaRecibida(comunidadId, rawJson)
                    }
                }
            }
            payload.startsWith("REQ_FILE:") -> {
                // El offset y hash son opcionales para conservar la descarga con clientes anteriores.
                val partes = payload.removePrefix("REQ_FILE:").split(':', limit = 5)
                if (partes.size == 2 || partes.size == 4) {
                    val comunidadId = partes[0]
                    val archivoId = partes[1]
                    val desde = partes.getOrNull(2)?.toIntOrNull() ?: 0
                    val hash = partes.getOrNull(3).orEmpty()
                    if (comunidadId == comunidad && esIdSeguro(archivoId) &&
                        esAutorizado(comunidadId, paquete.remitenteId) && cuposEnvio.tryAcquire()
                    ) {
                        scope.launch {
                            try {
                                enviarArchivoEnChunks(miId, comunidadId, archivoId, paquete.remitenteId, desde, hash)
                            } catch (e: java.io.IOException) {
                                Log.w(TAG, "Se interrumpió el envío LAN", e)
                            } finally {
                                cuposEnvio.release()
                            }
                        }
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
                    if (comunidadId == comunidad && esIdSeguro(archivoId) && esAutorizado(comunidadId, paquete.remitenteId)) {
                        recibirChunk(DescargaId(miId, paquete.remitenteId, comunidadId, archivoId), chunkIndex, totalChunks, hash, partes[5])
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
        scope.launch {
            if (esIdSeguro(comunidadId) && esAutorizado(comunidadId, miId) && esAutorizado(comunidadId, destinoPeerId)) {
                router.enviarPorTransporte(destinoPeerId, paquete, SOLO_LAN)
            }
        }
    }

    /** Solicita la descarga directa de un archivo binario por LAN. */
    fun descargarArchivo(comunidadId: String, archivoId: String, destinoPeerId: String) {
        val miId = miIdProveedor() ?: return
        if (!esIdSeguro(comunidadId) || !esIdSeguro(archivoId)) return
        val id = DescargaId(miId, destinoPeerId, comunidadId, archivoId)
        scope.launch {
            if (miIdProveedor() != miId || !esAutorizado(comunidadId, miId) || !esAutorizado(comunidadId, destinoPeerId)) return@launch
            val destino = archivoLocal(id.comunidad, id.archivo) ?: return@launch
            val descarga = synchronized(descargasSolicitadas) {
                descargasSolicitadas[id] ?: if (descargasSolicitadas.size < MAX_CONCURRENT_TRANSFERS) {
                    val nombre = MessageDigest.getInstance("SHA-256").digest(
                        "${id.cuenta.length}:${id.cuenta}${id.peer.length}:${id.peer}:${id.archivo}".toByteArray()
                    ).toHex()
                    val temporal = File(destino.parentFile, "arete-$nombre.part")
                    Descarga(temporal).also {
                        it.progreso = recuperarParcial(it)
                        descargasSolicitadas[id] = it
                    }
                } else null
            } ?: return@launch
            solicitarTramo(id, descarga)
        }
    }

    private fun recuperarParcial(descarga: Descarga): Progreso? {
        val archivo = descarga.archivo
        if (!archivo.isFile || descarga.marca.length() !in 1L..128 ||
            System.currentTimeMillis() - archivo.lastModified() > SOLICITUD_TTL_MS
        ) {
            borrarParcial(descarga)
            return null
        }
        val partes = descarga.marca.readText().split(':')
        val hash = partes.getOrNull(0).orEmpty()
        val total = partes.getOrNull(1)?.toIntOrNull() ?: 0
        val siguiente = partes.getOrNull(2)?.toIntOrNull() ?: 0
        if (!SHA256_REGEX.matches(hash) || total !in 1..MAX_TOTAL_CHUNKS ||
            siguiente !in 1 until total || archivo.length() != siguiente.toLong() * CHUNK_SIZE_BYTES
        ) {
            borrarParcial(descarga)
            return null
        }
        return Progreso(hash, total, siguiente)
    }

    private fun borrarParcial(descarga: Descarga) {
        descarga.archivo.delete()
        descarga.marca.delete()
    }

    private fun archivosParciales(): Sequence<File> {
        val base = File(context.filesDir, "media/comunidades").canonicalFile
        return base.listFiles().orEmpty().asSequence().filter { it.isDirectory && it.canonicalFile.parentFile == base }
            .flatMap { dir -> dir.listFiles().orEmpty().asSequence() }
            .filter { it.name.matches(Regex("arete-[0-9a-f]{64}\\.part")) && it.isFile && it.canonicalFile == it }
    }

    private fun limpiarParcialesExpirados(ahora: Long) {
        val activos = descargasSolicitadas.values.mapTo(mutableSetOf()) { it.archivo }
        archivosParciales().filter { it !in activos && ahora - it.lastModified() > SOLICITUD_TTL_MS }
            .forEach { borrarParcial(Descarga(it)) }
    }

    private suspend fun solicitarTramo(id: DescargaId, descarga: Descarga) {
        if (miIdProveedor() != id.cuenta || !esAutorizado(id.comunidad, id.cuenta) ||
            !esAutorizado(id.comunidad, id.peer)
        ) return
        descarga.ultimoIntento = System.currentTimeMillis()
        val progreso = descarga.progreso
        val tramo = progreso?.let { ":${it.siguiente}:${it.hash}" }.orEmpty()
        router.enviarPorTransporte(id.peer, PaqueteMesh(
            id = UUID.randomUUID().toString(),
            chatId = "$CHAT_PREFIX${id.comunidad}",
            remitenteId = id.cuenta,
            destinatarioId = id.peer,
            contenido = "REQ_FILE:${id.comunidad}:${id.archivo}$tramo"
        ), SOLO_LAN)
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

    private fun archivoLocal(comunidadId: String, archivoId: String): File? {
        val baseDir = File(context.filesDir, "media/comunidades").canonicalFile
        val dir = File(baseDir, comunidadId).canonicalFile
        val file = File(dir, "$archivoId.dat").canonicalFile
        return file.takeIf { dir.parentFile == baseDir && file.parentFile == dir }
    }

    private fun hashArchivo(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(CHUNK_SIZE_BYTES)
        file.inputStream().use { entrada ->
            var total = 0L
            while (true) {
                val leidos = entrada.read(buffer)
                if (leidos < 0) break
                total += leidos
                if (total > CHUNK_SIZE_BYTES.toLong() * MAX_TOTAL_CHUNKS) {
                    throw java.io.IOException("Archivo LAN fuera del límite de tamaño.")
                }
                digest.update(buffer, 0, leidos)
            }
        }
        return digest.digest().toHex()
    }

    private suspend fun enviarArchivoEnChunks(
        miId: String, comunidadId: String, archivoId: String, destinatarioId: String,
        desde: Int, hashEsperado: String
    ) {
        val file = archivoLocal(comunidadId, archivoId)?.takeIf { it.isFile } ?: return
        val tamano = file.length().takeIf { it in 0L..CHUNK_SIZE_BYTES.toLong() * MAX_TOTAL_CHUNKS } ?: return
        val hash = hashArchivo(file)
        val totalChunks = ((tamano + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES).toInt().coerceAtLeast(1)
        val inicio = desde.takeIf { hash == hashEsperado && it in 0 until totalChunks } ?: 0
        RandomAccessFile(file, "r").use { entrada ->
            entrada.seek(inicio.toLong() * CHUNK_SIZE_BYTES)
            for (i in inicio until totalChunks) {
                if (miIdProveedor() != miId || !esAutorizado(comunidadId, miId) ||
                    !esAutorizado(comunidadId, destinatarioId)
                ) return
                val chunk = ByteArray(minOf(CHUNK_SIZE_BYTES.toLong(), tamano - entrada.filePointer).toInt())
                entrada.readFully(chunk)
                val base64 = Base64.encodeToString(chunk, Base64.NO_WRAP)
                val paquete = PaqueteMesh(
                    id = UUID.randomUUID().toString(),
                    chatId = "$CHAT_PREFIX$comunidadId",
                    remitenteId = miId,
                    destinatarioId = destinatarioId,
                    contenido = "CHUNK_FILE:$comunidadId:$archivoId:$i:$totalChunks:$hash:$base64"
                )
                if (!router.enviarPorTransporte(destinatarioId, paquete, SOLO_LAN)) return
            }
        }
    }

    private suspend fun recibirChunk(
        id: DescargaId,
        chunkIndex: Int,
        totalChunks: Int,
        hash: String,
        base64Data: String
    ) {
        val descarga = descargasSolicitadas[id] ?: return
        if (miIdProveedor() != id.cuenta || System.currentTimeMillis() - descarga.ultimaActividad > SOLICITUD_TTL_MS) return
        if (totalChunks !in 1..MAX_TOTAL_CHUNKS || chunkIndex !in 0 until totalChunks || !SHA256_REGEX.matches(hash) ||
            base64Data.length > 4 * ((CHUNK_SIZE_BYTES + 2) / 3)
        ) return
        val bytes = runCatching { Base64.decode(base64Data, Base64.NO_WRAP) }.getOrNull() ?: return
        if (bytes.size > CHUNK_SIZE_BYTES || (chunkIndex < totalChunks - 1 && bytes.size != CHUNK_SIZE_BYTES)) return
        val progreso = descarga.progreso?.takeIf { it.totalChunks == totalChunks && it.hash == hash }
        if ((progreso?.siguiente ?: 0) != chunkIndex) return
        val temporal = descarga.archivo
        // Solo el receptor modifica el contenido de los parciales; contar en disco en lugar de reservar RAM.
        if (archivosParciales().sumOf { it.length() } + bytes.size > MAX_TEMP_BYTES) return
        temporal.parentFile?.mkdirs()
        RandomAccessFile(temporal, "rw").use { salida ->
            val posicion = chunkIndex.toLong() * CHUNK_SIZE_BYTES
            salida.setLength(posicion)
            salida.seek(posicion)
            salida.write(bytes)
        }
        descarga.ultimaActividad = System.currentTimeMillis()
        descarga.progreso = Progreso(hash, totalChunks, chunkIndex + 1)
        if (chunkIndex + 1 < totalChunks) {
            descarga.marca.writeText("$hash:$totalChunks:${chunkIndex + 1}")
            return
        }

        try {
            if (hashArchivo(temporal) != hash || miIdProveedor() != id.cuenta ||
                !esAutorizado(id.comunidad, id.cuenta) || !esAutorizado(id.comunidad, id.peer)
            ) return
            val destFile = archivoLocal(id.comunidad, id.archivo) ?: return
            val tamano = temporal.length()
            Files.move(temporal.toPath(), destFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            GestorMuroComunidades.inicializar(context)
            GestorMuroComunidades.obtenerArchivos(id.comunidad).firstOrNull { it.id == id.archivo }?.let {
                GestorMuroComunidades.guardarArchivo(id.comunidad, it.copy(url = destFile.absolutePath, tamanoBytes = tamano))
            }
        } finally {
            if (descargasSolicitadas.remove(id, descarga)) borrarParcial(descarga)
        }
    }
}
