package com.renea.arete_social.feature.miausnake.integration.mesh

import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.feature.juegos.mesh.CanalLocalJuegoMichi
import com.renea.arete_social.feature.juegos.mesh.RetoLocalSeleccionado
import com.renea.arete_social.feature.juegos.mesh.RutaLocalJuego
import com.renea.arete_social.feature.juegos.mesh.fusionarParesDeRadio
import com.renea.arete_social.feature.juegos.mesh.normalizarIdJuego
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
    private val onRealtimeModeChanged: (peerId: String?, enabled: Boolean) -> Unit = { _, _ -> },
    invitacionInicial: PaqueteMesh? = null
) : MatchTransport {

    private val _preference = MutableStateFlow(MatchLinkPreference.AUTO)
    val linkPreference: StateFlow<MatchLinkPreference> = _preference.asStateFlow()

    private val canal = CanalLocalJuegoMichi(router, ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH, miIdProveedor)
    private val reto = invitacionInicial?.let { paquete ->
        (MatchCodec.decode(paquete.contenido) as? EnvelopeDecode.Ok)?.envelope?.let {
            RetoLocalSeleccionado(paquete, it.sessionId)
        }
    }
    override val incoming: Flow<InboundMatch> = canal.entrantes(invitacionInicial).mapNotNull(::toInbound)

    override val linkedPeers: StateFlow<Int> get() = router.peersLocalesConectados

    override fun setLinkPreference(preference: MatchLinkPreference) {
        _preference.value = preference
    }

    override fun activeChannelsFor(peerId: String): Set<String> =
        router.canalesDePeer(peerId).intersect(rutaLocal(_preference.value).canales)

    override fun setRealtimeMode(peerId: String?, enabled: Boolean) {
        onRealtimeModeChanged(peerId, enabled)
    }

    override fun ensurePeerLink(peerId: String) {
        val pref = _preference.value
        if (pref != MatchLinkPreference.WIFI) forceBleConnect(peerId)
        if (pref != MatchLinkPreference.BLUETOOTH) refreshWifi()
    }

    private fun rutaLocal(pref: MatchLinkPreference): RutaLocalJuego = when (pref) {
        MatchLinkPreference.AUTO -> RutaLocalJuego.AUTOMATICA
        MatchLinkPreference.BLUETOOTH -> RutaLocalJuego.BLUETOOTH
        MatchLinkPreference.WIFI -> RutaLocalJuego.WIFI
    }

    override suspend fun send(peerId: String, envelope: MatchEnvelope): Boolean {
        val miId = miIdProveedor() ?: return false
        val ruta = rutaLocal(_preference.value)
        val text = runCatching { MatchCodec.encode(envelope) }.getOrNull() ?: return false
        return canal.enviar(miId, peerId, envelope.messageId, text, ruta) { ensurePeerLink(peerId) }
    }

    private fun toInbound(p: PaqueteMesh): InboundMatch? {
        val env = (MatchCodec.decode(p.contenido) as? EnvelopeDecode.Ok)?.envelope ?: return null
        if (reto?.coincide(env.sessionId, p.remitenteId) == false) return null
        return InboundMatch(env, p.remitenteId, signed = p.firma != null && p.clavePublicaRemitente != null)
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
    fun peers(): Flow<List<NearbyPeer>> = combine(
        bleDevices,
        wifiDevices,
        friendsIds
    ) { bleList, wifiList, amigos ->
        val miId = miIdProveedor()
        val amigosNorm = amigos.map(::normalizarIdJuego).toHashSet()
        fusionarParesDeRadio(bleList, wifiList, miId, nameResolver, router::canalesDePeer).map { par ->
            // Esta vista conserva sus etiquetas históricas: muestran tanto detección como enlace.
            val rutasVisibles = par.detectadoPor + par.enlaces
            NearbyPeer(
                userId = par.usuarioId,
                displayName = par.nombre,
                isFriend = par.clave in amigosNorm,
                viaBluetooth = RutaLocalJuego.BLUETOOTH in rutasVisibles,
                viaWifi = RutaLocalJuego.WIFI in rutasVisibles,
                rssi = par.rssiBluetooth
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
            val yoNorm = normalizarIdJuego(miIdProveedor())
            val visibles = visiblePeers.map { normalizarIdJuego(it.userId) }.toHashSet()
            amigos.asSequence()
                .filter { normalizarIdJuego(it).isNotEmpty() && normalizarIdJuego(it) != yoNorm && normalizarIdJuego(it) !in visibles }
                .distinctBy(::normalizarIdJuego)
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
