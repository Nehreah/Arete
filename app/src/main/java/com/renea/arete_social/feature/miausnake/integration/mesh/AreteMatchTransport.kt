package com.renea.arete_social.feature.miausnake.integration.mesh

import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.feature.miausnake.match.EnvelopeDecode
import com.renea.arete_social.feature.miausnake.match.InboundMatch
import com.renea.arete_social.feature.miausnake.match.MatchCodec
import com.renea.arete_social.feature.miausnake.match.MatchEnvelope
import com.renea.arete_social.feature.miausnake.match.MatchLinkPreference
import com.renea.arete_social.feature.miausnake.match.MatchTransport
import com.renea.arete_social.feature.miausnake.match.NearbyPeer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.mapNotNull

/**
 * Adaptador de [MatchTransport] sobre el [MessageRouter] de Aréte (BLE GATT y Wi‑Fi LAN). Miau Snake NO
 * abre su propia pila de red ni su propia identidad: usa los paquetes firmados del router.
 */
class AreteMatchTransport(
    private val router: MessageRouter,
    private val miIdProveedor: () -> String?,
    private val forceBleConnect: (String) -> Unit = {},
    private val refreshWifi: () -> Unit = {},
    private val onRealtimeModeChanged: (peerId: String?, enabled: Boolean) -> Unit = { _, _ -> }
) : MatchTransport {

    private val _preference = MutableStateFlow(MatchLinkPreference.AUTO)
    val linkPreference: StateFlow<MatchLinkPreference> = _preference.asStateFlow()

    override val incoming: Flow<InboundMatch> = router.todosLosPaquetesEntrantes()
        .filter { it.chatId == ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH }
        .mapNotNull { toInbound(it) }

    override val linkedPeers: StateFlow<Int> get() = router.peersLocalesConectados

    override fun setLinkPreference(preference: MatchLinkPreference) {
        _preference.value = preference
    }

    override fun activeChannelsFor(peerId: String): Set<String> = router.canalesDePeer(peerId)

    override fun setRealtimeMode(peerId: String?, enabled: Boolean) {
        onRealtimeModeChanged(peerId, enabled)
    }

    override fun ensurePeerLink(peerId: String) {
        val pref = _preference.value
        if (pref != MatchLinkPreference.WIFI) forceBleConnect(peerId)
        if (pref != MatchLinkPreference.BLUETOOTH) refreshWifi()
    }

    private fun allowedChannels(pref: MatchLinkPreference): Set<String> = when (pref) {
        MatchLinkPreference.AUTO -> setOf("wifi", "ble")
        MatchLinkPreference.BLUETOOTH -> setOf("ble")
        MatchLinkPreference.WIFI -> setOf("wifi")
    }

    override suspend fun send(peerId: String, envelope: MatchEnvelope): Boolean {
        val miId = miIdProveedor() ?: return false
        val pref = _preference.value
        val allowed = allowedChannels(pref)
        if (router.peersLocalesConectados.value <= 0) {
            ensurePeerLink(peerId)
            return false
        }
        val text = runCatching { MatchCodec.encode(envelope) }.getOrNull() ?: return false
        val crudo = PaqueteMesh(
            id = envelope.messageId,
            chatId = ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH,
            remitenteId = miId,
            destinatarioId = peerId,
            contenido = text,
            ttl = 1,
            timestamp = System.currentTimeMillis()
        )
        return runCatching {
            val firmado = router.firmarPaquete(crudo)
            val dirigidoOk = router.enviarPorTransporte(peerId, firmado, allowed)
            if (dirigidoOk) return@runCatching true
            if (pref == MatchLinkPreference.AUTO) {
                val localOk = router.reenviarLocal(firmado, allowed)
                if (!localOk) ensurePeerLink(peerId)
                localOk
            } else {
                ensurePeerLink(peerId)
                false
            }
        }.getOrDefault(false)
    }

    private fun toInbound(p: PaqueteMesh): InboundMatch? {
        val miId = miIdProveedor() ?: return null
        if (mismoId(p.remitenteId, miId) || !mismoId(p.destinatarioId, miId)) return null
        val env = (MatchCodec.decode(p.contenido) as? EnvelopeDecode.Ok)?.envelope ?: return null
        return InboundMatch(env, p.remitenteId, signed = p.firma != null && p.clavePublicaRemitente != null)
    }

    private fun mismoId(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        fun n(s: String) = s.trim().lowercase().replace("-", "")
        return n(a) == n(b)
    }
}

