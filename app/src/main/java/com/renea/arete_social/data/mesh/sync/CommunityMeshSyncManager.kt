package com.renea.arete_social.data.mesh.sync

import android.annotation.SuppressLint
import android.util.Base64
import android.util.Log
import androidx.room.withTransaction
import kotlin.time.Duration.Companion.milliseconds
import com.renea.arete_social.data.community.CommunityAuthority
import com.renea.arete_social.data.community.CommunityJoinRequests
import com.renea.arete_social.data.community.CommunityLedger
import com.renea.arete_social.data.community.CommunityMemberState
import com.renea.arete_social.data.community.CommunityState
import com.renea.arete_social.data.community.CommunityRepositoryLocal
import com.renea.arete_social.data.community.EpochKeyManager
import com.renea.arete_social.data.identity.DeviceKeyManager
import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.local.room.entity.CommunityEntity
import com.renea.arete_social.data.local.room.entity.CommunityDeliveryEntity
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.builtins.ListSerializer
import com.renea.arete_social.feature.comunidades.PublicacionMuro
import com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.spec.X509EncodedKeySpec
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
    private val identidadMuro: IdentityManager? = null,
    private val deviceKeyManager: DeviceKeyManager? = null,
    private val deviceIdProvider: (() -> UUID)? = null,
    private val context: android.content.Context? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val json = Json { ignoreUnknownKeys = true }
    private val firmasMuro = identidadMuro?.let(::FirmaPublicacionMuro)
    private val mutexEntregas = Mutex()

    private val _eventosSincronizacion = MutableSharedFlow<SyncEvent>(replay = 1, extraBufferCapacity = 64)
    val eventosSincronizacion: SharedFlow<SyncEvent> = _eventosSincronizacion.asSharedFlow()

    // G-01: Cola de operaciones pendientes cuando se detecta un salto de secuencia (Gap Repair)
    private val colaPendientePorComunidad = java.util.concurrent.ConcurrentHashMap<String, MutableList<String>>()
    private val adminTargetsPorComunidad = java.util.concurrent.ConcurrentHashMap<String, MutableSet<String>>()
    private val usuarioPorIk = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val dkaPorIk = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val routingPrefs by lazy {
        context?.applicationContext?.getSharedPreferences("arete_comm_private_routing", android.content.Context.MODE_PRIVATE)
    }

    @Serializable
    internal data class PrivateInvitePayload(
        val communityIdHex: String,
        val genesisOpHex: String,
        val opsHex: List<String> = emptyList(),
        val ownerUsuarioId: String = "",
        val adminUsuarioIds: List<String> = emptyList(),
        val inviterIkHex: String = "",
        val inviterDkaPublicKeyDerHex: String = "",
        val firmaIkHex: String = ""
    )

    @Serializable
    internal data class EpochKeySharePayload(
        val communityIdHex: String,
        val epochIdHex: String,
        val recipientIkHex: String,
        val ephemeralPublicKeyBase64: String = "",
        val ivBase64: String = "",
        val encryptedKeBase64: String = "",
        val directKeBase64: String? = null,
        val opsHex: List<String> = emptyList(),
        val senderIkHex: String = "",
        val senderUsuarioId: String = "",
        val senderDkaPublicKeyDerHex: String = ""
    )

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
        const val PREFIX_PRIVATE_INVITE = "COMM_SYNC_INVITE:"
        const val PREFIX_PRIVATE_JOIN_REQ = "COMM_SYNC_JOIN_REQ:"
        const val PREFIX_EPOCH_KEY_SHARE = "COMM_SYNC_KEY_SHARE:"
        const val PREFIX_PRIVATE_REVOCATION = "COMM_SYNC_REVOKE:"
        const val PREFIX_DELIVERY_RECEIPT = "COMM_SYNC_RECEIPT:"
        const val PREFIX_PRIVATE_MEMBER_OP = "COMM_SYNC_MEMBER_OP:"
        const val PREFIX_PRIVATE_LEAVE = "COMM_SYNC_LEAVE_OP:"
        private const val RECIPIENT_USER = "user:"
        private const val CHUNK_SIZE_OPERACIONES = 5
        private val ID_SAFE_REGEX = Regex("^[a-zA-Z0-9_\\-]{2,130}$")
    }

    private fun esPublica(comunidad: CommunityEntity): Boolean =
        comunidad.tipo.esTipoComunidadAbierta()

    private fun esOnboardingPrivadoDirigido(paquete: PaqueteMesh): Boolean {
        if (paquete.destinatarioId == null) return false
        return paquete.contenido.startsWith(PREFIX_PRIVATE_INVITE) ||
            paquete.contenido.startsWith(PREFIX_PRIVATE_JOIN_REQ) ||
            paquete.contenido.startsWith(PREFIX_EPOCH_KEY_SHARE) ||
            paquete.contenido.startsWith(PREFIX_PRIVATE_REVOCATION) ||
            paquete.contenido.startsWith(PREFIX_DELIVERY_RECEIPT) ||
            paquete.contenido.startsWith(PREFIX_PRIVATE_MEMBER_OP) ||
            paquete.contenido.startsWith(PREFIX_PRIVATE_LEAVE)
    }

    private fun miDkaPublicaHex(): String {
        val dkm = deviceKeyManager ?: return ""
        val devId = deviceIdProvider?.invoke() ?: identidadMuro?.getOrLoadDeviceId(context) ?: return ""
        return runCatching { dkm.getOrCreateDkaKeyPair(devId.toString()).public.encoded.toHex() }.getOrDefault("")
    }

    private fun miIkHexSeguro(): String =
        runCatching {
            resolverIdentidad?.miIkHex()
                ?: identidadMuro?.takeIf { it.isLoaded }?.ikPublicBytes?.let(::bytesToHex)
                ?: ""
        }.getOrDefault("")

    private fun registrarUsuarioParaIk(ikHex: String, usuarioId: String) {
        if (ikHex.isBlank() || usuarioId.isBlank()) return
        val cleanIk = ikHex.lowercase()
        usuarioPorIk[cleanIk] = usuarioId
        resolverIdentidad?.registrarVinculo(usuarioId, cleanIk)
        routingPrefs?.edit()?.putString("ik_user_$cleanIk", usuarioId)?.apply()
    }

    private fun usuarioConocidoDeIk(ikHex: String): String? {
        val cleanIk = ikHex.lowercase()
        usuarioPorIk[cleanIk]?.let { return it }
        routingPrefs?.getString("ik_user_$cleanIk", null)?.takeIf { it.isNotBlank() }?.let {
            usuarioPorIk[cleanIk] = it
            return it
        }
        val resuelto = resolverIdentidad?.usuarioDe(cleanIk)?.takeIf { !it.equals(cleanIk, ignoreCase = true) }
        return resuelto
    }

    private fun registrarDkaParaIk(ikHex: String, dkaHex: String) {
        if (ikHex.isBlank() || dkaHex.isBlank()) return
        val cleanIk = ikHex.lowercase()
        dkaPorIk[cleanIk] = dkaHex
        routingPrefs?.edit()?.putString("ik_dka_$cleanIk", dkaHex)?.apply()
    }

    private suspend fun dkaConocidaDeIk(communityIdHex: String, ikHex: String): String? {
        val cleanIk = ikHex.lowercase()
        dkaPorIk[cleanIk]?.let { return it }
        routingPrefs?.getString("ik_dka_$cleanIk", null)?.takeIf { it.isNotBlank() }?.let {
            dkaPorIk[cleanIk] = it
            return it
        }
        return communityRepositoryLocal?.findLatestJoinRequestDkaHex(communityIdHex, cleanIk)?.also {
            registrarDkaParaIk(cleanIk, it)
        }
    }

    private fun registrarDestinosAdmin(communityIdHex: String, targets: List<String>) {
        val limpios = targets.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (limpios.isEmpty()) return
        val set = adminTargetsPorComunidad.computeIfAbsent(communityIdHex) {
            java.util.Collections.synchronizedSet(linkedSetOf())
        }
        set.addAll(limpios)
        routingPrefs?.edit()?.putStringSet("admins_$communityIdHex", set.toSet())?.apply()
    }

    private fun destinosAdminConocidos(communityIdHex: String, comunidad: CommunityEntity): List<String> {
        val set = linkedSetOf<String>()
        adminTargetsPorComunidad[communityIdHex]?.let { synchronized(it) { set.addAll(it) } }
        routingPrefs?.getStringSet("admins_$communityIdHex", null)?.let { set.addAll(it) }
        usuarioConocidoDeIk(comunidad.ownerIkHex)?.let { set.add(it) }
        comunidad.leaderIkHex?.let(::usuarioConocidoDeIk)?.let { set.add(it) }
        val miId = miUsuarioIdProveedor()
        return set.filter { it.isNotBlank() && it != miId && resolverIdentidad?.esMio(it) != true }
    }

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
        if (communityRepositoryLocal?.getCurrentEpochKeyPair(communityId) == null) return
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

    suspend fun invitarMiembroPrivado(communityIdHex: String, destinoUsuarioId: String): Boolean {
        val remitenteId = miUsuarioIdProveedor() ?: return false
        if (destinoUsuarioId.isBlank() || destinoUsuarioId == remitenteId) return false
        return withContext(ioDispatcher) {
            runCatching {
                val comunidad = database.communityDao().getCommunity(communityIdHex) ?: return@withContext false
                if (esPublica(comunidad) || comunidad.isDissolved ||
                    !esMiembroAutorizado(communityIdHex, remitenteId, comunidad, soloAdmin = true)
                ) {
                    return@withContext false
                }
                val ops = database.ledgerDao().getOperationsForCommunity(communityIdHex)
                val genesis = ops.firstOrNull { it.operationType == OperationEnvelope.TYPE_GENESIS.toInt() }
                    ?: return@withContext false
                val genesisHex = bytesToHex(entityToEnvelope(genesis).encodeFullOperation())
                val soporteOps = ops.filter {
                    it.operationType in setOf(
                        OperationEnvelope.TYPE_RULE_CHANGE.toInt(),
                        OperationEnvelope.TYPE_LEADER_DESIGNATE.toInt(),
                        OperationEnvelope.TYPE_ADMIN_DESIGNATE.toInt()
                    )
                }.takeLast(6).map { bytesToHex(entityToEnvelope(it).encodeFullOperation()) }

                val ownerUsuarioId = usuarioConocidoDeIk(comunidad.ownerIkHex)
                    ?: if (resolverIdentidad?.esMio(comunidad.ownerIkHex) == true) remitenteId else ""
                val admins = database.communityDao().getActiveMembers(communityIdHex)
                    .filter { it.role in setOf("OWNER", "LEADER", "ADMIN") }
                    .mapNotNull { usuarioConocidoDeIk(it.authorIkHex) }
                    .distinct()
                val payload = PrivateInvitePayload(
                    communityIdHex = communityIdHex,
                    genesisOpHex = genesisHex,
                    opsHex = soporteOps,
                    ownerUsuarioId = ownerUsuarioId,
                    adminUsuarioIds = (admins + remitenteId).distinct(),
                    inviterIkHex = miIkHexSeguro(),
                    inviterDkaPublicKeyDerHex = miDkaPublicaHex()
                )
                val identidad = identidadMuro ?: return@withContext false
                val prueba = identidad.signWithIk(datosInvitacion(payload, remitenteId, destinoUsuarioId))
                val firmado = json.encodeToString(PrivateInvitePayload.serializer(), payload.copy(firmaIkHex = bytesToHex(prueba)))
                val contenido = "$PREFIX_PRIVATE_INVITE$firmado"
                if (contenido.length > PaqueteMesh.MAX_CONTENIDO_MESH_CHARS) return@withContext false
                if (miUsuarioIdProveedor() != remitenteId) return@withContext false
                database.ledgerDao().enqueueDeliveries(listOf(CommunityDeliveryEntity(
                    idInvitacion(contenido), "$RECIPIENT_USER$destinoUsuarioId", communityIdHex,
                    miIkHexSeguro(), null, null, controlPayload = contenido
                )))
                reintentarEntregasPrivadas()
                true
            }.getOrDefault(false)
        }
    }

    internal suspend fun prepararSolicitudIngresoPrivada(
        communityIdHex: String,
        joinRequestOp: OperationEnvelope
    ): List<CommunityDeliveryEntity> = withContext(ioDispatcher) {
        val comunidad = database.communityDao().getCommunity(communityIdHex) ?: return@withContext emptyList()
        if (comunidad.isDissolved || miUsuarioIdProveedor() == null) return@withContext emptyList()
        val contenido = "$PREFIX_PRIVATE_JOIN_REQ${bytesToHex(joinRequestOp.encodeFullOperation())}"
        if (contenido.length > PaqueteMesh.MAX_CONTENIDO_MESH_CHARS) return@withContext emptyList()
        val opId = joinRequestOp.calculateOpIdHex()
        val sender = bytesToHex(joinRequestOp.authorIk)
        destinosAdminConocidos(communityIdHex, comunidad).map { destino ->
            CommunityDeliveryEntity(opId, "$RECIPIENT_USER$destino", communityIdHex, sender, null, null, controlPayload = contenido)
        }
    }

    internal fun prepararBajaPrivada(op: OperationEnvelope, estado: CommunityState): List<CommunityDeliveryEntity> {
        val sender = bytesToHex(op.authorIk)
        val contenido = "$PREFIX_PRIVATE_LEAVE${bytesToHex(op.encodeFullOperation())}"
        return estado.members.filterValues { it.status == CommunityMemberState.MemberStatus.ACTIVE }.keys
            .filter { it != sender }.map {
                CommunityDeliveryEntity(op.calculateOpIdHex(), it, bytesToHex(op.communityId), sender,
                    null, null, controlPayload = contenido)
            }
    }

    suspend fun entregarClaveEpocaAMiembro(
        communityIdHex: String,
        epochIdBytes: ByteArray,
        ke: ByteArray,
        targetIkHex: String,
        targetDkaPubHex: String? = null,
        targetUsuarioId: String? = null,
        opsIncluidas: List<OperationEnvelope> = emptyList()
    ): Boolean {
        val remitenteId = miUsuarioIdProveedor() ?: return false
        val gestionClaves = clavesEpoca ?: return false
        return withContext(ioDispatcher) {
            runCatching {
                val destino = targetUsuarioId?.takeIf {
                    it.isNotBlank() && !it.equals(targetIkHex, ignoreCase = true)
                } ?: usuarioConocidoDeIk(targetIkHex) ?: return@withContext false
                if (resolverIdentidad?.esMio(destino) == true || destino == remitenteId) return@withContext false
                val cleanTargetIk = targetIkHex.lowercase()
                val dkaHex = targetDkaPubHex?.takeIf { it.isNotBlank() }
                    ?: dkaConocidaDeIk(communityIdHex, cleanTargetIk)
                val dkaPub = dkaHex?.let {
                    runCatching {
                        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(hexToBytes(it)))
                    }.getOrNull()
                }
                val opsHex = opsIncluidas.map { bytesToHex(it.encodeFullOperation()) }
                val payload = if (dkaPub != null) {
                    val share = gestionClaves.createEpochKeyShare(
                        communityId = hexToBytes(communityIdHex),
                        epochId = epochIdBytes,
                        ke = ke,
                        recipientIk = hexToBytes(cleanTargetIk),
                        recipientDkaPublic = dkaPub
                    )
                    EpochKeySharePayload(
                        communityIdHex = communityIdHex,
                        epochIdHex = bytesToHex(epochIdBytes),
                        recipientIkHex = cleanTargetIk,
                        ephemeralPublicKeyBase64 = Base64.encodeToString(share.ephemeralPublicKey, Base64.NO_WRAP),
                        ivBase64 = Base64.encodeToString(share.iv, Base64.NO_WRAP),
                        encryptedKeBase64 = Base64.encodeToString(share.encryptedKe, Base64.NO_WRAP),
                        opsHex = opsHex,
                        senderIkHex = miIkHexSeguro(),
                        senderUsuarioId = remitenteId,
                        senderDkaPublicKeyDerHex = miDkaPublicaHex()
                    )
                } else {
                    EpochKeySharePayload(
                        communityIdHex = communityIdHex,
                        epochIdHex = bytesToHex(epochIdBytes),
                        recipientIkHex = cleanTargetIk,
                        directKeBase64 = Base64.encodeToString(ke, Base64.NO_WRAP),
                        opsHex = opsHex,
                        senderIkHex = miIkHexSeguro(),
                        senderUsuarioId = remitenteId,
                        senderDkaPublicKeyDerHex = miDkaPublicaHex()
                    )
                }
                val contenido = "$PREFIX_EPOCH_KEY_SHARE${json.encodeToString(EpochKeySharePayload.serializer(), payload)}"
                if (contenido.length > PaqueteMesh.MAX_CONTENIDO_MESH_CHARS) return@withContext false
                enviarPorMalla(
                    PaqueteMesh(
                        id = UUID.randomUUID().toString(),
                        chatId = "$CHAT_PREFIX$communityIdHex",
                        remitenteId = remitenteId,
                        destinatarioId = destino,
                        contenido = contenido
                    )
                )
                true
            }.getOrDefault(false)
        }
    }

    internal suspend fun reintentarEntregasPrivadas() = withContext(ioDispatcher) {
        mutexEntregas.withLock {
            val remitente = miUsuarioIdProveedor() ?: return@withLock
            if (messageRouter.peersConectados.value == 0) return@withLock
            val senderIk = miIkHexSeguro().takeIf { it.isNotBlank() } ?: return@withLock
            val repo = communityRepositoryLocal ?: return@withLock
            val dao = database.ledgerDao()
            val now = System.currentTimeMillis()
            for (item in dao.pendingDeliveries(senderIk, now)) {
                if (miUsuarioIdProveedor() != remitente || miIkHexSeguro() != senderIk) return@withLock
                val comunidad = database.communityDao().getCommunity(item.communityId)
                val solicitudIngreso = item.controlPayload?.startsWith(PREFIX_PRIVATE_JOIN_REQ) == true
                val retiro = item.controlPayload?.startsWith(PREFIX_PRIVATE_LEAVE) == true
                val puedeEnviar = comunidad != null && !comunidad.isDissolved && if (solicitudIngreso) {
                    database.communityDao().getMember(item.communityId, senderIk)?.status == "REQUESTED"
                } else if (retiro) {
                    database.communityDao().getMember(item.communityId, senderIk)?.status == "LEFT"
                } else esMiembroAutorizado(item.communityId, remitente, comunidad, soloAdmin = true)
                val comprobarReceptor = item.epochId != null || item.controlPayload?.startsWith(PREFIX_PRIVATE_MEMBER_OP) == true
                val puedeRecibir = !comprobarReceptor || comunidad != null &&
                    esMiembroAutorizado(item.communityId, item.recipientIk, comunidad, soloAdmin = false)
                if (!puedeEnviar || !puedeRecibir) {
                    dao.confirmDelivery(item.opId, item.recipientIk, senderIk, item.communityId)
                    continue
                }
                dao.deferDelivery(item.opId, item.recipientIk, now + 15_000L)
                val destino = if (item.recipientIk.startsWith(RECIPIENT_USER)) item.recipientIk.removePrefix(RECIPIENT_USER)
                    else usuarioConocidoDeIk(item.recipientIk) ?: continue
                if (item.controlPayload != null) {
                    enviarPorMalla(PaqueteMesh(
                        id = UUID.randomUUID().toString(),
                        chatId = "$CHAT_PREFIX${item.communityId}",
                        remitenteId = remitente,
                        destinatarioId = destino,
                        contenido = item.controlPayload
                    ))
                    continue
                }
                val operacion = dao.getOperation(item.opId)?.let(::entityToEnvelope) ?: continue
                if (item.epochId == null) {
                    enviarPorMalla(PaqueteMesh(
                        id = UUID.randomUUID().toString(),
                        chatId = "$CHAT_PREFIX${item.communityId}",
                        remitenteId = remitente,
                        destinatarioId = destino,
                        contenido = "$PREFIX_PRIVATE_REVOCATION${bytesToHex(operacion.encodeFullOperation())}"
                    ))
                } else {
                    val key = repo.readDeliveryKey(item.communityId, item.epochId) ?: continue
                    val previa = item.precedingOpId?.let { dao.getOperation(it) }?.let(::entityToEnvelope)
                    if (item.precedingOpId != null && previa == null) continue
                    try {
                        entregarClaveEpocaAMiembro(
                            item.communityId, hexToBytes(item.epochId), key, item.recipientIk,
                            targetUsuarioId = destino, opsIncluidas = listOfNotNull(previa, operacion)
                        )
                    } finally {
                        key.fill(0)
                    }
                }
            }
        }
    }

    private suspend fun emitirReciboEntrega(communityId: String, recepcion: PaqueteMesh, opId: String) {
        val miId = miUsuarioIdProveedor() ?: return
        if (miId != recepcion.destinatarioId && resolverIdentidad?.esMio(recepcion.destinatarioId.orEmpty()) != true) return
        enviarPorMalla(PaqueteMesh(
            id = UUID.randomUUID().toString(),
            chatId = "$CHAT_PREFIX$communityId",
            remitenteId = miId,
            destinatarioId = recepcion.remitenteId,
            contenido = "$PREFIX_DELIVERY_RECEIPT$opId"
        ))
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
                if (comunidad != null && !esPublica(comunidad) && !esOnboardingPrivadoDirigido(original)) return false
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
                        if (opsInsertadas > 0 && comunidad != null && !comunidad.isDissolved &&
                            (esPublica(comunidad) || esMiembroAutorizado(communityIdHex, remitenteId, comunidad, soloAdmin = false))
                        ) {
                            val reqPosts = PaqueteMesh(
                                id = UUID.randomUUID().toString(), chatId = paquete.chatId,
                                remitenteId = remitenteId, destinatarioId = paquete.remitenteId,
                                contenido = PREFIX_POSTS_REQ
                            )
                            if (esPublica(comunidad)) enviarPorMalla(reqPosts) else enviarComunidad(reqPosts)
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
                                    if (!esPublica(comunidad) && clavesEpoca != null) return@withContext true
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
                                if (comunidad != null && !esPublica(comunidad) && clavesEpoca != null) return@withContext true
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
                                    if (!esPublica(comunidad) && clavesEpoca != null) return@withContext true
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
                        val autorizado = comunidad != null && !comunidad.isDissolved &&
                            (esPublica(comunidad) || esMiembroAutorizado(communityIdHex, paquete.remitenteId, comunidad, soloAdmin = false))
                        if (paquete.destinatarioId != null && autorizado) {
                            if (comunidad != null && !esPublica(comunidad)) {
                                emitirTodosLosMiembros(communityIdHex, destinatarioId = paquete.remitenteId)
                            }
                            emitirTodasLasPublicaciones(communityIdHex, destinatarioId = paquete.remitenteId)
                        }
                        true
                    }

                    paquete.contenido.startsWith(PREFIX_PRIVATE_INVITE) -> {
                        procesarInvitacionPrivada(communityIdHex, paquete, remitenteId)
                    }

                    paquete.contenido.startsWith(PREFIX_PRIVATE_JOIN_REQ) -> {
                        procesarSolicitudIngresoPrivada(communityIdHex, paquete, remitenteId)
                    }

                    paquete.contenido.startsWith(PREFIX_EPOCH_KEY_SHARE) -> {
                        procesarEpochKeyShare(communityIdHex, paquete, remitenteId)
                    }

                    paquete.contenido.startsWith(PREFIX_DELIVERY_RECEIPT) -> {
                        val destino = paquete.destinatarioId ?: return@withContext false
                        if (destino != remitenteId && resolverIdentidad?.esMio(destino) != true) return@withContext false
                        val opId = paquete.contenido.removePrefix(PREFIX_DELIVERY_RECEIPT)
                        if (!opId.matches(Regex("[0-9a-f]{64}"))) return@withContext false
                        val miIk = miIkHexSeguro()
                        val ledgerDao = database.ledgerDao()
                        val entrega = ledgerDao.findDeliveries(opId, miIk, communityIdHex).firstOrNull { item ->
                            item.recipientIk == "$RECIPIENT_USER${paquete.remitenteId}" ||
                                usuarioConocidoDeIk(item.recipientIk) == paquete.remitenteId
                        } ?: return@withContext false
                        ledgerDao.confirmDelivery(opId, entrega.recipientIk, miIk, communityIdHex) > 0
                    }

                    paquete.contenido.startsWith(PREFIX_PRIVATE_MEMBER_OP) -> {
                        val comunidad = database.communityDao().getCommunity(communityIdHex) ?: return@withContext false
                        if (!esMiembroAutorizado(communityIdHex, remitenteId, comunidad, soloAdmin = false)) return@withContext false
                        val opHex = paquete.contenido.removePrefix(PREFIX_PRIVATE_MEMBER_OP)
                        val op = decodeVerifiedOperation(communityIdHex, opHex) ?: return@withContext false
                        val ik = usuarioConocidoDeIk(bytesToHex(op.authorIk)) ?: return@withContext false
                        if (op.operationType != OperationEnvelope.TYPE_JOIN_ACCEPT || ik != paquete.remitenteId) return@withContext false
                        val aplicada = procesarOperacionEntrante(communityIdHex, opHex)
                        if (!aplicada && database.ledgerDao().getOperation(op.calculateOpIdHex()) == null) return@withContext false
                        emitirReciboEntrega(communityIdHex, paquete, op.calculateOpIdHex())
                        if (aplicada) _eventosSincronizacion.emit(SyncEvent.MiembrosActualizados(communityIdHex))
                        true
                    }

                    paquete.contenido.startsWith(PREFIX_PRIVATE_LEAVE) ->
                        procesarBajaPrivada(communityIdHex, paquete, remitenteId)

                    paquete.contenido.startsWith(PREFIX_PRIVATE_REVOCATION) -> {
                        val destino = paquete.destinatarioId ?: return@withContext false
                        if (destino != remitenteId && resolverIdentidad?.esMio(destino) != true) return@withContext false
                        val opHex = paquete.contenido.removePrefix(PREFIX_PRIVATE_REVOCATION)
                        val op = decodeVerifiedOperation(communityIdHex, opHex) ?: return@withContext false
                        if (op.operationType != OperationEnvelope.TYPE_EXPEL) return@withContext false
                        val target = json.decodeFromString<CommunityLedger.ExpelBody>(op.bodyBytes.toString(Charsets.UTF_8))
                        if (!target.targetIkHex.equals(miIkHexSeguro(), ignoreCase = true)) return@withContext false
                        val aplicada = procesarOperacionEntrante(communityIdHex, opHex)
                        if (!aplicada && database.ledgerDao().getOperation(op.calculateOpIdHex()) == null) {
                            return@withContext false
                        }
                        communityRepositoryLocal?.clearEpochKeysForCommunity(communityIdHex)
                        emitirReciboEntrega(communityIdHex, paquete, op.calculateOpIdHex())
                        if (aplicada) _eventosSincronizacion.emit(SyncEvent.MiembrosActualizados(communityIdHex))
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

    private fun verificarFirmaOperacion(envelope: OperationEnvelope): Boolean {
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
        }
        return signatureValid
    }

    private fun datosInvitacion(payload: PrivateInvitePayload, origen: String, destino: String): ByteArray {
        val contenido = json.encodeToString(PrivateInvitePayload.serializer(), payload.copy(firmaIkHex = ""))
        return PaqueteMesh(
            id = "invitacion-privada-v1", chatId = "$CHAT_PREFIX${payload.communityIdHex}",
            remitenteId = origen, destinatarioId = destino, contenido = contenido, timestamp = 0
        ).datosFirmados().toByteArray(Charsets.UTF_8)
    }

    private fun idInvitacion(contenido: String): String =
        bytesToHex(MessageDigest.getInstance("SHA-256").digest(contenido.toByteArray(Charsets.UTF_8)))

    private suspend fun procesarInvitacionPrivada(
        communityIdHex: String,
        paquete: PaqueteMesh,
        miUsuarioId: String
    ): Boolean {
        val destino = paquete.destinatarioId ?: return false
        if (destino != miUsuarioId && resolverIdentidad?.esMio(destino) != true) return false
        val payload = json.decodeFromString(
            PrivateInvitePayload.serializer(),
            paquete.contenido.removePrefix(PREFIX_PRIVATE_INVITE)
        )
        if (!payload.communityIdHex.equals(communityIdHex, ignoreCase = true) || payload.opsHex.size > 6) return false
        val inviterIkClean = payload.inviterIkHex.trim().lowercase()
        if (identidadMuro?.verifyWithPublicKey(
                hexToBytes(inviterIkClean), datosInvitacion(payload, paquete.remitenteId, destino), hexToBytes(payload.firmaIkHex)
            ) != true
        ) return false
        val genesisBytes = hexToBytes(payload.genesisOpHex)
        if (!OperationValidator.validateBasicEnvelope(genesisBytes).isValid) return false
        val genesisEnv = OperationEnvelope.decode(genesisBytes)
        if (genesisEnv.operationType != OperationEnvelope.TYPE_GENESIS ||
            !genesisEnv.calculateOpIdHex().equals(communityIdHex, ignoreCase = true) ||
            !verificarFirmaOperacion(genesisEnv)
        ) return false
        val genesisBody = runCatching {
            json.decodeFromString<CommunityLedger.GenesisBody>(String(genesisEnv.bodyBytes, Charsets.UTF_8))
        }.getOrNull() ?: return false
        if (genesisBody.tipo.esTipoComunidadAbierta()) return false

        val ownerIkHex = bytesToHex(genesisEnv.authorIk)
        if (inviterIkClean != ownerIkHex && payload.opsHex.isEmpty()) {
            return false
        }

        val guardada = procesarOperacionEntrante(
            channelCommunityIdHex = communityIdHex,
            opHex = payload.genesisOpHex,
            drenarPendientes = false,
            permitirGenesisPrivado = true
        )
        for (opHex in payload.opsHex) {
            procesarOperacionEntrante(communityIdHex, opHex, drenarPendientes = false)
        }
        val comunidad = database.communityDao().getCommunity(communityIdHex) ?: return false
        if (!esMiembroAutorizado(communityIdHex, inviterIkClean, comunidad, soloAdmin = true)) return false
        registrarUsuarioParaIk(inviterIkClean, paquete.remitenteId)
        if (payload.inviterDkaPublicKeyDerHex.isNotBlank()) {
            registrarDkaParaIk(inviterIkClean, payload.inviterDkaPublicKeyDerHex)
        }
        val miIk = miIkHexSeguro().takeIf { it.isNotBlank() } ?: return false
        if (database.communityDao().getMember(communityIdHex, miIk) == null) {
            database.communityDao().upsertMember(CommunityMemberEntity(
                communityIdHex = communityIdHex, authorIkHex = miIk,
                role = "MEMBER", status = "INVITED", joinedAtOwnerSeq = 0L
            ))
        }
        registrarDestinosAdmin(
            communityIdHex,
            listOf(paquete.remitenteId, payload.ownerUsuarioId) + payload.adminUsuarioIds
        )
        if (guardada || payload.opsHex.isNotEmpty()) {
            _eventosSincronizacion.emit(SyncEvent.OperacionesRecibidas(communityIdHex, 1))
        }
        emitirReciboEntrega(communityIdHex, paquete, idInvitacion(paquete.contenido))
        return true
    }

    private suspend fun procesarSolicitudIngresoPrivada(
        communityIdHex: String,
        paquete: PaqueteMesh,
        miUsuarioId: String
    ): Boolean {
        val destino = paquete.destinatarioId ?: return false
        if (destino != miUsuarioId && resolverIdentidad?.esMio(destino) != true) return false
        val comunidad = database.communityDao().getCommunity(communityIdHex) ?: return false
        if (comunidad.isDissolved || !esMiembroAutorizado(communityIdHex, miUsuarioId, comunidad, soloAdmin = true)) {
            return false
        }
        val opHex = paquete.contenido.removePrefix(PREFIX_PRIVATE_JOIN_REQ)
        val opBytes = hexToBytes(opHex)
        if (!OperationValidator.validateBasicEnvelope(opBytes).isValid) return false
        val envelope = OperationEnvelope.decode(opBytes)
        if (envelope.operationType != OperationEnvelope.TYPE_JOIN_REQUEST ||
            !bytesToHex(envelope.communityId).equals(communityIdHex, ignoreCase = true) ||
            !verificarFirmaOperacion(envelope)
        ) return false
        val applicantIkHex = bytesToHex(envelope.authorIk).lowercase()
        val body = runCatching {
            json.decodeFromString(
                CommunityJoinRequests.JoinRequestPayload.serializer(),
                String(envelope.bodyBytes, Charsets.UTF_8)
            )
        }.getOrNull() ?: return false
        if (!body.applicantIkHex.equals(applicantIkHex, ignoreCase = true) ||
            body.applicantUsuarioId != paquete.remitenteId
        ) return false
        val dkaValida = runCatching {
            KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(hexToBytes(body.applicantDkaPublicKeyDerHex)))
        }.isSuccess
        if (!dkaValida) return false

        val miembroActual = database.communityDao().getMember(communityIdHex, applicantIkHex)
        if (miembroActual?.status in setOf("ACTIVE", "BANNED", "EXPELLED")) {
            emitirReciboEntrega(communityIdHex, paquete, envelope.calculateOpIdHex())
            return true
        }
        val aplicado = communityRepositoryLocal?.applyOperation(communityIdHex, envelope)
        if (aplicado != null && aplicado != OwnerSpine.EvaluationStatus.CONFIRMED) {
            return false
        }
        if (communityRepositoryLocal == null) {
            database.ledgerDao().insertOperation(envelopeToEntity(communityIdHex, envelope))
        }
        database.communityDao().upsertMember(
            CommunityMemberEntity(
                communityIdHex = communityIdHex,
                authorIkHex = applicantIkHex,
                role = "MEMBER",
                status = "REQUESTED",
                joinedAtOwnerSeq = 0L
            )
        )
        registrarUsuarioParaIk(applicantIkHex, paquete.remitenteId)
        registrarDkaParaIk(applicantIkHex, body.applicantDkaPublicKeyDerHex)
        val cleanNombre = body.displayName.trim().take(64)
        if (cleanNombre.isNotBlank()) {
            runCatching {
                val peerExistente = database.peerProfileDao().getPeer(applicantIkHex)
                database.peerProfileDao().insertOrUpdate(
                    (peerExistente ?: PeerProfileEntity(
                        usuarioId = applicantIkHex,
                        nombre = cleanNombre
                    )).copy(
                        nombre = cleanNombre,
                        ultimaVezVisto = System.currentTimeMillis()
                    )
                )
            }
        }
        _eventosSincronizacion.emit(SyncEvent.MiembrosActualizados(communityIdHex))
        emitirReciboEntrega(communityIdHex, paquete, envelope.calculateOpIdHex())
        return true
    }

    private suspend fun procesarEpochKeyShare(
        communityIdHex: String,
        paquete: PaqueteMesh,
        miUsuarioId: String
    ): Boolean {
        val destino = paquete.destinatarioId ?: return false
        if (destino != miUsuarioId && resolverIdentidad?.esMio(destino) != true) return false
        val gestionClaves = clavesEpoca ?: return false
        val comunidad = database.communityDao().getCommunity(communityIdHex) ?: return false
        if (comunidad.isDissolved) return false

        val payload = json.decodeFromString(
            EpochKeySharePayload.serializer(),
            paquete.contenido.removePrefix(PREFIX_EPOCH_KEY_SHARE)
        )
        if (!payload.communityIdHex.equals(communityIdHex, ignoreCase = true)) return false
        val miIk = miIkHexSeguro()
        if (miIk.isNotBlank() && !miIk.equals(payload.recipientIkHex, ignoreCase = true)) return false

        val declarado = payload.senderIkHex.lowercase()
        if (usuarioConocidoDeIk(declarado) == paquete.remitenteId) registrarUsuarioParaIk(declarado, paquete.remitenteId)
        val senderIk = resolverIdentidad?.ikDe(paquete.remitenteId)?.lowercase() ?: return false
        if (!payload.senderIkHex.equals(senderIk, ignoreCase = true) ||
            !esMiembroAutorizado(communityIdHex, paquete.remitenteId, comunidad, soloAdmin = true)
        ) return false
        if (payload.opsHex.size !in 1..2) return false
        val ops = payload.opsHex.map { decodeVerifiedOperation(communityIdHex, it) ?: return false }
        val prueba = ops.last()
        if (bytesToHex(prueba.authorIk) != senderIk) return false
        when (prueba.operationType) {
            OperationEnvelope.TYPE_JOIN_ACCEPT -> {
                if (ops.size != 1) return false
                val alta = json.decodeFromString<CommunityLedger.RoleDesignateBody>(prueba.bodyBytes.toString(Charsets.UTF_8))
                if (!alta.targetIkHex.equals(miIk, ignoreCase = true)) return false
            }
            OperationEnvelope.TYPE_EPOCH_ROTATE -> {
                if (prueba.bodyBytes.size != 32 && database.ledgerDao().getOperation(prueba.calculateOpIdHex()) == null) {
                    return false
                }
                if (ops.size == 2) {
                    val anterior = ops.first()
                    if (anterior.operationType !in listOf(OperationEnvelope.TYPE_EXPEL, OperationEnvelope.TYPE_LEAVE) ||
                        (anterior.operationType == OperationEnvelope.TYPE_EXPEL && bytesToHex(anterior.authorIk) != senderIk)
                    ) return false
                }
            }
            else -> return false
        }

        val epochIdBytes = hexToBytes(payload.epochIdHex)
        if (!prueba.epochId.contentEquals(epochIdBytes)) return false
        if (database.ledgerDao().getOperation(prueba.calculateOpIdHex()) != null &&
            comunidad.currentEpochIdHex != payload.epochIdHex &&
            database.ledgerDao().getEpochKey(communityIdHex, payload.epochIdHex) != null
        ) {
            emitirReciboEntrega(communityIdHex, paquete, prueba.calculateOpIdHex())
            return true
        }
        val communityIdBytes = hexToBytes(communityIdHex)
        val ke = if (payload.ephemeralPublicKeyBase64.isNotBlank()) {
            val dkm = deviceKeyManager ?: return false
            val devId = deviceIdProvider?.invoke() ?: identidadMuro?.getOrLoadDeviceId(context) ?: return false
            val dkaPriv = dkm.getOrCreateDkaKeyPair(devId.toString()).private
            val share = EpochKeyManager.EpochKeyShare(
                communityId = communityIdBytes,
                epochId = epochIdBytes,
                recipientIk = hexToBytes(payload.recipientIkHex),
                ephemeralPublicKey = Base64.decode(payload.ephemeralPublicKeyBase64, Base64.NO_WRAP),
                iv = Base64.decode(payload.ivBase64, Base64.NO_WRAP),
                encryptedKe = Base64.decode(payload.encryptedKeBase64, Base64.NO_WRAP)
            )
            gestionClaves.decryptEpochKeyShare(share, dkaPriv)
        } else {
            val directB64 = payload.directKeBase64?.takeIf { it.isNotBlank() } ?: return false
            Base64.decode(directB64, Base64.NO_WRAP)
        }
        val repo = communityRepositoryLocal ?: return false
        val guardada = try {
            repo.acceptDeliveredEpoch(communityIdHex, miIk.lowercase(), epochIdBytes, ke, ops)
        } finally {
            ke.fill(0)
        }
        if (!guardada) return false
        emitirReciboEntrega(communityIdHex, paquete, prueba.calculateOpIdHex())

        if (payload.senderIkHex.isNotBlank()) {
            registrarUsuarioParaIk(payload.senderIkHex, paquete.remitenteId)
            if (payload.senderDkaPublicKeyDerHex.isNotBlank()) {
                registrarDkaParaIk(payload.senderIkHex, payload.senderDkaPublicKeyDerHex)
            }
        }
        registrarDestinosAdmin(communityIdHex, listOfNotNull(paquete.remitenteId, payload.senderUsuarioId.takeIf { it.isNotBlank() }))

        _eventosSincronizacion.emit(SyncEvent.OperacionesRecibidas(communityIdHex, ops.size))
        _eventosSincronizacion.emit(SyncEvent.MiembrosActualizados(communityIdHex))

        val localHead = database.ledgerDao().getOwnerHead(communityIdHex)
        val req = CommunitySyncProtocol.InventoryRequest(
            communityIdHex = communityIdHex,
            fromOwnerSeq = (localHead?.ownerHeadSeq ?: 0L) + 1L
        )
        val reqBase64 = Base64.encodeToString(CommunitySyncProtocol.serializeRequest(req), Base64.NO_WRAP)
        enviarComunidad(
            PaqueteMesh(
                id = UUID.randomUUID().toString(),
                chatId = "$CHAT_PREFIX$communityIdHex",
                remitenteId = miUsuarioId,
                destinatarioId = paquete.remitenteId,
                contenido = "$PREFIX_REQ$reqBase64"
            )
        )
        enviarComunidad(
            PaqueteMesh(
                id = UUID.randomUUID().toString(),
                chatId = "$CHAT_PREFIX$communityIdHex",
                remitenteId = miUsuarioId,
                destinatarioId = paquete.remitenteId,
                contenido = PREFIX_POSTS_REQ
            )
        )
        return true
    }

    private suspend fun procesarBajaPrivada(communityId: String, paquete: PaqueteMesh, miId: String): Boolean {
        val comunidad = database.communityDao().getCommunity(communityId) ?: return false
        if (!esMiembroAutorizado(communityId, miId, comunidad, soloAdmin = false)) return false
        val opHex = paquete.contenido.removePrefix(PREFIX_PRIVATE_LEAVE)
        val op = decodeVerifiedOperation(communityId, opHex) ?: return false
        if (op.operationType != OperationEnvelope.TYPE_LEAVE || usuarioConocidoDeIk(bytesToHex(op.authorIk)) != paquete.remitenteId) {
            return false
        }
        val id = op.calculateOpIdHex()
        if (database.ledgerDao().getOperation(id) == null) {
            val aplicada = if (comunidad.ownerIkHex == miIkHexSeguro()) {
                val miIdentidad = identidadMuro ?: return false
                val devId = deviceIdProvider?.invoke() ?: miIdentidad.getOrLoadDeviceId(context)
                communityRepositoryLocal?.rotateEpochKey(
                    communityId, miIdentidad.ikPublicBytes, devId, miIdentidad.ikPrivateKey, expulsion = op
                ) != null
            } else procesarOperacionEntrante(communityId, opHex)
            if (!aplicada) return false
            _eventosSincronizacion.emit(SyncEvent.MiembrosActualizados(communityId))
        }
        emitirReciboEntrega(communityId, paquete, id)
        return true
    }

    private fun decodeVerifiedOperation(communityId: String, hex: String): OperationEnvelope? {
        val bytes = hexToBytes(hex)
        if (!OperationValidator.validateBasicEnvelope(bytes).isValid) return null
        return OperationEnvelope.decode(bytes).takeIf {
            bytesToHex(it.communityId) == communityId && verificarFirmaOperacion(it)
        }
    }

    private suspend fun procesarOperacionEntrante(
        channelCommunityIdHex: String,
        opHex: String,
        drenarPendientes: Boolean = true,
        permitirGenesisPrivado: Boolean = false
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
            if (!verificarFirmaOperacion(envelope)) return false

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
                        if (!permitirGenesisPrivado && clavesEpoca != null &&
                            genesisBody?.tipo?.esTipoComunidadAbierta() != true
                        ) {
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
                    if (envelope.operationType == OperationEnvelope.TYPE_JOIN_ACCEPT) {
                        val alta = json.decodeFromString<CommunityLedger.RoleDesignateBody>(
                            envelope.bodyBytes.toString(Charsets.UTF_8)
                        )
                        alta.targetUsuarioId?.takeIf(ID_SAFE_REGEX::matches)?.let { registrarUsuarioParaIk(alta.targetIkHex, it) }
                    }
                    if (envelope.operationType == OperationEnvelope.TYPE_EXPEL) {
                        val targetIk = runCatching {
                            json.decodeFromString<CommunityLedger.ExpelBody>(String(envelope.bodyBytes, Charsets.UTF_8)).targetIkHex
                        }.getOrNull()
                        if (targetIk != null && resolverIdentidad?.esMio(targetIk) == true) {
                            repoLocal.clearEpochKeysForCommunity(targetCommunityIdHex)
                        }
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
