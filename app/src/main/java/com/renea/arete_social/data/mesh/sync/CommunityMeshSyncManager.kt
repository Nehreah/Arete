package com.renea.arete_social.data.mesh.sync

import android.annotation.SuppressLint
import android.util.Base64
import android.util.Log
import androidx.room.withTransaction
import kotlin.time.Duration.Companion.milliseconds
import com.renea.arete_social.data.community.CommunityAuthority
import com.renea.arete_social.data.community.CommunityLedger
import com.renea.arete_social.data.community.CommunityMemberState
import com.renea.arete_social.data.community.CommunityRepositoryLocal
import com.renea.arete_social.data.community.EpochKeyManager
import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.local.room.entity.CommunityEntity
import com.renea.arete_social.data.local.room.entity.CommunityMemberEntity
import com.renea.arete_social.data.local.room.entity.LedgerOperationEntity
import com.renea.arete_social.data.local.room.entity.PeerProfileEntity
import com.renea.arete_social.data.protocol.OperationEnvelope
import com.renea.arete_social.data.protocol.OperationValidator
import com.renea.arete_social.data.remote.BuzonCiegoCripto
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.esTipoComunidadAbierta
import com.renea.arete_social.data.protocol.OwnerSpine
import com.renea.arete_social.domain.util.SyncLogger
import com.renea.arete_social.domain.util.toHex
import com.renea.arete_social.domain.util.hexToByteArray
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.builtins.ListSerializer
import com.renea.arete_social.feature.comunidades.PublicacionMuro
import com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades
import java.util.UUID

/**
 * Gestor de sincronización de comunidades sobre la red mallada (Mesh) P2P.
 *
 * Utiliza [CommunitySyncProtocol] y empaqueta las tramas como [PaqueteMesh] con
 * identificador de canal "community:sync:<communityIdHex>".
 */
