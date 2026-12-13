package com.renea.arete_social.data.network.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.domain.model.Dispositivo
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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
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
    private val puedeAnunciar: () -> Boolean = { true }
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
    @Volatile private var generacion = 0L
    private var anunciado = false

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

        // Monitoreo de conectividad Wi-Fi: purgar peers si se sale de la red local
        try {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    synchronized(this@WifiLanMeshBridge) {
                        if (networkCallback === this && estaEnWifi()) programarReinicio(generacion, 500L)
                    }
                }

                override fun onLost(network: Network) {
                    synchronized(this@WifiLanMeshBridge) {
                        if (networkCallback === this) programarReinicio(generacion, 500L)
                    }
                }
            }
            networkCallback = cb
            cm?.registerNetworkCallback(request, cb)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo registrar NetworkCallback para Wi-Fi: ${e.message}")
        }

        crearTransporte(id)

        // Watchdog periódico: verifica alcance Wi-Fi y hace ping a peers inactivos.
        watchdogJob = scope.launch {
            while (isActive) {
                delay(5_000L)
                synchronized(this@WifiLanMeshBridge) {
                    if (anunciado != puedeAnunciar()) programarReinicio(generacion, 0L)
                }
                if (!estaEnWifi()) {
                    peers.keys.toList().forEach(::remove)
                    continue
                }
                transport?.comprobarCandidatosNsd()
                val ahora = System.currentTimeMillis()
                for ((peerId, peerInfo) in peers) {
                    if (ahora - peerInfo.lastSeen > 20_000L) {
                        if (transport?.ping(peerInfo.peer) == true) {
                            peerInfo.lastSeen = System.currentTimeMillis()
                        } else if (peers[peerId] === peerInfo) {
                            remove(peerId)
                        }
                    }
                }
                actualizarDispositivos()
            }
        }
    }

    private fun crearTransporte(id: String) {
        val vigente = ++generacion
        anunciado = puedeAnunciar()
        val t = WifiLanTransport(
            context = appContext,
            peerId = id,
            onPeerFound = par@{ peer ->
                if (generacion != vigente || transport?.peerVigente(peer) != true) return@par
                peers[peer.id] = PeerLanInfo(peer, System.currentTimeMillis())
                actualizarDispositivos()
                val flow = flows.getOrPut(peer.id) { MutableSharedFlow(extraBufferCapacity = 128) }
                val connection = LanPeerConnection(peer, flow, this)
                router.registrarPeer(connection)
                onState("Teléfono cercano encontrado por Wi-Fi local")
            },
            onPayload = recibir@{ peer, payload ->
                if (generacion != vigente) return@recibir false
                val info = peers[peer.id]
                if (info == null) {
                    peers[peer.id] = PeerLanInfo(peer, System.currentTimeMillis())
                    actualizarDispositivos()
                    val flow = flows.getOrPut(peer.id) { MutableSharedFlow(extraBufferCapacity = 128) }
                    val connection = LanPeerConnection(peer, flow, this)
                    router.registrarPeer(connection)
                } else {
                    info.lastSeen = System.currentTimeMillis()
                }
                try {
                    val packet = json.decodeFromString<PaqueteMesh>(payload.toString(Charsets.UTF_8))
                    val encolado = inboundChannel.trySend(Triple(packet, "wifi:${peer.id}", vigente)).isSuccess
                    if (encolado) flows.getOrPut(peer.id) { MutableSharedFlow(extraBufferCapacity = 128) }.tryEmit(packet)
                    encolado
                } catch (e: Exception) {
                    Log.w(TAG, "Paquete LAN inválido descartado", e)
                    false
                }
            },
            onState = onState,
            firmarHandshake = firmarHandshake,
            miClavePublica = miClavePublica,
            verificarFirma = verificarFirma,
            validarClavePeer = validarClavePeer,
            onPeerLost = { peer ->
                if (generacion == vigente && peers[peer.id]?.peer == peer) remove(peer.id)
            },
            onFalloLocal = { programarReinicio(vigente, 10_000L) },
            anunciar = anunciado
        )
        transport = t
        t.start()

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
                peers.keys.toList().forEach(::remove)
                crearTransporte(id)
            }
        }
    }

    private suspend fun send(peerId: String, packet: PaqueteMesh): Boolean {
        val peerInfo = peers[peerId] ?: return false
        val t = transport ?: return false
        val bytes = json.encodeToString(packet).toByteArray(Charsets.UTF_8)
        val esJuegoTiempoReal =
            packet.chatId == com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH ||
                packet.chatId == com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH
        val res = if (esJuegoTiempoReal) {
            t.sendFast(peerInfo.peer, bytes)
        } else {
            t.send(peerInfo.peer, bytes)
        }
        return if (res.isSuccess) {
            peerInfo.lastSeen = System.currentTimeMillis()
            consecutiveSendFailures.remove(peerId)
            true
        } else {
            val fails = (consecutiveSendFailures[peerId] ?: 0) + 1
            consecutiveSendFailures[peerId] = fails
            if (!estaEnWifi() || fails >= 3) {
                Log.w(TAG, "Envío LAN a $peerId falló $fails veces (${res.exceptionOrNull()?.message}): removiendo")
                remove(peerId)
            }
            false
        }
    }

    private fun remove(peerId: String) {
        router.removerPeer("wifi:$peerId")
        peers.remove(peerId)?.let { info -> transport?.olvidarPeer(info.peer) }
        consecutiveSendFailures.remove(peerId)
        flows.remove(peerId)
        actualizarDispositivos()
    }

    @Synchronized
    override fun close() {
        generacion++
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
        peers.keys.toList().forEach(::remove)
        flows.clear()
    }

    private inner class LanPeerConnection(
        private val peer: WifiLanTransport.WifiLanPeer,
        private val incoming: MutableSharedFlow<PaqueteMesh>,
        private val owner: WifiLanMeshBridge
    ) : PeerConnection {
        override val dispositivo: Dispositivo
            get() {
                val last = owner.peers[peer.id]?.lastSeen ?: System.currentTimeMillis()
                return Dispositivo(
                    id = "wifi:${peer.id}", nombre = "Aréte (${peer.id.take(8)})", señal = null,
                    ultimaConexion = last, usuarioId = peer.id,
                    distanciaMetros = null, macAddress = null
                )
            }
        @Volatile private var connected = true
        override suspend fun conectar(): Boolean { connected = peers.containsKey(peer.id); return connected }
        override suspend fun desconectar() { connected = false; owner.remove(peer.id) }
        override suspend fun enviar(paquete: PaqueteMesh): Boolean = connected && owner.send(peer.id, paquete)
        override fun observarPaquetes(): Flow<PaqueteMesh> = incoming
        override fun estaConectado(): Boolean = connected && peers.containsKey(peer.id)
    }

    companion object { private const val TAG = "AntiRedWifiMesh" }
}