/**
 * Descubrimiento de amigos y jugadores cercanos por radio (Bluetooth BLE y/o Wi‑Fi LAN).
 * No oculta a un amigo por tener ubicación GPS conocida: fusiona explícitamente las fuentes BLE y Wi‑Fi.
 */
class AreteNearby(
    private val bleDevices: Flow<List<Dispositivo>>,
    private val wifiDevices: Flow<List<Dispositivo>>,
    private val friendsIds: Flow<Set<String>>,
    private val nameResolver: (String) -> String?,
    private val miIdProveedor: () -> String?,
    private val router: MessageRouter
) {
    private fun normalizarId(raw: String?): String =
        raw?.trim()?.lowercase()?.replace("-", "").orEmpty()

    fun peers(): Flow<List<NearbyPeer>> = combine(
        bleDevices,
        wifiDevices,
        friendsIds
    ) { bleList, wifiList, amigos ->
        val yoNorm = normalizarId(miIdProveedor())
        val amigosNorm = amigos.map { normalizarId(it) }.toHashSet()
        data class Acc(
            val userId: String,
            var displayName: String,
            var viaBle: Boolean = false,
            var viaWifi: Boolean = false,
            var rssi: Int? = null
        )
        val mapa = LinkedHashMap<String, Acc>()

        fun upsert(d: Dispositivo, isBle: Boolean, isWifi: Boolean) {
            val uid = d.usuarioId?.takeIf { it.isNotBlank() } ?: return
            val key = normalizarId(uid)
            if (key.isEmpty() || key == yoNorm) return
            val resolved = nameResolver(uid)?.takeIf { it.isNotBlank() } ?: d.nombre
            val channels = router.canalesDePeer(uid)
            val prev = mapa[key]
            if (prev == null) {
                mapa[key] = Acc(
                    userId = uid,
                    displayName = resolved,
                    viaBle = isBle || "ble" in channels,
                    viaWifi = isWifi || "wifi" in channels,
                    rssi = if (isBle) d.señal else null
                )
            } else {
                prev.viaBle = prev.viaBle || isBle || "ble" in channels
                prev.viaWifi = prev.viaWifi || isWifi || "wifi" in channels
                if (isBle && d.señal != null) prev.rssi = d.señal
                if (resolved.isNotBlank() && !resolved.startsWith("Aréte (") && !resolved.startsWith("Nodo ")) {
                    prev.displayName = resolved
                }
            }
        }

        bleList.forEach { upsert(it, isBle = true, isWifi = false) }
        wifiList.forEach { upsert(it, isBle = false, isWifi = true) }

        mapa.entries.map { (key, acc) ->
            NearbyPeer(
                userId = acc.userId,
                displayName = acc.displayName,
                isFriend = key in amigosNorm,
                viaBluetooth = acc.viaBle,
                viaWifi = acc.viaWifi,
                rssi = acc.rssi
            )
        }.sortedWith(
            compareByDescending<NearbyPeer> { it.isFriend }
                .thenByDescending { it.viaWifi && it.viaBluetooth }
                .thenByDescending { it.viaWifi }
                .thenByDescending { it.rssi ?: Int.MIN_VALUE }
        )
    }

    fun offlineFriends(visiblePeers: List<NearbyPeer>): Flow<List<NearbyPeer>> =
        friendsIds.mapNotNull { amigos ->
            val yoNorm = normalizarId(miIdProveedor())
            val visibles = visiblePeers.map { normalizarId(it.userId) }.toHashSet()
            amigos.asSequence()
                .filter { normalizarId(it).isNotEmpty() && normalizarId(it) != yoNorm && normalizarId(it) !in visibles }
                .distinctBy { normalizarId(it) }
                .map { fid ->
                    NearbyPeer(
                        userId = fid,
                        displayName = nameResolver(fid)?.takeIf { it.isNotBlank() } ?: "Amigo (${fid.take(6)})",
                        isFriend = true,
                        viaBluetooth = false,
                        viaWifi = false
                    )
                }
                .toList()
        }
}