@SuppressLint("NewApi")
class CommunityMeshSyncManager(
    private val database: AppLocalDatabase,
    private val messageRouter: MessageRouter,
    private val miUsuarioIdProveedor: () -> String?,
    private val communityRepositoryLocal: CommunityRepositoryLocal? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val resolverIdentidad: com.renea.arete_social.domain.repository.ResolverIdentidad? = null,
    private val signatureManager: com.renea.arete_social.data.identity.SignatureManager? = null,
    private val clavesEpoca: EpochKeyManager? = null,
    identidadMuro: IdentityManager? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val json = Json { ignoreUnknownKeys = true }
    private val firmasMuro = identidadMuro?.let(::FirmaPublicacionMuro)

    private val _eventosSincronizacion = MutableSharedFlow<SyncEvent>(replay = 1, extraBufferCapacity = 64)
    val eventosSincronizacion: SharedFlow<SyncEvent> = _eventosSincronizacion.asSharedFlow()

    // G-01: Cola de operaciones pendientes cuando se detecta un salto de secuencia (Gap Repair)
    private val colaPendientePorComunidad = java.util.concurrent.ConcurrentHashMap<String, MutableList<String>>()

    sealed class SyncEvent {
        data class ResumenEnviado(val communityIdHex: String, val ownerHeadSeq: Long) : SyncEvent()
        data class OperacionesRecibidas(val communityIdHex: String, val cantidad: Int) : SyncEvent()
        data class MiembrosActualizados(val communityIdHex: String) : SyncEvent()
        data class PublicacionesActualizadas(val communityIdHex: String) : SyncEvent()
        data class ErrorSincronizacion(val communityIdHex: String, val mensaje: String) : SyncEvent()
    }

    companion object {
        private const val TAG = "CommunityMeshSync"
        const val CHAT_PREFIX = "community:sync:"
        const val CHAT_DISCOVER = "community:sync:discover"
        const val PREFIX_DISCOVER = "COMM_SYNC_DISCOVER"
        const val PREFIX_SUMMARY = "COMM_SYNC_SUMMARY:"
        const val PREFIX_REQ = "COMM_SYNC_REQ:"
        const val PREFIX_RESP = "COMM_SYNC_RESP:"
        const val PREFIX_MEMBER_JOIN = "COMM_SYNC_JOIN:"
        const val PREFIX_MEMBER_LEAVE = "COMM_SYNC_LEAVE:"
        const val PREFIX_MEMBERS_SYNC = "COMM_SYNC_MEMBERS:"
        const val PREFIX_POST_NEW = "COMM_SYNC_POST:"
        const val PREFIX_POSTS_SYNC = "COMM_SYNC_POSTS:"
        private const val PREFIX_POSTS_REQ = "COMM_SYNC_POSTS_REQ"
        const val PREFIX_POST_LIKE = "COMM_SYNC_LIKE:"
        const val PREFIX_CIFRADO = "COMM_CIFRADO:"
        private const val CHUNK_SIZE_OPERACIONES = 5
        private val ID_SAFE_REGEX = Regex("^[a-zA-Z0-9_\\-]{2,130}$")
    }

    private fun esPublica(comunidad: CommunityEntity): Boolean =
        comunidad.tipo.esTipoComunidadAbierta()

    internal suspend fun esMiembroConAcceso(comunidadId: String, usuarioId: String): Boolean {
        val comunidad = database.communityDao().getCommunity(comunidadId) ?: return false
        return esMiembroAutorizado(comunidadId, usuarioId, comunidad, soloAdmin = false)
    }

    private suspend fun enviarComunidad(paquete: PaqueteMesh) {
        val canal = paquete.chatId
        val communityId = canal.removePrefix(CHAT_PREFIX)
        val gestionClaves = clavesEpoca
        if (gestionClaves == null || canal == CHAT_DISCOVER) {
            enviarPorMalla(paquete)
            return
        }
        val comunidad = database.communityDao().getCommunity(communityId) ?: return
        if (esPublica(comunidad)) {
            enviarPorMalla(paquete)
            return
        }
        if (!esMiembroAutorizado(communityId, paquete.remitenteId, comunidad, soloAdmin = false)) return
        val estado = communityRepositoryLocal?.getLedger(communityId)?.getState() ?: return
        val miIk = resolverIdentidad?.miIkHex()
        val destinos = paquete.destinatarioId?.let(::listOf) ?: estado.members
            .filter { (ik, miembro) -> ik != miIk && miembro.status == CommunityMemberState.MemberStatus.ACTIVE }
            .keys.mapNotNull { resolverIdentidad?.usuarioDe(it) }.distinct()
        // Una clave de época antigua no da derecho a recibir paquetes nuevos. El router añade
        // un sobre individual y solo los destinatarios vigentes reciben una copia.
        for (destino in destinos) {
            if (!esMiembroAutorizado(communityId, destino, comunidad, soloAdmin = false)) continue
            val dirigido = paquete.copy(id = UUID.randomUUID().toString(), destinatarioId = destino)
            val sobre = BuzonCiegoCripto.envolverSobreV2Comunidad(
                dirigido.contenido.toByteArray(Charsets.UTF_8), communityId, contexto(dirigido), gestionClaves
            ) ?: return
            val cuerpo = PREFIX_CIFRADO + Base64.encodeToString(sobre, Base64.NO_WRAP)
            if (cuerpo.length <= PaqueteMesh.MAX_CONTENIDO_MESH_CHARS) {
                enviarPorMalla(dirigido.copy(contenido = cuerpo))
            }
        }
    }

    private suspend fun enviarPorMalla(paquete: PaqueteMesh) {
        val destino = paquete.destinatarioId
        if (destino == null || !messageRouter.enviarADestino(destino, paquete)) {
            messageRouter.reenviar(paquete)
        }
    }

    private fun contexto(paquete: PaqueteMesh): String = paquete.copy(contenido = "").datosFirmados()

    /**
     * Anuncia todas las comunidades locales soberanas para que los pares cercanos las sincronicen,
     * e incluye la sincronización de miembros activos y publicaciones de la gaceta.
     */
    fun anunciarTodasLasComunidades() {
        scope.launch {
            runCatching {
                val comunidades = withContext(ioDispatcher) {
                    database.communityDao().getAllCommunities()
                }
                for (c in comunidades) {
                    if (clavesEpoca != null && !esPublica(c)) continue
                    val rawHex = c.communityIdHex
                    val clean = if (rawHex.length % 2 != 0) "0$rawHex" else rawHex
                    val bytes = ByteArray(clean.length / 2) { i ->
                        clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                    }
                    emitirResumenInventario(bytes)
                    emitirTodosLosMiembros(c.communityIdHex)
                    emitirTodasLasPublicaciones(c.communityIdHex)
                }
            }
        }
    }

    /**
     * Emite la adhesión o actualización de estado de un miembro de comunidad a toda la red mesh.
     */
    fun emitirUnionMiembro(
        communityIdHex: String,
        authorIkHex: String,
        role: String = "MEMBER",
        status: String = "ACTIVE",
        nombre: String? = null
    ) {
        val remitenteId = miUsuarioIdProveedor() ?: return
        scope.launch {
            runCatching {
                val nombreLimpio = nombre?.replace("|", " ")?.replace(";", " ") ?: ""
                val paquete = PaqueteMesh(
                    id = UUID.randomUUID().toString(),
                    chatId = "$CHAT_PREFIX$communityIdHex",
                    remitenteId = remitenteId,
                    contenido = "$PREFIX_MEMBER_JOIN$communityIdHex|$authorIkHex|$role|$status|$nombreLimpio"
                )
                enviarComunidad(paquete)
            }
        }
    }

    /**
     * Emite la salida o desactivación de un miembro de comunidad a toda la red mesh.
     */
    fun emitirSalidaMiembro(communityIdHex: String, authorIkHex: String) {
        val remitenteId = miUsuarioIdProveedor() ?: return
        scope.launch {
            runCatching {
                val paquete = PaqueteMesh(
                    id = UUID.randomUUID().toString(),
                    chatId = "$CHAT_PREFIX$communityIdHex",
                    remitenteId = remitenteId,
                    contenido = "$PREFIX_MEMBER_LEAVE$communityIdHex|$authorIkHex"
                )
                enviarComunidad(paquete)
            }
        }
    }

    /**
     * Emite la lista completa de miembros activos de una comunidad a los pares cercanos.
     */
    fun emitirTodosLosMiembros(communityIdHex: String, destinatarioId: String? = null) {
        val remitenteId = miUsuarioIdProveedor() ?: return
        scope.launch {
            runCatching {
                val miembros = withContext(ioDispatcher) {
                    database.communityDao().getActiveMembers(communityIdHex)
                }
                if (miembros.isNotEmpty()) {
                    val data = miembros.joinToString(";") { "${it.authorIkHex},${it.role},${it.status}" }
                    val paquete = PaqueteMesh(
                        id = UUID.randomUUID().toString(),
                        chatId = "$CHAT_PREFIX$communityIdHex",
                        remitenteId = remitenteId,
                        destinatarioId = destinatarioId,
                        contenido = "$PREFIX_MEMBERS_SYNC$communityIdHex|$data"
                    )
                    enviarComunidad(paquete)
                }
            }
        }
    }

    /**
     * Prepara una publicación para su transmisión por la malla, convirtiendo
     * rutas de archivo locales a data URLs Base64 para que los datos viajen
     * al dispositivo receptor.
     */
    private fun miniaturaParaEnvio(ruta: String?): String? {
        if (ruta == null) return null
        val bytes = AlmacenMediaPerfil.leerImagenLocal(ruta, maxBytes = 4 * 1024 * 1024)
            ?: return null
        val imagen = AlmacenMediaPerfil.generarMiniaturaBytes(bytes, maxAncho = 160, maxAlto = 160, calidad = 60)
        return imagen.takeIf { it.size in 1..6_000 }
            ?.let { "data:image/jpeg;base64," + Base64.encodeToString(it, Base64.NO_WRAP) }
    }

    internal fun firmarPublicacionAbierta(comunidadId: String, publicacion: PublicacionMuro): PublicacionMuro =
        firmasMuro?.firmar(comunidadId, publicacion, miniaturaParaEnvio(publicacion.imagenUri)) ?: publicacion

    private fun prepararPublicacionParaEnvio(pub: PublicacionMuro): PublicacionMuro {
        val miniaturaLegada = if (pub.firmaAutor == null) miniaturaParaEnvio(pub.imagenUri) else null
        return pub.copy(imagenUri = miniaturaLegada, likes = 0, likedPorMi = false, comentarios = 0, pendiente = false)
    }

    /**
     * Procesa una publicación recibida de la malla: si incluye una data URL Base64
     * en imagenUri, la guarda en el almacenamiento local permanente de este dispositivo.
     */
    private fun procesarPublicacionRecibida(pub: PublicacionMuro): PublicacionMuro {
        val uri = (if (pub.firmaAutor == null) pub.imagenUri else pub.miniaturaFirmada)
            ?: return pub.copy(imagenUri = null)
        val imagen = runCatching {
            if (!uri.startsWith("data:image/jpeg;base64,") || uri.length > 8_023) return@runCatching null
            val bytes = Base64.decode(uri.substringAfter(','), Base64.NO_WRAP)
            if (bytes.size !in 1..6_000 || !AlmacenMediaPerfil.esImagenValida(bytes)) return@runCatching null
            AlmacenMediaPerfil.guardarImagen(bytes, esAvatar = false).rutaArchivo
        }.getOrNull()
        return pub.copy(imagenUri = imagen)
    }

    private suspend fun guardarPublicacionRecibida(comunidad: CommunityEntity, pub: PublicacionMuro, remitente: String): Boolean {
        val id = comunidad.communityIdHex
        if (!ID_SAFE_REGEX.matches(pub.id) || comunidad.isDissolved) return false
        if (pub.firmaAutor != null) {
            if (!esPublica(comunidad) || firmasMuro?.verificar(id, pub) != true ||
                !esMiembroAutorizado(id, pub.autorId, comunidad, soloAdmin = false)
            ) return false
        } else {
            if (pub.miniaturaFirmada != null || !esMiembroAutorizado(id, remitente, comunidad, soloAdmin = false) ||
                (pub.autorId != remitente && resolverIdentidad?.mismoUsuario(pub.autorId, remitente) != true)
            ) return false
        }
        val anterior = GestorMuroComunidades.obtenerPublicaciones(id).firstOrNull { it.id == pub.id }
        if (anterior?.firmaAutor != null && (anterior.imagenUri != null || pub.miniaturaFirmada == null)) return false
        val segura = procesarPublicacionRecibida(pub.copy(likes = 0, likedPorMi = false, comentarios = 0, pendiente = false))
        return GestorMuroComunidades.guardarPublicacion(id, segura)
    }

    /**
     * Emite una nueva publicación del muro/gaceta a todos los pares de la comunidad.
     */
    fun emitirPublicacion(communityIdHex: String, publicacion: PublicacionMuro) {
        val remitenteId = miUsuarioIdProveedor() ?: return
        scope.launch {
            runCatching {
                val pubParaEnviar = prepararPublicacionParaEnvio(publicacion)
                val jsonPub = json.encodeToString(PublicacionMuro.serializer(), pubParaEnviar)
                val paquete = PaqueteMesh(
                    id = UUID.randomUUID().toString(),
                    chatId = "$CHAT_PREFIX$communityIdHex",
                    remitenteId = remitenteId,
                    contenido = "$PREFIX_POST_NEW$communityIdHex|$jsonPub"
                )
                enviarComunidad(paquete)
            }
        }
    }

    /**
     * Emite todas las publicaciones del muro/gaceta guardadas localmente para sincronización.
     */
    fun emitirTodasLasPublicaciones(communityIdHex: String, destinatarioId: String? = null) {
        val remitenteId = miUsuarioIdProveedor() ?: return
        scope.launch {
            runCatching {
                for (pub in GestorMuroComunidades.obtenerPublicaciones(communityIdHex)) {
                    if (pub.firmaAutor == null && pub.autorId != remitenteId &&
                        resolverIdentidad?.mismoUsuario(pub.autorId, remitenteId) != true
                    ) continue
                    val pubsParaEnviar = listOf(prepararPublicacionParaEnvio(pub))
                    val jsonPubs = json.encodeToString(ListSerializer(PublicacionMuro.serializer()), pubsParaEnviar)
                    val paquete = PaqueteMesh(
                        id = UUID.randomUUID().toString(),
                        chatId = "$CHAT_PREFIX$communityIdHex",
                        remitenteId = remitenteId,
                        destinatarioId = destinatarioId,
                        contenido = "$PREFIX_POSTS_SYNC$communityIdHex|$jsonPubs"
                    )
                    enviarComunidad(paquete)
                    delay(60.milliseconds)
                }
            }
        }
    }

    /**
     * Emite un like/reacción sobre una publicación del muro/gaceta.
     */
    fun emitirLikePublicacion(communityIdHex: String, publicacionId: String, usuarioId: String) {
        val remitenteId = miUsuarioIdProveedor() ?: return
        scope.launch {
            runCatching {
                val paquete = PaqueteMesh(
                    id = UUID.randomUUID().toString(),
                    chatId = "$CHAT_PREFIX$communityIdHex",
                    remitenteId = remitenteId,
                    contenido = "$PREFIX_POST_LIKE$communityIdHex|$publicacionId|$usuarioId"
                )
                enviarComunidad(paquete)
            }
        }
    }

    /**
     * Solicita a los pares mesh cercanos que anuncien sus comunidades locales.
     */
    fun solicitarDescubrimientoComunidades() {
        val remitenteId = miUsuarioIdProveedor() ?: return
        scope.launch {
            runCatching {
                val paquete = PaqueteMesh(
                    id = UUID.randomUUID().toString(),
                    chatId = CHAT_DISCOVER,
                    remitenteId = remitenteId,
                    contenido = PREFIX_DISCOVER
                )
                enviarComunidad(paquete)
            }
        }
    }

    /**
     * Inicia la sincronización de una comunidad enviando un resumen de inventario por broadcast mesh.
     */
    fun emitirResumenInventario(communityId: ByteArray) {
        val communityIdHex = communityId.joinToString("") { "%02x".format(it) }
        val remitenteId = miUsuarioIdProveedor() ?: return

        scope.launch {
            runCatching {
                val headOp = withContext(ioDispatcher) {
                    database.ledgerDao().getOwnerHead(communityIdHex)
                }

                val summary = CommunitySyncProtocol.InventorySummary(
                    communityIdHex = communityIdHex,
                    ownerHeadSeq = headOp?.ownerHeadSeq ?: 0L,
                    ownerHeadHashHex = headOp?.ownerHeadHashHex ?: "00".repeat(32)
                )

                val summaryBytes = CommunitySyncProtocol.serializeSummary(summary)
                val base64 = Base64.encodeToString(summaryBytes, Base64.NO_WRAP)

                val paquete = PaqueteMesh(
                    id = UUID.randomUUID().toString(),
                    chatId = "$CHAT_PREFIX$communityIdHex",
                    remitenteId = remitenteId,
                    contenido = "$PREFIX_SUMMARY$base64"
                )

                enviarComunidad(paquete)
                _eventosSincronizacion.emit(SyncEvent.ResumenEnviado(communityIdHex, summary.ownerHeadSeq))
            }.onFailure { e ->
                _eventosSincronizacion.emit(SyncEvent.ErrorSincronizacion(communityIdHex, e.message ?: "Error emitiendo resumen"))
            }
        }
    }

    /**
     * Procesa un paquete mesh recibido. Si corresponde al canal de sincronización de comunidad,
     * ejecuta la conciliación del protocolo de inventario.
     */
    suspend fun procesarPaqueteMesh(original: PaqueteMesh): Boolean {
        val idCanal = original.chatId.removePrefix(CHAT_PREFIX)
        val paquete = if (clavesEpoca != null && original.chatId.startsWith(CHAT_PREFIX) && original.chatId != CHAT_DISCOVER) {
            val comunidad = database.communityDao().getCommunity(idCanal)
            if (original.contenido.startsWith(PREFIX_CIFRADO)) {
                val destino = original.destinatarioId ?: return false
                if (comunidad == null || !esMiembroAutorizado(idCanal, original.remitenteId, comunidad, soloAdmin = false) ||
                    !esMiembroAutorizado(idCanal, destino, comunidad, soloAdmin = false)
                ) return false
                communityRepositoryLocal?.getLedger(idCanal)
                val datos = runCatching {
                    Base64.decode(original.contenido.removePrefix(PREFIX_CIFRADO), Base64.NO_WRAP)
                }.getOrNull() ?: return false
                val abierto = BuzonCiegoCripto.desenvolverSobreV2(
                    datos, contexto(original), emptyList(), listOf(idCanal), epochKeyManager = clavesEpoca
                ) as? BuzonCiegoCripto.ResultadoDesenvolverSobre.Ok ?: return false
                original.copy(contenido = abierto.payloadBytes.toString(Charsets.UTF_8))
            } else {
                if (comunidad != null && !esPublica(comunidad)) return false
                original
            }
        } else original
        if (!paquete.chatId.startsWith(CHAT_PREFIX)) return false
        val remitenteId = miUsuarioIdProveedor() ?: return false
        if (paquete.remitenteId == remitenteId) return false // Ignorar paquetes propios

        if (paquete.chatId == CHAT_DISCOVER || paquete.contenido.startsWith(PREFIX_DISCOVER)) {
            anunciarTodasLasComunidades()
            return true
        }

        val communityIdHex = paquete.chatId.removePrefix(CHAT_PREFIX)

        return withContext(ioDispatcher) {
            runCatching {
                when {
                    paquete.contenido.startsWith(PREFIX_SUMMARY) -> {
                        val base64 = paquete.contenido.removePrefix(PREFIX_SUMMARY)
                        val summaryBytes = Base64.decode(base64, Base64.NO_WRAP)
                        val remoteSummary = CommunitySyncProtocol.deserializeSummary(summaryBytes)

                        val localHead = database.ledgerDao().getOwnerHead(communityIdHex)
                        val existeLocalmente = localHead != null
                        val localSeq = localHead?.ownerHeadSeq ?: -1L

                        if (!existeLocalmente || remoteSummary.ownerHeadSeq > localSeq) {
                            // El par remoto tiene operaciones más nuevas o una comunidad que no tenemos: solicitarlas
                            val fromSeq = if (!existeLocalmente) 0L else (localSeq + 1)
                            val req = CommunitySyncProtocol.InventoryRequest(
                                communityIdHex = communityIdHex,
                                fromOwnerSeq = fromSeq,
                                toOwnerSeq = remoteSummary.ownerHeadSeq
                            )
                            val reqBytes = CommunitySyncProtocol.serializeRequest(req)
                            val reqBase64 = Base64.encodeToString(reqBytes, Base64.NO_WRAP)

                            val reqPaquete = PaqueteMesh(
                                id = UUID.randomUUID().toString(),
                                chatId = paquete.chatId,
                                remitenteId = remitenteId,
                                destinatarioId = paquete.remitenteId,
                                contenido = "$PREFIX_REQ$reqBase64"
                            )
                            if (existeLocalmente) enviarComunidad(reqPaquete)
                            else if (!messageRouter.enviarADestino(paquete.remitenteId, reqPaquete)) messageRouter.reenviar(reqPaquete)
                        } else if (localSeq > remoteSummary.ownerHeadSeq) {
                            // Tenemos operaciones que el par no tiene: enviarlas completas
                            val opsLocales = database.ledgerDao().getOperationsInRange(
                                communityIdHex = communityIdHex,
                                fromSeq = remoteSummary.ownerHeadSeq + 1,
                                toSeq = localSeq
                            )
                            if (opsLocales.isNotEmpty()) {
                                enviarOperacionesEnChunks(
                                    communityIdHex = communityIdHex,
                                    chatId = paquete.chatId,
                                    remitenteId = remitenteId,
                                    destinatarioId = paquete.remitenteId,
                                    operaciones = opsLocales
                                )
                            }
                        }
                        true
                    }

                    paquete.contenido.startsWith(PREFIX_REQ) -> {
                        val base64 = paquete.contenido.removePrefix(PREFIX_REQ)
                        val reqBytes = Base64.decode(base64, Base64.NO_WRAP)
                        val req = CommunitySyncProtocol.deserializeRequest(reqBytes)

                        val from = req.fromOwnerSeq ?: 0L
                        val to = req.toOwnerSeq ?: Long.MAX_VALUE
                        val opsLocales = database.ledgerDao().getOperationsInRange(
                            communityIdHex = communityIdHex,
                            fromSeq = from,
                            toSeq = to
                        )

                        if (opsLocales.isNotEmpty()) {
                            enviarOperacionesEnChunks(
                                communityIdHex = communityIdHex,
                                chatId = paquete.chatId,
                                remitenteId = remitenteId,
                                destinatarioId = paquete.remitenteId,
                                operaciones = opsLocales
                            )
                        }
                        true
                    }

                    paquete.contenido.startsWith(PREFIX_RESP) -> {
                        val base64 = paquete.contenido.removePrefix(PREFIX_RESP)
                        val respBytes = Base64.decode(base64, Base64.NO_WRAP)
                        val resp = CommunitySyncProtocol.deserializeResponse(respBytes)

                        var opsInsertadas = 0
                        for (opHex in resp.operationsHex) {
                            val insertada = procesarOperacionEntrante(communityIdHex, opHex)
                            if (insertada) opsInsertadas++
                        }

                        _eventosSincronizacion.emit(
                            SyncEvent.OperacionesRecibidas(communityIdHex, opsInsertadas)
                        )
                        val comunidad = database.communityDao().getCommunity(communityIdHex)
                        if (opsInsertadas > 0 && comunidad != null && esPublica(comunidad) && !comunidad.isDissolved) {
                            enviarPorMalla(PaqueteMesh(
                                id = UUID.randomUUID().toString(), chatId = paquete.chatId,
                                remitenteId = remitenteId, destinatarioId = paquete.remitenteId,
                                contenido = PREFIX_POSTS_REQ
                            ))
                        }
                        true
                    }

                    paquete.contenido.startsWith(PREFIX_MEMBER_JOIN) -> {
                        val payload = paquete.contenido.removePrefix(PREFIX_MEMBER_JOIN)
                        val parts = payload.split("|")
                        if (parts.size >= 4) {
                            val cIdHex = parts[0].trim()
                            val memberIk = parts[1].trim()
                            val proposedRole = parts[2].trim().uppercase()
                            val status = parts[3].trim().uppercase()
                            val rawNombre = parts.getOrNull(4)?.takeIf { it.isNotBlank() }?.trim()

                            // Validación de formato estricta para evitar inyección y datos corruptos
                            if (cIdHex == communityIdHex && ID_SAFE_REGEX.matches(memberIk)) {
                                val comunidad = database.communityDao().getCommunity(cIdHex)
                                if (comunidad != null) {
                                    val esAutoAnuncio = paquete.remitenteId.equals(memberIk, ignoreCase = true) ||
                                        resolverIdentidad?.mismoUsuario(paquete.remitenteId, memberIk) == true
                                    val esAdminRemitente = esMiembroAutorizado(cIdHex, paquete.remitenteId, comunidad, soloAdmin = true)
                                    if (!esAutoAnuncio && !esAdminRemitente) {
                                        SyncLogger.w(TAG, "Rechazado MEMBER_JOIN para $memberIk: remitente ${paquete.remitenteId} no autorizado")
                                        return@withContext true
                                    }

                                    val miembroActual = database.communityDao().getMember(cIdHex, memberIk)
                                    // Nunca degradar ni sobrescribir a un usuario BANNED ni elevar rol sin ledger firmado
                                    if (!esAdminRemitente && miembroActual?.status == "BANNED") {
                                        SyncLogger.w(TAG, "Rechazado MEMBER_JOIN para $memberIk: usuario bloqueado (BANNED)")
                                        return@withContext true
                                    }
                                    val safeRole = if (comunidad.ownerIkHex.equals(memberIk, ignoreCase = true)) {
                                        "OWNER"
                                    } else if (miembroActual != null && miembroActual.role in listOf("OWNER", "ADMIN")) {
                                        miembroActual.role
                                    } else {
                                        if (esAdminRemitente && proposedRole in setOf("MODERATOR", "MEMBER")) proposedRole else "MEMBER"
                                    }

                                    val safeStatus = if (esAdminRemitente) {
                                        if (status in listOf("ACTIVE", "INACTIVE", "REQUESTED", "BANNED")) status else "ACTIVE"
                                    } else if (comunidad.tipo.equals("PRIVADA", ignoreCase = true) || comunidad.tipo.equals("CERRADA", ignoreCase = true)) {
                                        miembroActual?.status ?: "REQUESTED"
                                    } else {
                                        "ACTIVE"
                                    }

                                    database.communityDao().upsertMember(
                                        CommunityMemberEntity(
                                            communityIdHex = cIdHex,
                                            authorIkHex = memberIk,
                                            role = safeRole,
                                            status = safeStatus,
                                            joinedAtOwnerSeq = miembroActual?.joinedAtOwnerSeq ?: 0L
                                        )
                                    )
                                    if (rawNombre != null) {
                                        val cleanNombre = rawNombre.take(64)
                                        runCatching {
                                            val peerExistente = database.peerProfileDao().getPeer(memberIk)
                                            database.peerProfileDao().insertOrUpdate(
                                                (peerExistente ?: PeerProfileEntity(
                                                    usuarioId = memberIk,
                                                    nombre = cleanNombre
                                                )).copy(
                                                    nombre = cleanNombre,
                                                    ultimaVezVisto = System.currentTimeMillis()
                                                )
                                            )
                                        }
                                    }
                                    _eventosSincronizacion.emit(SyncEvent.MiembrosActualizados(cIdHex))

                                    // Responder con la lista completa de miembros conocidos para sincronizar bidireccionalmente
                                    emitirTodosLosMiembros(cIdHex, destinatarioId = paquete.remitenteId)
                                }
                            }
                        }
                        true
                    }

                    paquete.contenido.startsWith(PREFIX_MEMBER_LEAVE) -> {
                        val payload = paquete.contenido.removePrefix(PREFIX_MEMBER_LEAVE)
                        val parts = payload.split("|")
                        if (parts.size >= 2) {
                            val cIdHex = parts[0].trim()
                            val memberIk = parts[1].trim()
                            if (cIdHex == communityIdHex && ID_SAFE_REGEX.matches(memberIk)) {
                                val comunidad = database.communityDao().getCommunity(cIdHex)
                                val remitente = paquete.remitenteId
                                val esAutoBaja = remitente.equals(memberIk, ignoreCase = true) ||
                                    resolverIdentidad?.mismoUsuario(remitente, memberIk) == true
                                val esAdmin = comunidad != null && esMiembroAutorizado(cIdHex, remitente, comunidad, soloAdmin = true)
                                if (esAutoBaja || esAdmin) {
                                    database.communityDao().updateMemberStatus(cIdHex, memberIk, "INACTIVE")
                                    _eventosSincronizacion.emit(SyncEvent.MiembrosActualizados(cIdHex))
                                } else {
                                    SyncLogger.w(TAG, "Rechazado MEMBER_LEAVE para $memberIk: remitente $remitente no autorizado")
                                }
                            }
                        }
                        true
                    }

                    paquete.contenido.startsWith(PREFIX_MEMBERS_SYNC) -> {
                        val payload = paquete.contenido.removePrefix(PREFIX_MEMBERS_SYNC)
                        val parts = payload.split("|")
                        if (parts.size >= 2) {
                            val cIdHex = parts[0].trim()
                            if (cIdHex == communityIdHex) {
                                val comunidad = database.communityDao().getCommunity(cIdHex)
                                if (comunidad != null && esMiembroAutorizado(cIdHex, paquete.remitenteId, comunidad, soloAdmin = false)) {
                                    val esAdminRemitente = esMiembroAutorizado(cIdHex, paquete.remitenteId, comunidad, soloAdmin = true)
                                    val miembrosList = parts[1].split(";")
                                    for (m in miembrosList) {
                                        val fields = m.split(",")
                                        if (fields.size >= 3) {
                                            val mIk = fields[0].trim()
                                            val proposedRole = fields[1].trim().uppercase()
                                            val status = fields[2].trim().uppercase()
                                            if (ID_SAFE_REGEX.matches(mIk)) {
                                                val miembroActual = database.communityDao().getMember(cIdHex, mIk)
                                                val safeRole = when {
                                                    comunidad.ownerIkHex.equals(mIk, ignoreCase = true) -> "OWNER"
                                                    comunidad.leaderIkHex?.equals(mIk, ignoreCase = true) == true -> "LEADER"
                                                    esAdminRemitente && proposedRole in listOf("LEADER", "ADMIN", "MODERATOR", "MEMBER") -> proposedRole
                                                    miembroActual != null && miembroActual.role in listOf("OWNER", "LEADER", "ADMIN") -> miembroActual.role
                                                    proposedRole in listOf("OWNER", "LEADER", "ADMIN") -> "MEMBER"
                                                     miembroActual != null -> miembroActual.role
                                                    else -> "MEMBER"
                                                }
                                                val safeStatus = if (esAdminRemitente) {
                                                    if (status in listOf("ACTIVE", "INACTIVE", "REQUESTED", "BANNED")) status else "ACTIVE"
                                                } else {
                                                    miembroActual?.status ?: "REQUESTED"
                                                }

                                                database.communityDao().upsertMember(
                                                    CommunityMemberEntity(
                                                        communityIdHex = cIdHex,
                                                        authorIkHex = mIk,
                                                        role = safeRole,
                                                        status = safeStatus,
                                                        joinedAtOwnerSeq = miembroActual?.joinedAtOwnerSeq ?: 0L
                                                    )
                                                )
                                            }
                                        }
                                    }
                                    _eventosSincronizacion.emit(SyncEvent.MiembrosActualizados(cIdHex))
                                } else {
                                    SyncLogger.w(TAG, "Rechazado MEMBERS_SYNC en $cIdHex: remitente ${paquete.remitenteId} no es miembro activo")
                                }
                            }
                        }
                        true
                    }

                    paquete.contenido == PREFIX_POSTS_REQ -> {
                        val comunidad = database.communityDao().getCommunity(communityIdHex)
                        if (paquete.destinatarioId != null && comunidad != null && esPublica(comunidad) && !comunidad.isDissolved) {
                            emitirTodasLasPublicaciones(communityIdHex, destinatarioId = paquete.remitenteId)
                        }
                        true
                    }

                    paquete.contenido.startsWith(PREFIX_POST_NEW) || paquete.contenido.startsWith(PREFIX_POSTS_SYNC) -> {
                        val nueva = paquete.contenido.startsWith(PREFIX_POST_NEW)
                        val cuerpo = paquete.contenido.removePrefix(if (nueva) PREFIX_POST_NEW else PREFIX_POSTS_SYNC)
                        val partes = cuerpo.split('|', limit = 2)
                        if (partes.size != 2 || partes[0] != communityIdHex) return@withContext false
                        val comunidad = database.communityDao().getCommunity(communityIdHex) ?: return@withContext false
                        val publicaciones = if (nueva) {
                            listOf(json.decodeFromString(PublicacionMuro.serializer(), partes[1]))
                        } else {
                            json.decodeFromString(ListSerializer(PublicacionMuro.serializer()), partes[1])
                        }
                        var guardada = false
                        for (pub in publicaciones) {
                            if (guardarPublicacionRecibida(comunidad, pub, paquete.remitenteId)) guardada = true
                        }
                        if (guardada) _eventosSincronizacion.emit(SyncEvent.PublicacionesActualizadas(communityIdHex))
                        true
                    }

                    paquete.contenido.startsWith(PREFIX_POST_LIKE) -> {
                        val payload = paquete.contenido.removePrefix(PREFIX_POST_LIKE)
                        val parts = payload.split("|")
                        if (parts.size >= 3) {
                            val cIdHex = parts[0]
                            val pubId = parts[1]
                            val uId = parts[2]
                            val comunidad = if (cIdHex == communityIdHex) database.communityDao().getCommunity(cIdHex) else null
                            val esMiembro = comunidad != null && esMiembroAutorizado(cIdHex, paquete.remitenteId, comunidad, soloAdmin = false)
                            val autorValido = uId == paquete.remitenteId ||
                                resolverIdentidad?.mismoUsuario(uId, paquete.remitenteId) == true
                            if (esMiembro && autorValido) {
                                GestorMuroComunidades.registrarLikeRemoto(cIdHex, pubId, uId)
                                _eventosSincronizacion.emit(SyncEvent.PublicacionesActualizadas(cIdHex))
                            }
                        }
                        true
                    }

                    else -> false
                }
            }.getOrElse { e ->
                _eventosSincronizacion.emit(
                    SyncEvent.ErrorSincronizacion(communityIdHex, e.message ?: "Error procesando paquete")
                )
                false
            }
        }
    }

    private suspend fun enviarOperacionesEnChunks(
        communityIdHex: String,
        chatId: String,
        remitenteId: String,
        destinatarioId: String?,
        operaciones: List<LedgerOperationEntity>
    ) {
        operaciones.chunked(CHUNK_SIZE_OPERACIONES).forEach { chunk ->
            val serializedHexList = chunk.map { entity ->
                val envelope = entityToEnvelope(entity)
                bytesToHex(envelope.encodeFullOperation())
            }

            val resp = CommunitySyncProtocol.InventoryResponse(
                communityIdHex = communityIdHex,
                operationsHex = serializedHexList
            )
            val respBytes = CommunitySyncProtocol.serializeResponse(resp)
            val respBase64 = Base64.encodeToString(respBytes, Base64.NO_WRAP)

            val respPaquete = PaqueteMesh(
                id = UUID.randomUUID().toString(),
                chatId = chatId,
                remitenteId = remitenteId,
                destinatarioId = destinatarioId,
                contenido = "$PREFIX_RESP$respBase64"
            )
            enviarComunidad(respPaquete)
        }
    }

    private suspend fun procesarOperacionEntrante(
        channelCommunityIdHex: String,
        opHex: String,
        drenarPendientes: Boolean = true
    ): Boolean {
        return runCatching {
            val opBytes = hexToBytes(opHex)
            val valResult = OperationValidator.validateBasicEnvelope(opBytes)
            if (!valResult.isValid) return false

            val envelope = OperationEnvelope.decode(opBytes)
            val opIdHex = envelope.calculateOpIdHex()

            // Si ya existe la operación, no duplicarla
            if (database.ledgerDao().getOperation(opIdHex) != null) return false

            // Validación estricta de firma criptográfica para TODAS las operaciones (incluido TYPE_GENESIS)
            if (envelope.signatureBytes.isEmpty()) {
                SyncLogger.w(TAG, "Operación mesh rechazada: firma ausente (tipo=${envelope.operationType})")
                return false
            }
            val authorKey = OperationValidator.reconstructPublicKey(envelope.authorIk)
            val signatureValid = if (authorKey != null && OperationValidator.verifySignature(envelope, authorKey)) {
                true
            } else {
                val dksKey = OperationValidator.decodePublicKeyX509(envelope.authorIk)
                (dksKey != null && OperationValidator.verifySignature(envelope, dksKey)) ||
                    (signatureManager?.verifyOperation(envelope) == true)
            }
            if (!signatureValid) {
                SyncLogger.w(TAG, "Operación mesh rechazada: firma criptográfica inválida (tipo=${envelope.operationType})")
                return false
            }

            val opCommunityIdHex = bytesToHex(envelope.communityId)

            if (envelope.operationType == OperationEnvelope.TYPE_GENESIS) {
                if (opIdHex != channelCommunityIdHex) return false
                database.withTransaction {
                    val existente = database.communityDao().getCommunity(opIdHex)
                    if (existente == null) {
                        val bodyString = String(envelope.bodyBytes, Charsets.UTF_8)
                        val genesisBody = runCatching {
                            json.decodeFromString<CommunityLedger.GenesisBody>(bodyString)
                        }.getOrNull()
                        if (clavesEpoca != null && genesisBody?.tipo?.esTipoComunidadAbierta() != true) {
                            return@withTransaction false
                        }

                        database.communityDao().insertCommunity(
                            CommunityEntity(
                                communityIdHex = opIdHex,
                                name = genesisBody?.name ?: "Comunidad P2P",
                                description = genesisBody?.description.orEmpty(),
                                ownerIkHex = bytesToHex(envelope.authorIk),
                                currentHeadSeq = envelope.deviceSeq,
                                currentHeadHashHex = opIdHex,
                                currentEpochIdHex = bytesToHex(envelope.epochId),
                                tipo = genesisBody?.tipo ?: "PRIVADA",
                                categoria = genesisBody?.categoria?.trim()?.take(64)
                            )
                        )

                        database.communityDao().upsertMember(
                            CommunityMemberEntity(
                                communityIdHex = opIdHex,
                                authorIkHex = bytesToHex(envelope.authorIk),
                                role = CommunityAuthority.Role.OWNER.name,
                                status = "ACTIVE",
                                joinedAtOwnerSeq = envelope.deviceSeq
                            )
                        )
                    }

                    database.ledgerDao().insertOperation(envelopeToEntity(opIdHex, envelope))
                    true
                }.also { guardada -> if (guardada && drenarPendientes) drenarColaPendiente(opIdHex) }
            } else {
                if (channelCommunityIdHex != opCommunityIdHex) return false
                val targetCommunityIdHex = channelCommunityIdHex
                val repoLocal = communityRepositoryLocal
                if (repoLocal != null) {
                    val aplicado = runCatching {
                        repoLocal.applyOperation(targetCommunityIdHex, envelope)
                    }.getOrNull()
                    if (aplicado == OwnerSpine.EvaluationStatus.PROVISIONAL) {
                        if (drenarPendientes && (colaPendientePorComunidad.containsKey(targetCommunityIdHex) ||
                                colaPendientePorComunidad.size < 32)
                        ) {
                            val pendientes = colaPendientePorComunidad.computeIfAbsent(targetCommunityIdHex) { mutableListOf() }
                            synchronized(pendientes) { if (pendientes.size < 32 && opHex !in pendientes) pendientes.add(opHex) }
                        }
                        return false
                    }
                    if (aplicado != OwnerSpine.EvaluationStatus.CONFIRMED) {
                        SyncLogger.w(TAG, "Operación rechazada por CommunityRepositoryLocal (status=$aplicado, tipo=${envelope.operationType})")
                        return false
                    }
                } else {
                    val entity = envelopeToEntity(targetCommunityIdHex, envelope)
                    database.ledgerDao().insertOperation(entity)

                    val comm = database.communityDao().getCommunity(targetCommunityIdHex)
                    if (comm != null && envelope.ownerHeadSeq > comm.currentHeadSeq) {
                        database.communityDao().updateHead(
                            communityIdHex = targetCommunityIdHex,
                            headSeq = envelope.ownerHeadSeq,
                            headHashHex = bytesToHex(envelope.ownerHeadHash)
                        )
                    }
                }
                if (drenarPendientes) {
                    drenarColaPendiente(targetCommunityIdHex)
                }
                true
            }
        }.getOrDefault(false)
    }

    private suspend fun esMiembroAutorizado(
        cIdHex: String,
        remitenteId: String,
        comunidad: CommunityEntity,
        soloAdmin: Boolean
    ): Boolean {
        if (comunidad.isDissolved) return false
        val ikRemitente = resolverIdentidad?.ikDe(remitenteId)
        if (clavesEpoca != null && !esPublica(comunidad)) {
            val estado = communityRepositoryLocal?.getLedger(cIdHex)?.getState() ?: return false
            if (estado.isDissolved) return false
            val ik = if (resolverIdentidad?.esMio(remitenteId) == true) resolverIdentidad.miIkHex() else ikRemitente
            val idMiembro = (ik ?: remitenteId).lowercase()
            val miembro = estado.members[idMiembro] ?: return false
            if (miembro.status != CommunityMemberState.MemberStatus.ACTIVE) return false
            if (database.communityDao().getMember(cIdHex, idMiembro)?.status != "ACTIVE") return false
            return !soloAdmin || miembro.role in setOf(
                CommunityAuthority.Role.OWNER, CommunityAuthority.Role.LEADER, CommunityAuthority.Role.ADMIN
            )
        }
        val esOwner = comunidad.ownerIkHex.equals(remitenteId, ignoreCase = true) ||
            (ikRemitente != null && comunidad.ownerIkHex.equals(ikRemitente, ignoreCase = true)) ||
            resolverIdentidad?.mismoUsuario(comunidad.ownerIkHex, remitenteId) == true
        if (esOwner) return true

        val candidatos = listOfNotNull(remitenteId, ikRemitente).distinct()
        var miembro = candidatos.firstNotNullOfOrNull { database.communityDao().getMember(cIdHex, it) }
        if (miembro == null && resolverIdentidad != null) {
            miembro = database.communityDao().getActiveMembers(cIdHex)
                .firstOrNull { resolverIdentidad.mismoUsuario(it.authorIkHex, remitenteId) }
        }
        if (miembro == null || miembro.status != "ACTIVE") return false
        return if (soloAdmin) miembro.role in listOf("OWNER", "ADMIN") else true
    }

    private suspend fun drenarColaPendiente(communityIdHex: String) {
        val pendientes = colaPendientePorComunidad[communityIdHex] ?: return
        if (pendientes.isEmpty()) return
        val snapshot = synchronized(pendientes) { pendientes.toList() }
        for (opHex in snapshot) {
            val procesada = procesarOperacionEntrante(communityIdHex, opHex, drenarPendientes = false)
            if (procesada) {
                synchronized(pendientes) { pendientes.remove(opHex) }
            }
        }
    }

    private fun entityToEnvelope(entity: LedgerOperationEntity): OperationEnvelope {
        return OperationEnvelope(
            version = entity.version.toShort(),
            operationType = entity.operationType.toShort(),
            communityId = if (entity.operationType.toShort() == OperationEnvelope.TYPE_GENESIS) ByteArray(32) else hexToBytes(entity.communityIdHex),
            authorIk = hexToBytes(entity.authorIkHex),
            deviceId = UUID.fromString(entity.deviceId),
            deviceEpoch = entity.deviceEpoch,
            deviceSeq = entity.deviceSeq,
            prevOpHash = hexToBytes(entity.prevOpHashHex),
            ownerHeadSeq = entity.ownerHeadSeq,
            ownerHeadHash = hexToBytes(entity.ownerHeadHashHex),
            epochId = hexToBytes(entity.epochIdHex),
            timestamp = entity.timestampMs,
            bodyBytes = hexToBytes(entity.bodyHex),
            signatureBytes = hexToBytes(entity.signatureHex)
        )
    }

    private fun envelopeToEntity(
        communityIdHex: String,
        envelope: OperationEnvelope
    ): LedgerOperationEntity {
        return LedgerOperationEntity(
            opIdHex = envelope.calculateOpIdHex(),
            communityIdHex = communityIdHex,
            version = envelope.version.toInt(),
            operationType = envelope.operationType.toInt(),
            authorIkHex = bytesToHex(envelope.authorIk),
            deviceId = envelope.deviceId.toString(),
            deviceEpoch = envelope.deviceEpoch,
            deviceSeq = envelope.deviceSeq,
            prevOpHashHex = bytesToHex(envelope.prevOpHash),
            ownerHeadSeq = envelope.ownerHeadSeq,
            ownerHeadHashHex = bytesToHex(envelope.ownerHeadHash),
            epochIdHex = bytesToHex(envelope.epochId),
            timestampMs = envelope.timestamp,
            bodyHex = bytesToHex(envelope.bodyBytes),
            signatureHex = bytesToHex(envelope.signatureBytes),
            validationStatus = "CONFIRMED"
        )
    }

    private fun hexToBytes(hex: String): ByteArray = hex.hexToByteArray()

    private fun bytesToHex(bytes: ByteArray): String = bytes.toHex()
}
