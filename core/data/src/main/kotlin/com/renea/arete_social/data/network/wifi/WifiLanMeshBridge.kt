package com.renea.arete_social.data.network.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

/** Puente entre NSD/TCP local y el enrutador mesh existente. */
class WifiLanMeshBridge(
    context: Context,
    private val peerIdProvider: () -> String?,
    private val router: MessageRouter,
    private val onState: (String) -> Unit = {},
    private val firmarHandshake: (ByteArray) -> String,
    private val miClavePublica: () -> String,
    private val verificarFirma: (datos: ByteArray, firmaBase64: String, clavePublicaBase64: String) -> Boolean,
    // S-02: TOFU — compara la clave pública del handshake con el pin almacenado del peer.
    private val validarClavePeer: ((peerId: String, clavePublicaBase64: String) -> Boolean?)? = null,
    private val puedeAnunciar: () -> Boolean = { true },
    private val visibilidadFlujo: StateFlow<com.renea.arete_social.domain.model.Visibilidad>? = null
) : AutoCloseable {
    data class PeerLanInfo(
        val peer: WifiLanTransport.WifiLanPeer,
        @Volatile var lastSeen: Long
    )

    private val appContext = context.applicationContext
    private val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val flows = ConcurrentHashMap<String, MutableSharedFlow<PaqueteMesh>>()
    private val peers = ConcurrentHashMap<String, PeerLanInfo>()
    private val consecutiveSendFailures = ConcurrentHashMap<String, Int>()
    private val inboundChannel = Channel<Triple<PaqueteMesh, String, Long>>(capacity = 512)
    private var inboundJob: Job? = null
    private val _dispositivos = MutableStateFlow<List<Dispositivo>>(emptyList())
    val dispositivos: StateFlow<List<Dispositivo>> = _dispositivos.asStateFlow()
    @Volatile private var transport: WifiLanTransport? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var watchdogJob: Job? = null
    private var reinicioJob: Job? = null
    private var revisionRedJob: Job? = null
    private val despertarWatchdog = Channel<Unit>(Channel.CONFLATED)
    private var redesDelTransporte: Map<Network, DireccionesRedWifi>? = null
    @Volatile private var generacion = 0L
    private var anunciado = false

    private data class DireccionesRedWifi(val interfaz: String?, val prefijos: Set<Pair<InetAddress, Int>>)

    private fun redesWifi(): Map<Network, DireccionesRedWifi>? {
        val gestor = cm ?: return null
        return runCatching {
            gestor.allNetworks.mapNotNull { red ->
                val capacidades = gestor.getNetworkCapabilities(red)
                if (capacidades?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return@mapNotNull null
                val enlaces = gestor.getLinkProperties(red)
                val prefijos = enlaces?.linkAddresses.orEmpty()
                    .mapTo(mutableSetOf()) { it.address to it.prefixLength }
                red to DireccionesRedWifi(enlaces?.interfaceName, prefijos)
            }.toMap()
        }.getOrNull()
    }

    private fun estaEnWifi(): Boolean {
        val allNets = cm?.allNetworks.orEmpty()
        if (allNets.any { net ->
            cm?.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }) return true
        return runCatching {
            java.net.NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty().any { ni ->
                val name = ni.name.lowercase()
                val esInterfazWifi = name.startsWith("wlan") || name.startsWith("ap") ||
                    name.startsWith("swlan") || name.startsWith("softap") || name.startsWith("p2p")
                esInterfazWifi && ni.isUp && !ni.isLoopback &&
                    ni.inetAddresses.asSequence().any { !it.isLoopbackAddress }
            }
        }.getOrDefault(false)
    }

    private fun actualizarDispositivos() {
        val ahora = System.currentTimeMillis()
        _dispositivos.value = peers.values
            .filter { ahora - it.lastSeen <= 25_000L }
            .map { p ->
                Dispositivo(
                    id = p.peer.id,
                    nombre = "Aréte (${p.peer.id.take(8)})",
                    señal = null,
                    ultimaConexion = p.lastSeen,
                    usuarioId = p.peer.id,
                    distanciaMetros = null,
                    macAddress = null,
                    detectadoPorLan = true
                )
            }
    }

    @Synchronized fun start() {
        if (transport != null) return
        val id = peerIdProvider()?.takeIf { it.isNotBlank() }
        if (id == null) { onState("Wi-Fi local: esperando identidad de usuario"); return }
        if (inboundJob?.isActive != true) {
            inboundJob = scope.launch {
                for ((packet, origin, vigente) in inboundChannel) {
                    if (vigente == generacion) runCatching { router.enrutar(packet, origin) }
                }
            }
        }

        // Android puede anunciar la misma red varias veces al empezar a observarla.
        try {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = revisarRedWifi(this)
                override fun onLost(network: Network) = revisarRedWifi(this)
                override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = revisarRedWifi(this)
            }
            networkCallback = cb
            cm?.registerNetworkCallback(request, cb)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo registrar el observador Wi-Fi (${e.javaClass.simpleName})")
        }

        crearTransporte(id)
        visibilidadFlujo?.let { flujo ->
            scope.launch {
                flujo.collect { despertarWatchdog.trySend(Unit) }
            }
        }

        // Watchdog dirigido por eventos/fechas límite: verifica alcance Wi-Fi y hace ping a peers inactivos.
        watchdogJob = scope.launch {
            var proximaRevisionNsd: Long? = null
            while (isActive) {
                synchronized(this@WifiLanMeshBridge) {
                    if (anunciado != puedeAnunciar()) programarReinicio(generacion, 0L)
                }
                if (!estaEnWifi()) {
                    peers.entries.map { it.key to it.value }.forEach { (id, info) -> remove(id, info) }
                    actualizarDispositivos()
                    // Respaldo lento por si el callback de red no está disponible en este dispositivo.
                    withTimeoutOrNull(REDISPONIBLE_REINTENTO_MS) { despertarWatchdog.receive() }
                    continue
                }
                val actual = transport
                val ahora = System.currentTimeMillis()
                if (proximaRevisionNsd?.let { ahora >= it } == true) {
                    actual?.comprobarCandidatosNsd()
                    proximaRevisionNsd = null
                }
                for ((peerId, peerInfo) in peers.entries.map { it.key to it.value }) {
                    val ultimaActividad = peerInfo.lastSeen
                    if (ahora - ultimaActividad > PING_INACTIVO_MS) {
                        if (actual != null) {
                            val responde = actual.ping(peerInfo.peer)
                            synchronized(this@WifiLanMeshBridge) {
                                if (transport === actual && peers[peerId] === peerInfo &&
                                    peerInfo.lastSeen == ultimaActividad
                                ) {
                                    if (responde) peerInfo.lastSeen = System.currentTimeMillis()
                                    else remove(peerId, peerInfo)
                                }
                            }
                        } else if (ahora - peerInfo.lastSeen > VENTANA_PEER_MS) {
                            remove(peerId, peerInfo)
                        }
                    }
                }
                actualizarDispositivos()
                val ahoraFin = System.currentTimeMillis()
                proximaRevisionNsd = if (actual?.tieneCandidatosNsdPendientes() == true) {
                    proximaRevisionNsd ?: (ahoraFin + REVISION_CANDIDATOS_NSD_MS)
                } else null
                var proximo = proximaRevisionNsd ?: Long.MAX_VALUE
                for (peerInfo in peers.values) {
                    val vence = if (actual != null) {
                        peerInfo.lastSeen + PING_INACTIVO_MS + 1L
                    } else {
                        peerInfo.lastSeen + VENTANA_PEER_MS + 1L
                    }
                    if (vence < proximo) proximo = vence
                }
                if (proximo == Long.MAX_VALUE) {
                    despertarWatchdog.receive()
                } else {
                    val espera = (proximo - ahoraFin).coerceAtLeast(1L)
                    withTimeoutOrNull(espera) { despertarWatchdog.receive() }
                }
            }
        }
    }

    private fun crearTransporte(id: String) {
        val vigente = ++generacion
        anunciado = puedeAnunciar()
        redesDelTransporte = redesWifi()
        val t = WifiLanTransport(
            context = appContext,
            peerId = id,
            onPeerFound = { peer ->
                synchronized(this) {
                    if (generacion == vigente && transport?.peerVigente(peer) == true) {
                        registrarRuta(peer)
                        onState("Teléfono cercano encontrado por Wi-Fi local")
                    }
                }
            },
            onPayload = recibir@{ peer, payload ->
                val flow = synchronized(this) {
                    if (generacion != vigente) return@recibir false
                    val info = peers[peer.id]
                    if (info == null) registrarRuta(peer) else info.lastSeen = System.currentTimeMillis()
                    flows.getValue(peer.id)
                }
                try {
                    val packet = json.decodeFromString<PaqueteMesh>(payload.toString(Charsets.UTF_8))
                    val encolado = inboundChannel.trySend(Triple(packet, "wifi:${peer.id}", vigente)).isSuccess
                    if (encolado) flow.tryEmit(packet)
                    encolado
                } catch (e: Exception) {
                    Log.w(TAG, "Paquete LAN inválido descartado (${e.javaClass.simpleName})")
                    false
                }
            },
            onState = onState,
            firmarHandshake = firmarHandshake,
            miClavePublica = miClavePublica,
            verificarFirma = verificarFirma,
            validarClavePeer = validarClavePeer,
            onPeerLost = { peer ->
                synchronized(this) {
                    if (generacion == vigente && peers[peer.id]?.peer == peer) remove(peer.id)
                }
            },
            onFalloLocal = { programarReinicio(vigente, 10_000L) },
            anunciar = anunciado,
            onCandidatosNsdPendientes = { despertarWatchdog.trySend(Unit) }
        )
        transport = t
        t.start()
        despertarWatchdog.trySend(Unit)
    }

    @Synchronized
    private fun revisarRedWifi(observador: ConnectivityManager.NetworkCallback) {
        if (networkCallback !== observador) return
        revisionRedJob?.cancel()
        revisionRedJob = scope.launch {
            delay(500L)
            synchronized(this@WifiLanMeshBridge) {
                if (networkCallback !== observador) return@synchronized
                val actuales = redesWifi() ?: return@synchronized
                if (actuales != redesDelTransporte) programarReinicio(generacion, 0L)
            }
        }
    }

    @Synchronized
    private fun programarReinicio(esperada: Long, esperaMs: Long) {
        if (generacion != esperada) return
        reinicioJob?.cancel()
        reinicioJob = scope.launch {
            delay(esperaMs)
            synchronized(this@WifiLanMeshBridge) {
                if (generacion != esperada) return@synchronized
                val id = peerIdProvider() ?: return@synchronized
                generacion++
                transport?.close()
                peers.keys.toList().forEach { remove(it) }
                crearTransporte(id)
            }
        }
    }

    private fun registrarRuta(peer: WifiLanTransport.WifiLanPeer) {
        val info = PeerLanInfo(peer, System.currentTimeMillis())
        peers[peer.id] = info
        despertarWatchdog.trySend(Unit)
        consecutiveSendFailures.remove(peer.id)
        actualizarDispositivos()
        val flow = flows.getOrPut(peer.id) { MutableSharedFlow(extraBufferCapacity = 128) }
        router.registrarPeer(LanPeerConnection(info, flow))
    }

    private suspend fun send(peerInfo: PeerLanInfo, packet: PaqueteMesh): Boolean {
        val peerId = peerInfo.peer.id
        val t = synchronized(this) {
            if (peers[peerId] !== peerInfo) return false
            transport ?: return false
        }
        val bytes = json.encodeToString(packet).toByteArray(Charsets.UTF_8)
        val res = if (ProtocoloCanalesMesh.esCanalJuegoMichi(packet.chatId)) {
            t.sendFast(peerInfo.peer, bytes)
        } else {
            t.send(peerInfo.peer, bytes)
        }
        return synchronized(this) {
            if (transport !== t || peers[peerId] !== peerInfo) return@synchronized false
            if (res.isSuccess) {
                peerInfo.lastSeen = System.currentTimeMillis()
                consecutiveSendFailures.remove(peerId)
            } else {
                val fails = (consecutiveSendFailures[peerId] ?: 0) + 1
                consecutiveSendFailures[peerId] = fails
                if (!estaEnWifi() || fails >= 3) {
                    Log.w(TAG, "Envío LAN falló $fails veces (${res.exceptionOrNull()?.javaClass?.simpleName}); retirando ruta")
                    remove(peerId, peerInfo)
                }
            }
            res.isSuccess
        }
    }

    @Synchronized
    private fun remove(peerId: String, esperada: PeerLanInfo? = null) {
        if (esperada != null && peers[peerId] !== esperada) return
        router.removerPeer("wifi:$peerId")
        peers.remove(peerId)?.let { info -> transport?.olvidarPeer(info.peer) }
        despertarWatchdog.trySend(Unit)
        consecutiveSendFailures.remove(peerId)
        flows.remove(peerId)
        actualizarDispositivos()
    }

    @Synchronized
    override fun close() {
        generacion++
        revisionRedJob?.cancel()
        revisionRedJob = null
        redesDelTransporte = null
        reinicioJob?.cancel()
        reinicioJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        inboundJob?.cancel()
        inboundJob = null
        while (inboundChannel.tryReceive().isSuccess) {}
        scope.coroutineContext.cancelChildren()
        runCatching { networkCallback?.let { cm?.unregisterNetworkCallback(it) } }
        networkCallback = null
        transport?.close()
        transport = null
        peers.keys.toList().forEach { remove(it) }
        flows.clear()
    }

    private inner class LanPeerConnection(
        private val info: PeerLanInfo,
        private val incoming: MutableSharedFlow<PaqueteMesh>
    ) : PeerConnection {
        override val dispositivo: Dispositivo
            get() {
                val peer = info.peer
                return Dispositivo(
                    id = "wifi:${peer.id}", nombre = "Aréte (${peer.id.take(8)})", señal = null,
                    ultimaConexion = info.lastSeen, usuarioId = peer.id,
                    distanciaMetros = null, macAddress = null
                )
            }
        @Volatile private var connected = true
        override suspend fun conectar(): Boolean { connected = peers[info.peer.id] === info; return connected }
        override suspend fun desconectar() { connected = false; remove(info.peer.id, info) }
        override suspend fun enviar(paquete: PaqueteMesh): Boolean = connected && send(info, paquete)
        override fun observarPaquetes(): Flow<PaqueteMesh> = incoming
        override fun estaConectado(): Boolean = connected && peers[info.peer.id] === info
    }

    companion object {
        private const val TAG = "AntiRedWifiMesh"
        private const val PING_INACTIVO_MS = 20_000L
        private const val VENTANA_PEER_MS = 25_000L
        private const val REVISION_CANDIDATOS_NSD_MS = 5_000L
        private const val REDISPONIBLE_REINTENTO_MS = 30_000L
    }
}
