package com.renea.arete_social.data.network.wifi

import android.content.Context
import android.util.Base64
import android.util.Log
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.ProgresoArchivoLan
import com.renea.arete_social.domain.model.ArchivoComunidad
import com.renea.arete_social.domain.model.FirmaArchivoComunidad
import com.renea.arete_social.domain.model.PublicacionMuro
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.data.local.mural.GestorMuroComunidades
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.local.media.AlmacenArchivosComunidad
import com.renea.arete_social.data.local.media.ParcialLanCifrado
import com.renea.arete_social.data.mesh.ProteccionMesh
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.RandomAccessFile
import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.nio.channels.ReadableByteChannel
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import com.renea.arete_social.domain.util.toHex
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

/**
 * Gestor de transferencia de archivos pesados de comunidad a través de Wi-Fi LAN (TCP).
 * Evita la saturación del ancho de banda y las limitaciones de MTU del Bluetooth BLE.
 */
class GestorArchivosLan(
    private val context: Context,
    private val router: MessageRouter,
    private val miIdProveedor: () -> String?,
    private val esMiembroComunidad: (suspend (comunidadId: String, usuarioId: String) -> Boolean)? = null,
    private val ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
    private val verificarDescriptor: ((ArchivoComunidad) -> Boolean)? = null,
    private val paresLanProveedor: () -> List<String> = { emptyList() },
    private val almacenArchivos: AlmacenArchivosComunidad? = null
) {
    companion object {
        private const val TAG = "GestorArchivosLan"
        const val CHAT_PREFIX = "com-files-lan:"
        private const val CHUNK_SIZE_BYTES = 8_000 // Espacio para dos capas de Base64 y la envoltura cifrada.
        private const val MAX_TOTAL_CHUNKS = ArchivoComunidad.MAX_BYTES / CHUNK_SIZE_BYTES
        private const val MAX_CONCURRENT_TRANSFERS = 16
        private const val MAX_TEMP_BYTES = 64L * 1024 * 1024
        private const val SOLICITUD_TTL_MS = 30 * 60_000L
        private const val REINTENTO_MS = 15_000L
        private const val TRAMOS_POR_VENTANA = 8
        private const val COPIA_TTL_MS = 120_000L
        private const val ESPERA_INVENTARIO_MS = 6_000L
        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{1,64}$")
        private val SHA256_REGEX = Regex("^[a-f0-9]{64}$")
        private val ARCHIVO_TEMPORAL_LAN = Regex("arete-[0-9a-f]{64}\\.part(?:\\.cif)?(?:\\.meta(?:\\.(?:new|bak))?)?")
        private val SOLO_LAN = setOf("wifi")
    }

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val parcialesCifrados = almacenArchivos?.let { ParcialLanCifrado(context, CHUNK_SIZE_BYTES) }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private data class DescargaId(
        val cuenta: String, val peer: String, val comunidad: String, val archivo: String, val foto: Boolean = false
    )
    private data class ArchivoId(val cuenta: String, val comunidad: String, val archivo: String, val foto: Boolean = false)
    private data class Origen(val archivo: ArchivoId, val peer: String)
    private data class Copia(val descriptor: FirmaArchivoComunidad, val momento: Long)
    private data class Progreso(val hash: String, val totalChunks: Int, val siguiente: Int)
    private class Descarga(
        val archivo: File, val descriptor: ArchivoComunidad? = null, val foto: PublicacionMuro? = null,
        val cifrado: ParcialLanCifrado? = null
    ) {
        val hashEsperado = foto?.fotoLan?.sha256 ?: descriptor?.descriptor?.sha256
        val tamanoEsperado = foto?.fotoLan?.tamanoBytes?.toLong() ?: descriptor?.tamanoBytes
        val primerTramo = foto?.let { CompletableDeferred<Boolean>() }
        val finalizada = foto?.let { CompletableDeferred<Boolean>() }
        val marca = File("${archivo.path}.meta")
        @Volatile var progreso: Progreso? = null
        @Volatile var ultimaActividad = System.currentTimeMillis()
        @Volatile var ultimoIntento = 0L
        @Volatile var usaVentanas: Boolean? = if (foto == null) null else true
    }
    private val descargasSolicitadas = ConcurrentHashMap<DescargaId, Descarga>()
    private val copias = MutableStateFlow<Map<Origen, Copia>>(emptyMap())
    private val progresoArchivos = MutableStateFlow<Map<ArchivoId, ProgresoArchivoLan>>(emptyMap())
    private val busquedas = ConcurrentHashMap.newKeySet<ArchivoId>()
    private val cuposEnvio = Semaphore(4)
    private var jobEscucha: kotlinx.coroutines.Job? = null
    private var jobReintento: kotlinx.coroutines.Job? = null
    @Volatile private var generacion = 0L

    fun iniciar() {
        if (jobEscucha?.isActive == true) return
        jobEscucha = scope.launch {
            router.todosLosPaquetesEntrantes()
                .filter { it.chatId.startsWith(CHAT_PREFIX) }
                .catch { Log.w(TAG, "Error en flujo de archivos LAN (${it.javaClass.simpleName})") }
                .collect { paquete ->
                    try {
                        procesarPaquete(paquete)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "No se pudo procesar una transferencia LAN (${e.javaClass.simpleName})")
                    }
                }
        }
        jobReintento = scope.launch {
            while (true) {
                delay(REINTENTO_MS)
                val ahora = System.currentTimeMillis()
                for ((id, descarga) in descargasSolicitadas) {
                    if (ahora - descarga.ultimaActividad > SOLICITUD_TTL_MS || miIdProveedor() != id.cuenta) {
                        if (descargasSolicitadas.remove(id, descarga)) {
                            descarga.finalizada?.complete(false)
                            descarga.primerTramo?.complete(false)
                            borrarParcial(descarga)
                            actualizarProgreso(id.archivoId(), ProgresoArchivoLan.Fallo)
                        }
                    } else if (ahora - maxOf(descarga.ultimoIntento, descarga.ultimaActividad) >= REINTENTO_MS) {
                        actualizarProgreso(id.archivoId(), ProgresoArchivoLan.EsperandoConexion)
                        // Si el par no respondió al sondeo v2, probar el protocolo anterior.
                        if (descarga.usaVentanas == null) descarga.usaVentanas = false
                        solicitarTramo(id, descarga)
                    }
                }
                limpiarParcialesExpirados(ahora)
            }
        }
    }

    fun detener() {
        generacion++
        jobEscucha?.cancel()
        jobEscucha = null
        jobReintento?.cancel()
        jobReintento = null
        for ((id, descarga) in descargasSolicitadas) {
            // El siguiente intento explícito de esta cuenta puede recuperar el parcial.
            descargasSolicitadas.remove(id, descarga)
            descarga.finalizada?.complete(false)
            descarga.primerTramo?.complete(false)
        }
        copias.value = emptyMap()
        progresoArchivos.value = emptyMap()
    }

    private fun esIdSeguro(id: String): Boolean = SAFE_ID_REGEX.matches(id)

    private suspend fun esAutorizado(comunidadId: String, remitenteId: String): Boolean {
        val verificador = esMiembroComunidad ?: return true
        return runCatching { verificador(comunidadId, remitenteId) }.getOrDefault(false)
    }

    private suspend fun procesarPaquete(paquete: PaqueteMesh) {
        val miId = miIdProveedor() ?: return
        val foto = paquete.chatId.startsWith(ProtocoloCanalesMesh.CANAL_FOTOS_MURO_LAN_PREFIX)
        val comunidad = if (foto) paquete.chatId.removePrefix(ProtocoloCanalesMesh.CANAL_FOTOS_MURO_LAN_PREFIX)
            else paquete.chatId.removePrefix(CHAT_PREFIX)
        if (paquete.destinatarioId != miId || !esIdSeguro(comunidad) || !esAutorizado(comunidad, miId)) return
        val payload = paquete.contenido
        if (foto && (esMiembroComunidad == null ||
                !payload.startsWith("REQ_FILE_V2:") && !payload.startsWith("CHUNK_FILE_V2:"))
        ) return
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
                        procesarListaRecibida(miId, comunidadId, paquete.remitenteId, rawJson)
                    }
                }
            }
            payload.startsWith("REQ_FILE:") || payload.startsWith("REQ_FILE_V2:") -> {
                // El offset y hash son opcionales para conservar la descarga con clientes anteriores.
                val conVentanas = payload.startsWith("REQ_FILE_V2:")
                val partes = payload.substringAfter(':').split(':', limit = 5)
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
                                 enviarArchivoEnChunks(
                                     DescargaId(miId, paquete.remitenteId, comunidadId, archivoId, foto),
                                     desde, hash, conVentanas
                                 )
                            } catch (e: java.io.IOException) {
                                Log.w(TAG, "Se interrumpió el envío LAN (${e.javaClass.simpleName})")
                            } finally {
                                cuposEnvio.release()
                            }
                        }
                    }
                }
            }
            payload.startsWith("CHUNK_FILE:") || payload.startsWith("CHUNK_FILE_V2:") -> {
                // CHUNK_FILE:<comunidadId>:<archivoId>:<chunkIndex>:<totalChunks>:<sha256>:<base64>
                val partes = payload.substringAfter(':').split(':', limit = 6)
                if (partes.size == 6) {
                    val comunidadId = partes[0]
                    val archivoId = partes[1]
                    val chunkIndex = partes[2].toIntOrNull() ?: return
                    val totalChunks = partes[3].toIntOrNull() ?: return
                    val hash = partes[4]
                    if (comunidadId == comunidad && esIdSeguro(archivoId) && esAutorizado(comunidadId, paquete.remitenteId)) {
                        recibirChunk(
                             DescargaId(miId, paquete.remitenteId, comunidadId, archivoId, foto),
                            chunkIndex, totalChunks, hash, partes[5], payload.startsWith("CHUNK_FILE_V2:")
                        )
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

    fun solicitarInventarios(comunidadId: String) {
        paresLanProveedor().distinct().take(MAX_CONCURRENT_TRANSFERS).forEach { solicitarListaArchivos(comunidadId, it) }
    }

    fun observarProgreso(comunidadId: String): Flow<Map<String, ProgresoArchivoLan>> =
        progresoArchivos.map { estados ->
            val cuenta = miIdProveedor()
            estados.filterKeys { !it.foto && it.cuenta == cuenta && it.comunidad == comunidadId }
                .mapKeys { it.key.archivo }
        }

    fun descargarArchivo(comunidadId: String, archivoId: String) {
        val cuenta = miIdProveedor() ?: return
        if (!esIdSeguro(comunidadId) || !esIdSeguro(archivoId)) return
        val id = ArchivoId(cuenta, comunidadId, archivoId)
        if (!busquedas.add(id)) return
        val vigente = generacion
        scope.launch {
            try {
                if (generacion != vigente || miIdProveedor() != cuenta || !esAutorizado(comunidadId, cuenta)) return@launch
                val archivo = descriptorGuardado(comunidadId, archivoId)
                val descriptor = archivo?.descriptor
                if (archivo == null || descriptor == null || verificarDescriptor?.invoke(archivo) != true) {
                    actualizarProgreso(id, ProgresoArchivoLan.SinDescriptor)
                    return@launch
                }
                val activas = descargasSolicitadas.keys.filter { it.archivoId() == id }
                val recientes = activas.any { activa ->
                    val actividad = descargasSolicitadas[activa]?.ultimaActividad ?: 0L
                    "wifi" in router.canalesDePeer(activa.peer) && System.currentTimeMillis() - actividad < REINTENTO_MS
                }
                if (recientes) return@launch
                val paresAnteriores = activas.mapTo(mutableSetOf()) { it.peer }
                suspend fun elegirOrigen(candidatas: Map<Origen, Copia>): Origen? =
                    candidatas.entries.sortedBy { it.key.peer in paresAnteriores }.firstOrNull { (origen, copia) ->
                        origen.archivo == id && copia.descriptor == descriptor &&
                            System.currentTimeMillis() - copia.momento <= COPIA_TTL_MS &&
                            "wifi" in router.canalesDePeer(origen.peer) && esAutorizado(comunidadId, origen.peer)
                    }?.key
                val origen = elegirOrigen(copias.value) ?: run {
                    actualizarProgreso(id, ProgresoArchivoLan.BuscandoOrigen)
                    solicitarInventarios(comunidadId)
                    withTimeoutOrNull(ESPERA_INVENTARIO_MS) { copias.map { elegirOrigen(it) }.first { it != null } }
                }
                if (generacion != vigente || miIdProveedor() != cuenta) return@launch
                if (origen == null) actualizarProgreso(id, ProgresoArchivoLan.SinOrigen)
                else iniciarDescarga(DescargaId(cuenta, origen.peer, comunidadId, archivoId), archivo)
            } finally {
                busquedas.remove(id)
            }
        }
    }

    /** Solicita la descarga directa de un archivo binario por LAN. */
    fun descargarArchivo(comunidadId: String, archivoId: String, destinoPeerId: String) {
        val miId = miIdProveedor() ?: return
        if (!esIdSeguro(comunidadId) || !esIdSeguro(archivoId)) return
        val id = DescargaId(miId, destinoPeerId, comunidadId, archivoId)
        scope.launch {
            val archivo = descriptorGuardado(comunidadId, archivoId)
            if (verificarDescriptor != null && (archivo == null || !verificarDescriptor.invoke(archivo))) {
                actualizarProgreso(id.archivoId(), ProgresoArchivoLan.SinDescriptor)
            } else iniciarDescarga(id, archivo?.takeIf { it.descriptor != null })
        }
    }

    private fun idFoto(publicacion: PublicacionMuro): String {
        val clave = "${publicacion.id.length}:${publicacion.id}${publicacion.autorId.length}:${publicacion.autorId}:" +
            "${publicacion.revision}:${publicacion.fotoLan?.sha256}:${publicacion.fotoLan?.tamanoBytes}"
        return AlmacenMediaPerfil.calcularHashSha256(clave.toByteArray(Charsets.UTF_8))
    }

    suspend fun descargarFoto(comunidadId: String, publicacionId: String, revision: Long): Boolean =
        withContext(ioDispatcher) {
            val cuenta = miIdProveedor() ?: return@withContext false
            if (esMiembroComunidad == null || !esIdSeguro(comunidadId) || !esAutorizado(comunidadId, cuenta)) {
                return@withContext false
            }
            GestorMuroComunidades.inicializar(context)
            val post = GestorMuroComunidades.obtenerPublicaciones(comunidadId).firstOrNull {
                it.id == publicacionId && it.revision == revision && it.fotoLan?.esValida() == true
            } ?: return@withContext false
            if (post.fotoLanLocal) return@withContext true
            val clave = ArchivoId(cuenta, comunidadId, idFoto(post), foto = true)
            if (!busquedas.add(clave)) return@withContext false
            val vigente = generacion
            try {
                val pares = paresLanProveedor().distinct().sortedBy { it != post.autorId }.take(MAX_CONCURRENT_TRANSFERS)
                for (peer in pares) {
                    if (generacion != vigente || miIdProveedor() != cuenta) break
                    if (peer == cuenta || "wifi" !in router.canalesDePeer(peer)) continue
                    val id = DescargaId(cuenta, peer, comunidadId, clave.archivo, foto = true)
                    val descarga = iniciarDescarga(id, archivo = null, foto = post) ?: continue
                    try {
                        if (withTimeoutOrNull(4_000L) { descarga.primerTramo!!.await() } != true) continue
                        if (withTimeoutOrNull(150_000L) { descarga.finalizada!!.await() } == true) return@withContext true
                    } finally {
                        descargasSolicitadas.remove(id, descarga)
                    }
                }
                false
            } finally {
                busquedas.remove(clave)
            }
        }

    private fun DescargaId.archivoId() = ArchivoId(cuenta, comunidad, archivo, foto)
    private fun DescargaId.canal(): String =
        (if (foto) ProtocoloCanalesMesh.CANAL_FOTOS_MURO_LAN_PREFIX else CHAT_PREFIX) + comunidad

    private fun actualizarProgreso(id: ArchivoId, progreso: ProgresoArchivoLan) {
        if (miIdProveedor() != id.cuenta) return
        progresoArchivos.update { estados -> (estados - id + (id to progreso)).toList().takeLast(200).toMap() }
    }

    private fun descriptorGuardado(comunidad: String, archivo: String): ArchivoComunidad? {
        GestorMuroComunidades.inicializar(context)
        return GestorMuroComunidades.obtenerArchivos(comunidad).firstOrNull { it.id == archivo }
    }

    private suspend fun iniciarDescarga(
        id: DescargaId, archivo: ArchivoComunidad?, foto: PublicacionMuro? = null
    ): Descarga? {
        val estado = id.archivoId()
        if (miIdProveedor() != id.cuenta || !esAutorizado(id.comunidad, id.cuenta) ||
            !esAutorizado(id.comunidad, id.peer)
        ) {
            actualizarProgreso(estado, ProgresoArchivoLan.SinOrigen)
            return null
        }
        val destino = archivoLocal(id.comunidad, id.archivo) ?: return null
        val descarga = synchronized(descargasSolicitadas) {
            descargasSolicitadas.keys.removeIf { it != id && it.archivoId() == estado }
            descargasSolicitadas[id]?.takeIf { it.descriptor?.descriptor == archivo?.descriptor && it.foto == foto }
                ?: if (descargasSolicitadas.size < MAX_CONCURRENT_TRANSFERS) {
                    val base = "${id.cuenta.length}:${id.cuenta}${id.peer.length}:${id.peer}:${id.archivo}"
                    val identidadParcial = archivo?.descriptor?.let { "$base:${it.sha256}" } ?: base
                    val alcance = if (id.foto) "foto:$identidadParcial" else identidadParcial
                    val nombre = MessageDigest.getInstance("SHA-256").digest(alcance.toByteArray()).toHex()
                    val cifrado = parcialesCifrados?.takeIf { foto != null || archivo?.descriptor != null }
                    val sufijo = if (cifrado == null) ".part" else ".part.cif"
                    val temporal = File(destino.parentFile, "arete-$nombre$sufijo")
                    Descarga(temporal, archivo, foto, cifrado).also {
                        it.progreso = recuperarParcial(it)
                        descargasSolicitadas[id] = it
                    }
                } else null
        } ?: run {
            actualizarProgreso(estado, ProgresoArchivoLan.Fallo)
            return null
        }
        actualizarProgreso(estado, ProgresoArchivoLan.Descargando(
            (descarga.progreso?.siguiente ?: 0).toLong() * CHUNK_SIZE_BYTES, descarga.tamanoEsperado ?: 0L
        ))
        try {
            solicitarTramo(id, descarga)
        } catch (e: Exception) {
            if (id.foto) descargasSolicitadas.remove(id, descarga)
            throw e
        }
        return descarga
    }

    private fun recuperarParcial(descarga: Descarga): Progreso? {
        val archivo = descarga.archivo
        if (!archivo.isFile ||
            System.currentTimeMillis() - archivo.lastModified() > SOLICITUD_TTL_MS
        ) {
            borrarParcial(descarga)
            return null
        }
        val partes = runCatching {
            android.util.AtomicFile(descarga.marca).openRead().use { entrada ->
                val longitud = entrada.channel.size()
                if (longitud !in 1L..128) return@use null
                ByteArray(longitud.toInt()).also { java.io.DataInputStream(entrada).readFully(it) }
            }
        }.getOrNull()?.toString(Charsets.UTF_8)?.split(':').orEmpty()
        val hash = partes.getOrNull(0).orEmpty()
        val total = partes.getOrNull(1)?.toIntOrNull() ?: 0
        val siguiente = partes.getOrNull(2)?.toIntOrNull() ?: 0
        val longitudConfirmada = descarga.cifrado?.posicion(siguiente) ?: siguiente.toLong() * CHUNK_SIZE_BYTES
        if (!SHA256_REGEX.matches(hash) || (descarga.hashEsperado?.let { it != hash } == true) ||
            total !in 1..MAX_TOTAL_CHUNKS ||
            siguiente !in 1 until total || archivo.length() < longitudConfirmada
        ) {
            borrarParcial(descarga)
            return null
        }
        return Progreso(hash, total, siguiente)
    }

    private fun borrarParcial(descarga: Descarga) {
        descarga.archivo.delete()
        android.util.AtomicFile(descarga.marca).delete()
    }

    private fun archivosTemporalesLan(incluirMarcas: Boolean = false): Sequence<File> {
        val base = File(context.filesDir, "media/comunidades").canonicalFile
        return base.listFiles().orEmpty().asSequence().filter { it.isDirectory && it.canonicalFile.parentFile == base }
            .flatMap { dir -> dir.listFiles().orEmpty().asSequence() }
            .filter {
                (incluirMarcas || !it.name.contains(".meta")) &&
                    ARCHIVO_TEMPORAL_LAN.matches(it.name) && it.isFile && it.canonicalFile == it
            }
    }

    private fun limpiarParcialesExpirados(ahora: Long) {
        val grupos = archivosTemporalesLan(incluirMarcas = true).groupBy { archivo ->
            File(archivo.parentFile, archivo.name.substringBefore(".meta"))
        }
        synchronized(descargasSolicitadas) {
            val activos = descargasSolicitadas.values.mapTo(mutableSetOf()) { it.archivo }
            for ((parcial, archivos) in grupos) {
                if (parcial !in activos && archivos.all { ahora - it.lastModified() > SOLICITUD_TTL_MS }) {
                    borrarParcial(Descarga(parcial))
                }
            }
        }
    }

    private suspend fun solicitarTramo(id: DescargaId, descarga: Descarga) {
        if (descargasSolicitadas[id] !== descarga || miIdProveedor() != id.cuenta || !esAutorizado(id.comunidad, id.cuenta) ||
            !esAutorizado(id.comunidad, id.peer)
        ) return
        descarga.ultimoIntento = System.currentTimeMillis()
        val progreso = descarga.progreso
        val tramo = progreso?.let { ":${it.siguiente}:${it.hash}" }
            ?: descarga.hashEsperado?.let { ":0:$it" }.orEmpty()
        val tipo = if (descarga.usaVentanas == false) "REQ_FILE" else "REQ_FILE_V2"
        val enviado = router.enviarPorTransporte(id.peer, PaqueteMesh(
            id = UUID.randomUUID().toString(),
            chatId = id.canal(),
            remitenteId = id.cuenta,
            destinatarioId = id.peer,
            contenido = "$tipo:${id.comunidad}:${id.archivo}$tramo",
            ttl = if (id.foto) 1 else PaqueteMesh.TTL_POR_DEFECTO
        ), SOLO_LAN)
        if (!enviado) actualizarProgreso(id.archivoId(), ProgresoArchivoLan.EsperandoConexion)
    }

    private suspend fun responderListaArchivos(comunidadId: String, destinatarioId: String) {
        GestorMuroComunidades.inicializar(context)
        val miId = miIdProveedor() ?: return
        val prefijo = "RESP_LIST:$comunidadId:"
        val baseBytes = prefijo.length + 2 // Identificador ASCII y los corchetes del array.
        val lote = mutableListOf<String>()
        var bytesLote = baseBytes
        suspend fun enviarLote() {
            if (lote.isEmpty() || miIdProveedor() != miId ||
                !esAutorizado(comunidadId, miId) || !esAutorizado(comunidadId, destinatarioId)
            ) return
            router.enviarPorTransporte(destinatarioId, PaqueteMesh(
                id = UUID.randomUUID().toString(), chatId = "$CHAT_PREFIX$comunidadId",
                remitenteId = miId, destinatarioId = destinatarioId,
                contenido = lote.joinToString(separator = ",", prefix = "$prefijo[", postfix = "]")
            ), SOLO_LAN)
        }
        for (archivo in GestorMuroComunidades.obtenerArchivos(comunidadId)) {
            if (archivo.comunidadId != comunidadId || !esIdSeguro(archivo.id) || !descriptorAutorizado(archivo)) continue
            val local = archivoPublicado(archivo) ?: continue
            val tamano = runCatching { abrirArchivo(local).use { it.size() } }.getOrNull()
            if (tamano != archivo.tamanoBytes) continue
            val ficha = json.encodeToString(archivo.copy(url = ""))
            val bytes = ficha.toByteArray(Charsets.UTF_8).size
            if (baseBytes + bytes > ProteccionMesh.maxBytesContenidoClaro) continue
            if (bytesLote + bytes + 1 > ProteccionMesh.maxBytesContenidoClaro) {
                enviarLote()
                lote.clear()
                bytesLote = baseBytes
            }
            if (lote.isNotEmpty()) bytesLote++
            lote += ficha
            bytesLote += bytes
        }
        enviarLote()
    }

    private suspend fun descriptorAutorizado(archivo: ArchivoComunidad): Boolean {
        val verificar = verificarDescriptor ?: return true
        val autor = archivo.descriptor?.autorIk ?: return false
        return verificar(archivo) && esAutorizado(archivo.comunidadId, autor)
    }

    private suspend fun procesarListaRecibida(cuenta: String, comunidadId: String, peer: String, rawJson: String) {
        GestorMuroComunidades.inicializar(context)
        val recibidos = runCatching { json.decodeFromString<List<ArchivoComunidad>>(rawJson) }.getOrDefault(emptyList())
        val nuevasCopias = mutableMapOf<Origen, Copia>()
        val ahora = System.currentTimeMillis()
        for (archivo in recibidos.take(100)) {
            if (miIdProveedor() != cuenta) return
            if (archivo.comunidadId != comunidadId || !esIdSeguro(archivo.id) || !descriptorAutorizado(archivo)) continue
            val descriptor = archivo.descriptor ?: continue
            val anterior = descriptorGuardado(comunidadId, archivo.id)
            val previo = anterior?.descriptor
            if (previo == null && !anterior?.url.isNullOrBlank()) continue
            if (previo != null && (previo.autorIk != descriptor.autorIk || descriptor.revision < previo.revision ||
                    (descriptor.revision == previo.revision && descriptor != previo))
            ) continue
            if (previo != descriptor) {
                // La ruta es local; solo se conserva si la versión firmada sigue apuntando a los mismos bytes.
                val ruta = anterior?.url?.takeIf { previo?.sha256 == descriptor.sha256 &&
                    anterior.tamanoBytes == archivo.tamanoBytes }.orEmpty()
                GestorMuroComunidades.guardarArchivo(comunidadId, archivo.copy(url = ruta), confirmarEscritura = true)
            }
            nuevasCopias[Origen(ArchivoId(cuenta, comunidadId, archivo.id), peer)] = Copia(descriptor, ahora)
        }
        copias.update { anteriores ->
            (anteriores.filterValues { ahora - it.momento <= COPIA_TTL_MS } + nuevasCopias).toList().takeLast(500).toMap()
        }
    }

    private fun archivoLocal(comunidadId: String, archivoId: String, nombre: String = "$archivoId.dat"): File? {
        if (!esIdSeguro(comunidadId) || !esIdSeguro(archivoId)) return null
        val baseDir = File(context.filesDir, "media/comunidades").canonicalFile
        val dir = File(baseDir, comunidadId)
        val file = File(dir, nombre)
        return file.takeIf { dir.canonicalFile == dir && file.canonicalFile == file }
    }

    private fun archivoPublicado(archivo: ArchivoComunidad): File? {
        val nombre = File(archivo.url).name
        if (!archivo.esNombreLocal(nombre)) return null
        return archivoLocal(archivo.comunidadId, archivo.id, nombre)
            ?.takeIf { archivo.url == it.absolutePath && it.isFile }
    }

    private fun retirarReplicasAnteriores(destino: File, archivoId: String) {
        runCatching {
            val patron = Regex("${Regex.escape(archivoId)}\\.[0-9a-f]{64}\\.replica\\.dat(?:\\.cif)?")
            destino.parentFile?.listFiles().orEmpty().forEach { anterior ->
                if (anterior != destino && patron.matches(anterior.name) && anterior.isFile && anterior.canonicalFile == anterior) {
                    anterior.delete()
                }
            }
        }.onFailure { Log.w(TAG, "No se pudieron retirar las réplicas anteriores (${it.javaClass.simpleName})") }
    }

    private fun abrirArchivo(file: File): SeekableByteChannel = almacenArchivos?.abrir(file) ?: file.inputStream().channel

    private fun hashArchivo(entrada: SeekableByteChannel): String {
        entrada.position(0)
        return hashCanal(entrada)
    }

    private fun hashCanal(entrada: ReadableByteChannel): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteBuffer.allocate(CHUNK_SIZE_BYTES)
        var total = 0L
        while (true) {
            val leidos = entrada.read(buffer)
            if (leidos < 0) break
            total += leidos
            if (total > CHUNK_SIZE_BYTES.toLong() * MAX_TOTAL_CHUNKS) {
                throw java.io.IOException("Archivo LAN fuera del límite de tamaño.")
            }
            digest.update(buffer.array(), 0, leidos)
            buffer.clear()
        }
        return digest.digest().toHex()
    }

    private fun <T> leerParcial(descarga: Descarga, tramos: Int, tamano: Long, leer: (InputStream) -> T): T {
        val cifrado = descarga.cifrado ?: return descarga.archivo.inputStream().use(leer)
        return cifrado.leerCompleto(descarga.archivo, tramos, tamano, leer)
    }

    private suspend fun enviarArchivoEnChunks(
        id: DescargaId, desde: Int, hashEsperado: String, conVentanas: Boolean
    ) {
        val comunidadId = id.comunidad
        val archivoId = id.archivo
        if (id.foto) {
            GestorMuroComunidades.inicializar(context)
            val publicacion = GestorMuroComunidades.obtenerPublicaciones(comunidadId).firstOrNull {
                val foto = it.fotoLan
                it.fotoLanLocal && foto != null && foto.esValida() && foto.sha256 == hashEsperado && idFoto(it) == archivoId
            } ?: return
            val foto = publicacion.fotoLan ?: return
            val ruta = publicacion.imagenUri ?: return
            val bytes = AlmacenMediaPerfil.leerImagenLocal(ruta, foto.tamanoBytes) ?: return
            if (bytes.size != foto.tamanoBytes || AlmacenMediaPerfil.calcularHashSha256(bytes) != foto.sha256) return
            enviarTramos(id, desde, hashEsperado, conVentanas, bytes.size.toLong(), foto.sha256) { posicion, cantidad ->
                bytes.copyOfRange(posicion.toInt(), posicion.toInt() + cantidad)
            }
            return
        }
        val descriptor = descriptorGuardado(comunidadId, archivoId)?.takeIf { it.comunidadId == comunidadId }
        val file = if (verificarDescriptor == null) archivoLocal(comunidadId, archivoId)?.takeIf { it.isFile }
            else descriptor?.let(::archivoPublicado)
        if (file == null) return
        abrirArchivo(file).use { entrada ->
            val tamano = entrada.size().takeIf { it in 0L..CHUNK_SIZE_BYTES.toLong() * MAX_TOTAL_CHUNKS } ?: return
            val hash = if (verificarDescriptor != null) {
                if (descriptor == null || descriptor.tamanoBytes != tamano || !descriptorAutorizado(descriptor)) return
                val firmado = descriptor.descriptor?.sha256 ?: return
                // Las ventanas siguientes reutilizan el hash firmado; el receptor verifica la copia completa.
                if (desde == 0 || hashEsperado != firmado) {
                    if (hashArchivo(entrada) != firmado) return
                    if (file.name.removeSuffix(ArchivoComunidad.SUFIJO_CIFRADO_LOCAL) == descriptor.nombreReplicaLan()) {
                        synchronized(GestorMuroComunidades) {
                            if (descriptorGuardado(comunidadId, archivoId) == descriptor && archivoPublicado(descriptor) == file) {
                                retirarReplicasAnteriores(file, archivoId)
                            }
                        }
                    }
                }
                firmado
            } else hashArchivo(entrada)
            enviarTramos(id, desde, hashEsperado, conVentanas, tamano, hash) { posicion, cantidad ->
                entrada.position(posicion)
                val chunk = ByteBuffer.allocate(cantidad)
                while (chunk.hasRemaining()) {
                    if (entrada.read(chunk) < 0) throw EOFException("Archivo LAN truncado.")
                }
                chunk.array()
            }
        }
    }

    private suspend fun enviarTramos(
        id: DescargaId, desde: Int, hashEsperado: String, conVentanas: Boolean,
        tamano: Long, hash: String, leer: (Long, Int) -> ByteArray
    ) {
        val (miId, destinatarioId, comunidadId, archivoId) = id
        val totalChunks = ((tamano + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES).toInt().coerceAtLeast(1)
        val inicio = desde.takeIf { hash == hashEsperado && it in 0 until totalChunks } ?: 0
        val fin = if (conVentanas) minOf(totalChunks, (inicio / TRAMOS_POR_VENTANA + 1) * TRAMOS_POR_VENTANA)
            else totalChunks
        val tipo = if (conVentanas) "CHUNK_FILE_V2" else "CHUNK_FILE"
        for (i in inicio until fin) {
            if (miIdProveedor() != miId || !esAutorizado(comunidadId, miId) ||
                !esAutorizado(comunidadId, destinatarioId)
            ) return
            val posicion = i.toLong() * CHUNK_SIZE_BYTES
            val chunk = leer(posicion, minOf(CHUNK_SIZE_BYTES.toLong(), tamano - posicion).toInt())
            val base64 = Base64.encodeToString(chunk, Base64.NO_WRAP)
            val paquete = PaqueteMesh(
                id = UUID.randomUUID().toString(),
                chatId = id.canal(),
                remitenteId = miId,
                destinatarioId = destinatarioId,
                contenido = "$tipo:$comunidadId:$archivoId:$i:$totalChunks:$hash:$base64",
                ttl = if (id.foto) 1 else PaqueteMesh.TTL_POR_DEFECTO
            )
            if (!router.enviarPorTransporte(destinatarioId, paquete, SOLO_LAN)) return
        }
    }

    private suspend fun recibirChunk(
        id: DescargaId,
        chunkIndex: Int,
        totalChunks: Int,
        hash: String,
        base64Data: String,
        conVentanas: Boolean
    ) {
        val descarga = descargasSolicitadas[id] ?: return
        if (miIdProveedor() != id.cuenta || System.currentTimeMillis() - descarga.ultimaActividad > SOLICITUD_TTL_MS) return
        if (totalChunks !in 1..MAX_TOTAL_CHUNKS || chunkIndex !in 0 until totalChunks || !SHA256_REGEX.matches(hash) ||
            base64Data.length > 4 * ((CHUNK_SIZE_BYTES + 2) / 3)
        ) return
        val bytes = runCatching { Base64.decode(base64Data, Base64.NO_WRAP) }.getOrNull() ?: return
        if (bytes.size > CHUNK_SIZE_BYTES || (chunkIndex < totalChunks - 1 && bytes.size != CHUNK_SIZE_BYTES)) return
        val tamanoEsperado = descarga.tamanoEsperado
        if (tamanoEsperado != null) {
            val longitudRestante = tamanoEsperado - chunkIndex.toLong() * CHUNK_SIZE_BYTES
            val totalEsperado = (tamanoEsperado + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES
            if (hash != descarga.hashEsperado || totalChunks.toLong() != totalEsperado ||
                bytes.size.toLong() != minOf(CHUNK_SIZE_BYTES.toLong(), longitudRestante)
            ) return
        }
        val progreso = descarga.progreso?.takeIf { it.totalChunks == totalChunks && it.hash == hash }
        if ((progreso?.siguiente ?: 0) != chunkIndex) return
        if (descarga.usaVentanas == true && !conVentanas) return
        val temporal = descarga.archivo
        // Solo el receptor modifica el contenido de los parciales; contar en disco en lugar de reservar RAM.
        val cifrado = descarga.cifrado
        val tamanoTramoEnDisco = bytes.size + (cifrado?.sobrecargaPorTramo ?: 0)
        if (archivosTemporalesLan().sumOf { it.length() } + tamanoTramoEnDisco > MAX_TEMP_BYTES) return
        temporal.parentFile?.mkdirs()
        if (cifrado != null) {
            cifrado.guardar(temporal, chunkIndex, bytes)
        } else {
            RandomAccessFile(temporal, "rw").use { salida ->
                val posicion = chunkIndex.toLong() * CHUNK_SIZE_BYTES
                salida.setLength(posicion)
                salida.seek(posicion)
                salida.write(bytes)
                salida.fd.sync()
            }
        }
        val siguiente = chunkIndex + 1
        descarga.usaVentanas = conVentanas
        descarga.ultimaActividad = System.currentTimeMillis()
        descarga.primerTramo?.complete(true)
        val tamano = chunkIndex.toLong() * CHUNK_SIZE_BYTES + bytes.size
        actualizarProgreso(id.archivoId(), ProgresoArchivoLan.Descargando(tamano, tamanoEsperado ?: 0L))
        if (siguiente < totalChunks) {
            val marca = android.util.AtomicFile(descarga.marca)
            val salida = marca.startWrite()
            try {
                salida.write("$hash:$totalChunks:$siguiente".toByteArray(Charsets.UTF_8))
                marca.finishWrite(salida)
            } catch (error: java.io.IOException) {
                marca.failWrite(salida)
                throw error
            }
            descarga.progreso = Progreso(hash, totalChunks, siguiente)
            if (conVentanas && siguiente % TRAMOS_POR_VENTANA == 0) {
                scope.launch { solicitarTramo(id, descarga) }
            }
            return
        }

        try {
            if (leerParcial(descarga, totalChunks, tamano) { hashCanal(Channels.newChannel(it)) } != hash ||
                descargasSolicitadas[id] !== descarga || miIdProveedor() != id.cuenta ||
                !esAutorizado(id.comunidad, id.cuenta) || !esAutorizado(id.comunidad, id.peer)
            ) {
                actualizarProgreso(id.archivoId(), ProgresoArchivoLan.Fallo)
                return
            }
            val foto = descarga.foto
            if (foto != null) {
                val esperadoFoto = foto.fotoLan ?: return
                if (tamano != esperadoFoto.tamanoBytes.toLong()) return
                val bytes = ByteArray(esperadoFoto.tamanoBytes)
                leerParcial(descarga, totalChunks, tamano) { java.io.DataInputStream(it).readFully(bytes) }
                if (!AlmacenMediaPerfil.esImagenValida(bytes)) return
                val ruta = AlmacenMediaPerfil.guardarFotoMural(bytes)
                var guardada = false
                try {
                    if (esAutorizado(id.comunidad, id.cuenta) && esAutorizado(id.comunidad, id.peer) &&
                        descargasSolicitadas[id] === descarga && miIdProveedor() == id.cuenta
                    ) {
                        guardada = GestorMuroComunidades.guardarFotoLan(id.comunidad, foto, ruta)
                    }
                } finally {
                    if (!guardada) AlmacenMediaPerfil.borrarFotoMural(ruta)
                }
                descarga.finalizada?.complete(guardada)
                return
            }
            val esperado = descarga.descriptor
            val vigente = descriptorGuardado(id.comunidad, id.archivo)
            if (esperado != null && (vigente == null || vigente.descriptor != esperado.descriptor ||
                    vigente.tamanoBytes != tamano || !descriptorAutorizado(vigente))
            ) {
                actualizarProgreso(id.archivoId(), ProgresoArchivoLan.Fallo)
                return
            }
            val replica = esperado?.let { it.nombreReplicaLan() ?: return }
            val cifrar = replica != null && almacenArchivos != null
            val nombre = (replica ?: "${id.archivo}.dat") + if (cifrar) ArchivoComunidad.SUFIJO_CIFRADO_LOCAL else ""
            val destFile = archivoLocal(id.comunidad, id.archivo, nombre) ?: return
            val preparado = if (cifrar) leerParcial(descarga, totalChunks, tamano) {
                checkNotNull(almacenArchivos).preparar(destFile, it, tamano, hash)
            } else temporal
            try {
                if (cifrar && (!esAutorizado(id.comunidad, id.cuenta) || !esAutorizado(id.comunidad, id.peer))) {
                    actualizarProgreso(id.archivoId(), ProgresoArchivoLan.Fallo)
                    return
                }
                // La cuota del inventario no puede retirar esta ruta entre su publicación y el guardado.
                synchronized(GestorMuroComunidades) {
                    if (descriptorGuardado(id.comunidad, id.archivo) != vigente ||
                        descargasSolicitadas[id] !== descarga || miIdProveedor() != id.cuenta
                    ) {
                        actualizarProgreso(id.archivoId(), ProgresoArchivoLan.Fallo)
                        return
                    }
                    Files.move(preparado.toPath(), destFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    vigente?.let {
                        try {
                            GestorMuroComunidades.guardarArchivo(
                                id.comunidad, it.copy(url = destFile.absolutePath, tamanoBytes = tamano), confirmarEscritura = true
                            )
                        } catch (e: java.io.IOException) {
                            if (it.url.isBlank() || (replica != null && it.url != destFile.absolutePath)) destFile.delete()
                            throw e
                        }
                    }
                    if (replica != null) {
                        retirarReplicasAnteriores(destFile, id.archivo)
                    }
                }
            } finally {
                if (preparado != temporal) preparado.delete()
            }
            actualizarProgreso(id.archivoId(), ProgresoArchivoLan.Completo)
        } catch (e: Exception) {
            actualizarProgreso(id.archivoId(), ProgresoArchivoLan.Fallo)
            throw e
        } finally {
            if (descargasSolicitadas.remove(id, descarga)) borrarParcial(descarga)
            descarga.finalizada?.complete(false)
        }
    }
}
