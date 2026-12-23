package com.renea.arete_social.data.network.wifi

import android.content.Context
import com.renea.arete_social.AdjuntoPreparado
import com.renea.arete_social.ChatMediaLan
import com.renea.arete_social.EstadoMediaChat
import com.renea.arete_social.data.local.media.AlmacenMediaChatPrivado
import com.renea.arete_social.data.local.media.CifradorAdjuntoChat
import com.renea.arete_social.data.local.media.ParcialLanCifrado
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Semaphore
import com.renea.arete_social.data.local.media.VideoCifradoDataSource
import com.renea.arete_social.domain.util.toHex

/**
 * Gestor de transferencia LAN aislado para adjuntos privados de chat (`chat-media-lan:`).
 * Nunca reutiliza `com-files-lan:` ni endpoints comunitarios.
 * Todos los bytes viajan cifrados extremo a extremo con CEK por adjunto + AES-256-GCM (AAD),
 * además del sobre anónimo `ProteccionMesh` en `SOLO_LAN`.
 */
class GestorMediaChatLan(
    context: Context,
    private val router: MessageRouter,
    private val miIdProveedor: () -> String?,
    private val mismoUsuario: (String, String) -> Boolean = { a, b -> a.equals(b, ignoreCase = true) },
    private val estaBloqueado: (String) -> Boolean = { false },
    private val esParticipanteChat: suspend (chatId: String, usuarioId: String) -> Boolean = { _, _ -> false },
    private val paresLanProveedor: () -> List<String> = { emptyList() },
    private val relojMs: () -> Long = { System.currentTimeMillis() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ChatMediaLan {
    companion object {
        const val CHAT_PREFIX = ProtocoloCanalesMesh.CANAL_CHAT_MEDIA_LAN_PREFIX
        private const val CHUNK_SIZE_BYTES = 8_000
        private const val SOBRECARGA_GCM_TRAMO = 28
        private const val CHUNK_CIPHER_BYTES = CHUNK_SIZE_BYTES + SOBRECARGA_GCM_TRAMO
        private const val MAX_FOTO_BYTES = 4 * 1024 * 1024L
        const val MAX_VIDEO_BYTES = ChatMediaLan.MAX_VIDEO_BYTES
        const val MAX_VIDEO_DURACION_MS = ChatMediaLan.MAX_VIDEO_DURACION_MS
        private const val OFERTA_TTL_MS = 24 * 60 * 60_000L
        private val SOLO_LAN = setOf("wifi")
        private val SAFE_ID = Regex("^[a-zA-Z0-9_-]{1,64}$")
    }

    data class Oferta(
        val attachmentId: String,
        val chatId: String,
        val remitenteId: String,
        val destinatarioId: String?,
        val sha256Cipher: String,
        val totalBytes: Int,
        val totalChunks: Int,
        val expiraEnMs: Long,
        val esVideo: Boolean = false,
        @Volatile var revocada: Boolean = false
    )

    private data class DescargaActiva(
        val attachmentId: String,
        val chatId: String,
        val remitenteId: String,
        val peerProveedor: String,
        val cek: ByteArray,
        val sha256PlainEsperado: String,
        val sha256CipherEsperado: String?,
        val totalChunks: Int,
        val tamanoPlain: Long,
        val tamanoCipher: Long,
        val esVideo: Boolean,
        val parcial: ParcialLanCifrado,
        val archivoParcial: java.io.File,
        @Volatile var siguienteIndice: Int = 0,
        @Volatile var cancelada: Boolean = false
    )

    private val appContext = context.applicationContext
    private val almacen = AlmacenMediaChatPrivado(appContext)
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val ofertasSalientes = ConcurrentHashMap<String, Oferta>()
    private val descargas = ConcurrentHashMap<String, DescargaActiva>()
    private val cupoVideo = Semaphore(1)
    private val _estados = MutableStateFlow<Map<String, EstadoMediaChat>>(emptyMap())
    override val estados: StateFlow<Map<String, EstadoMediaChat>> = _estados.asStateFlow()

    private var jobEscucha: Job? = null

    override fun miUsuarioIdActual(): String? = miIdProveedor()
    override fun tieneFotoLocal(attachmentId: String): Boolean = almacen.tieneFotoLocal(attachmentId)
    override fun tieneVideoLocal(attachmentId: String): Boolean = almacen.tieneVideoLocal(attachmentId)
    override fun leerFotoLocal(attachmentId: String): ByteArray? =
        if (almacen.validarId(attachmentId)) almacen.leerFotoLocal(attachmentId) else null

    fun iniciar() {
        if (jobEscucha?.isActive == true) return
        almacen.limpiarParcialesHuerfanos()
        jobEscucha = scope.launch {
            router.todosLosPaquetesEntrantes()
                .filter { it.chatId.startsWith(CHAT_PREFIX) }
                .collect { paquete ->
                    procesarPaquete(paquete)
                }
        }
    }

    fun detener() {
        jobEscucha?.cancel()
        jobEscucha = null
    }

    /**
     * Prepara, cifra con CEK única y registra una foto para envío seguro.
     * Guarda tanto la copia cifrada de transporte como la copia privada local del remitente.
     */
    override suspend fun prepararFotoParaEnvio(
        chatId: String,
        remitenteId: String,
        destinatarioId: String?,
        jpegPlainBytes: ByteArray,
        width: Int,
        height: Int
    ): AdjuntoPreparado = withContext(ioDispatcher) {
        require(jpegPlainBytes.size in 1..MAX_FOTO_BYTES.toInt()) { "La foto supera el límite permitido." }
        val attachmentId = "att_" + UUID.randomUUID().toString().replace("-", "").take(24)
        _estados.update { it + (attachmentId to EstadoMediaChat.Preparando) }

        val cek = CifradorAdjuntoChat.generarClaveContenido()
        val aad = CifradorAdjuntoChat.construirAad(attachmentId, chatId, remitenteId)
        val cipherBytes = CifradorAdjuntoChat.cifrar(jpegPlainBytes, cek, aad)
        val shaPlain = CifradorAdjuntoChat.sha256Hex(jpegPlainBytes)
        val shaCipher = CifradorAdjuntoChat.sha256Hex(cipherBytes)

        almacen.guardarPayloadTransporte(attachmentId, cipherBytes)
        almacen.guardarFotoDescifradaEnReposo(attachmentId, jpegPlainBytes)

        val totalChunks = ((cipherBytes.size + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES).coerceAtLeast(1)
        ofertasSalientes[attachmentId] = Oferta(
            attachmentId = attachmentId,
            chatId = chatId,
            remitenteId = remitenteId,
            destinatarioId = destinatarioId,
            sha256Cipher = shaCipher,
            totalBytes = cipherBytes.size,
            totalChunks = totalChunks,
            expiraEnMs = relojMs() + OFERTA_TTL_MS
        )
        _estados.update { it + (attachmentId to EstadoMediaChat.Verificada) }

        AdjuntoPreparado(
            attachmentId = attachmentId,
            mime = "image/jpeg",
            bytesPlain = jpegPlainBytes.size.toLong(),
            sha256Plain = shaPlain,
            sha256Cipher = shaCipher,
            width = width,
            height = height,
            cekBase64 = Base64.getEncoder().encodeToString(cek)
        )
    }

    /**
     * Prepara y cifra un vídeo MP4 por streaming en bloques (máx. 30 s, 25 MiB) sin cargarlo en RAM.
     */
    override suspend fun prepararVideoParaEnvio(
        uri: android.net.Uri,
        chatId: String,
        remitenteId: String,
        destinatarioId: String?
    ): AdjuntoPreparado = withContext(ioDispatcher) {
        val retriever = android.media.MediaMetadataRetriever()
        val duracionMs: Long
        val width: Int
        val height: Int
        try {
            retriever.setDataSource(appContext, uri)
            duracionMs = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            width = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        } finally {
            runCatching { retriever.release() }
        }
        require(duracionMs in 1L..MAX_VIDEO_DURACION_MS) { "El vídeo debe durar entre 1 y 30 segundos." }

        val attachmentId = "vid_" + UUID.randomUUID().toString().replace("-", "").take(24)
        _estados.update { it + (attachmentId to EstadoMediaChat.Preparando) }

        val cek = CifradorAdjuntoChat.generarClaveContenido()
        val aadBase = CifradorAdjuntoChat.construirAad(attachmentId, chatId, remitenteId)
        val destino = almacen.archivoVideoLocal(attachmentId)
        val temporal = File.createTempFile("vid-chat-", ".tmp", destino.parentFile)

        val digestPlain = MessageDigest.getInstance("SHA-256")
        val digestCipher = MessageDigest.getInstance("SHA-256")
        var totalPlain = 0L
        var totalCipher = 0L
        var idx = 0

        try {
            appContext.contentResolver.openInputStream(uri)?.use { entrada ->
                FileOutputStream(temporal).use { salida ->
                    val buffer = ByteArray(CHUNK_SIZE_BYTES)
                    while (true) {
                        var leido = 0
                        while (leido < CHUNK_SIZE_BYTES) {
                            val n = entrada.read(buffer, leido, CHUNK_SIZE_BYTES - leido)
                            if (n < 0) break
                            leido += n
                        }
                        if (leido <= 0) break
                        totalPlain += leido
                        require(totalPlain <= MAX_VIDEO_BYTES) { "El vídeo supera el límite de 25 MiB." }

                        val chunkPlain = if (leido == CHUNK_SIZE_BYTES) buffer else buffer.copyOf(leido)
                        digestPlain.update(chunkPlain)
                        val aadTramo = aadBase + "|$idx".toByteArray(Charsets.UTF_8)
                        val chunkCipher = CifradorAdjuntoChat.cifrar(chunkPlain, cek, aadTramo)
                        digestCipher.update(chunkCipher)
                        salida.write(chunkCipher)
                        totalCipher += chunkCipher.size
                        idx++
                    }
                    salida.fd.sync()
                }
            } ?: error("No se pudo abrir el vídeo seleccionado.")

            require(totalPlain > 0L) { "El vídeo está vacío." }
            Files.move(temporal.toPath(), destino.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: Exception) {
            temporal.delete()
            destino.delete()
            _estados.update { it + (attachmentId to EstadoMediaChat.Error(e.message ?: "Error al preparar vídeo")) }
            throw e
        }

        val shaPlain = digestPlain.digest().toHex()
        val shaCipher = digestCipher.digest().toHex()
        ofertasSalientes[attachmentId] = Oferta(
            attachmentId = attachmentId,
            chatId = chatId,
            remitenteId = remitenteId,
            destinatarioId = destinatarioId,
            sha256Cipher = shaCipher,
            totalBytes = totalCipher.toInt(),
            totalChunks = idx,
            expiraEnMs = relojMs() + OFERTA_TTL_MS,
            esVideo = true
        )
        _estados.update { it + (attachmentId to EstadoMediaChat.Verificada) }

        AdjuntoPreparado(
            attachmentId = attachmentId,
            mime = "video/mp4",
            bytesPlain = totalPlain,
            sha256Plain = shaPlain,
            sha256Cipher = shaCipher,
            width = width,
            height = height,
            cekBase64 = Base64.getEncoder().encodeToString(cek),
            duracionMs = duracionMs,
            esVideo = true
        )
    }

    override fun abrirVideoDataSource(
        attachmentId: String,
        chatId: String,
        remitenteId: String,
        cekBase64: String,
        tamanoPlain: Long
    ): VideoCifradoDataSource? {
        if (!SAFE_ID.matches(attachmentId)) return null
        val archivo = almacen.archivoVideoLocal(attachmentId)
        if (!archivo.isFile) return null
        val cek = runCatching { Base64.getDecoder().decode(cekBase64) }.getOrNull() ?: return null
        if (cek.size != 32) return null
        val aadBase = CifradorAdjuntoChat.construirAad(attachmentId, chatId, remitenteId)
        return VideoCifradoDataSource(archivo, tamanoPlain, CHUNK_SIZE_BYTES, cek, aadBase)
    }

    /**
     * Solicita descargar una foto o vídeo compartido por LAN si aún no está en almacenamiento privado.
     */
    override fun solicitarDescarga(
        attachmentId: String,
        chatId: String,
        remitenteId: String,
        cekBase64: String?,
        sha256Plain: String,
        sha256Cipher: String?,
        bytesPlain: Long,
        esVideo: Boolean
    ) {
        if (!SAFE_ID.matches(attachmentId)) {
            _estados.update { it + (attachmentId to EstadoMediaChat.Error("Identificador inválido")) }
            return
        }
        val yaLocal = if (esVideo) almacen.tieneVideoLocal(attachmentId) else almacen.tieneFotoLocal(attachmentId)
        if (yaLocal) {
            _estados.update { it + (attachmentId to EstadoMediaChat.Verificada) }
            return
        }
        if (estaBloqueado(remitenteId)) {
            _estados.update { it + (attachmentId to EstadoMediaChat.Error("Remitente bloqueado")) }
            return
        }
        val cek = cekBase64?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
        if (cek == null || cek.size != 32) {
            _estados.update { it + (attachmentId to EstadoMediaChat.Error("Clave de adjunto no disponible")) }
            return
        }
        val maxBytes = if (esVideo) MAX_VIDEO_BYTES else MAX_FOTO_BYTES
        if (bytesPlain !in 1L..maxBytes) {
            _estados.update { it + (attachmentId to EstadoMediaChat.Error("Tamaño de adjunto no permitido")) }
            return
        }
        if (descargas.containsKey(attachmentId)) return

        val pares = paresLanProveedor()
        val proveedor = pares.firstOrNull { mismoUsuario(it, remitenteId) }
        if (proveedor == null) {
            _estados.update { it + (attachmentId to EstadoMediaChat.PendienteLan) }
            return
        }

        val tramosPlain = contarTramos(bytesPlain, CHUNK_SIZE_BYTES)
        val tamanoCipherEstimado = if (esVideo) {
            bytesPlain + tramosPlain.toLong() * SOBRECARGA_GCM_TRAMO
        } else {
            bytesPlain + SOBRECARGA_GCM_TRAMO
        }
        val chunkTransportSize = if (esVideo) CHUNK_CIPHER_BYTES else CHUNK_SIZE_BYTES
        val totalChunks = contarTramos(tamanoCipherEstimado, chunkTransportSize)
        val parcial = ParcialLanCifrado(appContext, chunkTransportSize)
        val archivoParcial = almacen.archivoParcial(attachmentId).apply { delete() }

        val descarga = DescargaActiva(
            attachmentId = attachmentId,
            chatId = chatId,
            remitenteId = remitenteId,
            peerProveedor = proveedor,
            cek = cek,
            sha256PlainEsperado = sha256Plain,
            sha256CipherEsperado = sha256Cipher,
            totalChunks = totalChunks,
            tamanoPlain = bytesPlain,
            tamanoCipher = tamanoCipherEstimado,
            esVideo = esVideo,
            parcial = parcial,
            archivoParcial = archivoParcial
        )
        descargas[attachmentId] = descarga
        _estados.update { it + (attachmentId to EstadoMediaChat.Descargando(0, totalChunks)) }

        scope.launch {
            if (esVideo) cupoVideo.acquire()
            try {
                pedirTramo(descarga, 0)
                delay(if (esVideo) 45_000L else 15_000L)
                if (descargas[attachmentId] === descarga && !descarga.cancelada) {
                    descargas.remove(attachmentId)
                    archivoParcial.delete()
                    _estados.update { it + (attachmentId to EstadoMediaChat.PendienteLan) }
                }
            } finally {
                if (esVideo) cupoVideo.release()
            }
        }
    }

    private fun contarTramos(bytes: Long, porTramo: Int): Int =
        ((bytes + porTramo - 1) / porTramo).toInt()

    override fun cancelarYLimpiar(attachmentId: String) {
        ofertasSalientes[attachmentId]?.revocada = true
        ofertasSalientes.remove(attachmentId)
        descargas.remove(attachmentId)?.let {
            it.cancelada = true
            it.archivoParcial.delete()
        }
        almacen.eliminarAdjunto(attachmentId)
        _estados.update { it + (attachmentId to EstadoMediaChat.Cancelada) }
    }

    /**
     * Verifica estrictamente si [peerId] tiene permiso para descargar [oferta].
     * Bloquea terceros en la misma LAN, ofertas expiradas/revocadas y usuarios bloqueados.
     */
    internal suspend fun estaAutorizadoParaOferta(oferta: Oferta, peerId: String): Boolean {
        if (oferta.revocada) return false
        if (relojMs() > oferta.expiraEnMs) return false
        if (peerId.isBlank() || estaBloqueado(peerId)) return false
        val dest = oferta.destinatarioId
        return if (dest != null) {
            mismoUsuario(peerId, dest)
        } else {
            esParticipanteChat(oferta.chatId, peerId)
        }
    }

    private suspend fun pedirTramo(descarga: DescargaActiva, indice: Int) {
        val miId = miIdProveedor() ?: return
        val paquete = router.firmarPaquete(
            PaqueteMesh(
                id = UUID.randomUUID().toString(),
                chatId = "$CHAT_PREFIX${descarga.attachmentId}",
                remitenteId = miId,
                destinatarioId = descarga.peerProveedor,
                contenido = "GET|${descarga.attachmentId}|$indice",
                timestamp = relojMs()
            )
        )
        router.enviarPorTransporte(descarga.peerProveedor, paquete, SOLO_LAN)
    }

    internal suspend fun procesarPaquete(paquete: PaqueteMesh) {
        val partes = paquete.contenido.split("|")
        when (partes.getOrNull(0)) {
            "GET" -> {
                val attachmentId = partes.getOrNull(1) ?: return
                val indice = partes.getOrNull(2)?.toIntOrNull() ?: return
                if (!SAFE_ID.matches(attachmentId) || indice < 0) return

                val oferta = ofertasSalientes[attachmentId] ?: return
                if (!estaAutorizadoParaOferta(oferta, paquete.remitenteId)) return
                if (indice >= oferta.totalChunks) return

                val tramo = if (oferta.esVideo) {
                    val archivoVid = almacen.archivoVideoLocal(attachmentId)
                    if (!archivoVid.isFile) return
                    val pos = indice.toLong() * CHUNK_CIPHER_BYTES
                    if (pos >= archivoVid.length()) return
                    val len = minOf(CHUNK_CIPHER_BYTES.toLong(), archivoVid.length() - pos).toInt()
                    val buf = ByteArray(len)
                    RandomAccessFile(archivoVid, "r").use { raf ->
                        raf.seek(pos)
                        raf.readFully(buf)
                    }
                    buf
                } else {
                    val cipherBytes = almacen.leerPayloadTransporte(attachmentId) ?: return
                    val inicio = indice * CHUNK_SIZE_BYTES
                    if (inicio >= cipherBytes.size) return
                    val fin = minOf(inicio + CHUNK_SIZE_BYTES, cipherBytes.size)
                    cipherBytes.copyOfRange(inicio, fin)
                }
                val b64 = Base64.getEncoder().encodeToString(tramo)
                val miId = miIdProveedor() ?: return

                val respuesta = router.firmarPaquete(
                    PaqueteMesh(
                        id = UUID.randomUUID().toString(),
                        chatId = "$CHAT_PREFIX$attachmentId",
                        remitenteId = miId,
                        destinatarioId = paquete.remitenteId,
                        contenido = "CHUNK|$attachmentId|$indice|${oferta.totalChunks}|$b64",
                        timestamp = relojMs()
                    )
                )
                router.enviarPorTransporte(paquete.remitenteId, respuesta, SOLO_LAN)
            }

            "CHUNK" -> {
                val attachmentId = partes.getOrNull(1) ?: return
                val indice = partes.getOrNull(2)?.toIntOrNull() ?: return
                val total = partes.getOrNull(3)?.toIntOrNull() ?: return
                val b64 = partes.getOrNull(4) ?: return

                val descarga = descargas[attachmentId] ?: return
                if (descarga.cancelada) return
                if (!mismoUsuario(paquete.remitenteId, descarga.peerProveedor)) return
                if (indice != descarga.siguienteIndice || total != descarga.totalChunks) return

                val tramo = runCatching { Base64.getDecoder().decode(b64) }.getOrNull() ?: return
                val maxTramo = if (descarga.esVideo) CHUNK_CIPHER_BYTES else CHUNK_SIZE_BYTES
                if (tramo.isEmpty() || tramo.size > maxTramo) return

                runCatching {
                    descarga.parcial.guardar(descarga.archivoParcial, indice, tramo)
                }.onFailure {
                    descargas.remove(attachmentId)
                    descarga.archivoParcial.delete()
                    _estados.update { it + (attachmentId to EstadoMediaChat.Error("Error al guardar tramo")) }
                    return
                }

                descarga.siguienteIndice = indice + 1
                _estados.update {
                    it + (attachmentId to EstadoMediaChat.Descargando(descarga.siguienteIndice, total))
                }

                if (descarga.siguienteIndice < total) {
                    pedirTramo(descarga, descarga.siguienteIndice)
                } else {
                    finalizarDescarga(descarga)
                }
            }
        }
    }

    private fun finalizarDescarga(descarga: DescargaActiva) {
        descargas.remove(descarga.attachmentId)
        runCatching {
            if (descarga.esVideo) {
                val destino = almacen.archivoVideoLocal(descarga.attachmentId)
                val temporal = File.createTempFile("vid-rx-", ".tmp", destino.parentFile)
                val digestCipher = MessageDigest.getInstance("SHA-256")
                val digestPlain = MessageDigest.getInstance("SHA-256")
                val aadBase = CifradorAdjuntoChat.construirAad(
                    descarga.attachmentId,
                    descarga.chatId,
                    descarga.remitenteId
                )
                try {
                    descarga.parcial.leerCompleto(
                        descarga.archivoParcial,
                        descarga.totalChunks,
                        descarga.tamanoCipher
                    ) { input ->
                        FileOutputStream(temporal).use { salida ->
                            val buf = ByteArray(CHUNK_CIPHER_BYTES)
                            var idx = 0
                            while (idx < descarga.totalChunks) {
                                val plainEsperado = if (idx == descarga.totalChunks - 1) {
                                    (descarga.tamanoPlain - idx.toLong() * CHUNK_SIZE_BYTES).toInt()
                                } else {
                                    CHUNK_SIZE_BYTES
                                }
                                val cipherLen = plainEsperado + SOBRECARGA_GCM_TRAMO
                                var leido = 0
                                while (leido < cipherLen) {
                                    val n = input.read(buf, leido, cipherLen - leido)
                                    if (n < 0) error("Tramo de vídeo incompleto")
                                    leido += n
                                }
                                val chunkCipher = buf.copyOf(cipherLen)
                                digestCipher.update(chunkCipher)
                                val plain = CifradorAdjuntoChat.descifrar(
                                    chunkCipher,
                                    descarga.cek,
                                    aadBase + "|$idx".toByteArray(Charsets.UTF_8)
                                )
                                digestPlain.update(plain)
                                salida.write(chunkCipher)
                                idx++
                            }
                            salida.fd.sync()
                        }
                    }
                    descarga.archivoParcial.delete()
                    if (descarga.sha256CipherEsperado != null && digestCipher.digest().toHex() != descarga.sha256CipherEsperado) {
                        error("Integridad cifrada de vídeo inválida")
                    }
                    if (digestPlain.digest().toHex() != descarga.sha256PlainEsperado) {
                        error("Integridad de vídeo inválida")
                    }
                    Files.move(temporal.toPath(), destino.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } catch (e: Exception) {
                    temporal.delete()
                    throw e
                }
                _estados.update { it + (descarga.attachmentId to EstadoMediaChat.Verificada) }
                return
            }

            val cipherBytes = descarga.parcial.leerCompleto(
                descarga.archivoParcial,
                descarga.totalChunks,
                descarga.tamanoCipher
            ) { input ->
                val out = ByteArrayOutputStream()
                input.copyTo(out)
                out.toByteArray()
            }
            descarga.archivoParcial.delete()

            val shaCipherActual = CifradorAdjuntoChat.sha256Hex(cipherBytes)
            if (descarga.sha256CipherEsperado != null && shaCipherActual != descarga.sha256CipherEsperado) {
                error("Integridad cifrada inválida")
            }

            val aad = CifradorAdjuntoChat.construirAad(
                descarga.attachmentId,
                descarga.chatId,
                descarga.remitenteId
            )
            val plain = CifradorAdjuntoChat.descifrar(cipherBytes, descarga.cek, aad)
            val shaPlainActual = CifradorAdjuntoChat.sha256Hex(plain)
            if (shaPlainActual != descarga.sha256PlainEsperado) {
                error("Integridad de imagen inválida")
            }

            almacen.guardarFotoDescifradaEnReposo(descarga.attachmentId, plain)
            _estados.update { it + (descarga.attachmentId to EstadoMediaChat.Verificada) }
        }.onFailure { err ->
            descarga.archivoParcial.delete()
            almacen.eliminarAdjunto(descarga.attachmentId)
            _estados.update {
                it + (descarga.attachmentId to EstadoMediaChat.Error(err.message ?: "Archivo rechazado"))
            }
        }
    }
}
