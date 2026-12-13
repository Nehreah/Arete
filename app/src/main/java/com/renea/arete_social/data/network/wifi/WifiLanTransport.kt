package com.renea.arete_social.data.network.wifi

import android.annotation.SuppressLint
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Descubrimiento y transporte TCP en la LAN usando Android NSD/mDNS.
 * Solo funciona si los dispositivos pueden comunicarse en la misma red local; no atraviesa
 * redes distintas ni sustituye a BLE/Wi-Fi Direct. Los mensajes usan framing UTF-8 con longitud.
 * La aplicación integradora debe validar/autenticar y cifrar el payload antes de enviarlo.
 */
class WifiLanTransport(
    context: Context,
    private val peerId: String,
    private val onPeerFound: (WifiLanPeer) -> Unit,
    private val onPayload: (peer: WifiLanPeer, payload: ByteArray) -> Boolean,
    private val onState: (String) -> Unit = {},
    private val firmarHandshake: ((ByteArray) -> String)? = null,
    private val miClavePublica: (() -> String)? = null,
    private val verificarFirma: ((datos: ByteArray, firmaBase64: String, clavePublicaBase64: String) -> Boolean)? = null,
    // S-02: Validar que la clave pública del handshake coincida con el pin TOFU del peer.
    // Si devuelve null = peer desconocido (aceptar provisionalmente); false = conflicto TOFU (rechazar).
    private val validarClavePeer: ((peerId: String, clavePublicaBase64: String) -> Boolean?)? = null,
    private val onPeerLost: ((peerId: String) -> Unit)? = null,
    private val onFalloLocal: () -> Unit = {},
    private val anunciar: Boolean = true
) : AutoCloseable {
    data class WifiLanPeer(val id: String, val host: InetAddress, val port: Int)

    private val autenticacion = if (miClavePublica != null && firmarHandshake != null && verificarFirma != null) {
        AutenticacionWifiLan(peerId, miClavePublica, firmarHandshake, verificarFirma) { id, clave ->
            validarClavePeer?.invoke(id, clave)
        }
    } else null

    private val appContext = context.applicationContext
    private val nsd = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    @Volatile private var multicastLock: WifiManager.MulticastLock? = null
    private val running = AtomicBoolean(false)
    private val peers = ConcurrentHashMap<String, WifiLanPeer>()
    private val idPorServicio = ConcurrentHashMap<String, String>()
    @Volatile private var watchdog: java.util.concurrent.ScheduledExecutorService? = null

    private val colaResolucionNsd = java.util.concurrent.ConcurrentLinkedQueue<NsdServiceInfo>()
    private val resolviendoNsd = AtomicBoolean(false)

    private fun esDireccionLocal(a: InetAddress): Boolean {
        // H-08: Rechazar loopback para que otras aplicaciones locales del mismo terminal no inyecten frames
        if (a.isLoopbackAddress) return false
        if (a.isSiteLocalAddress || a.isLinkLocalAddress) return true
        val b = a.address ?: return false
        return b.size == 16 && (b[0].toInt() and 0xFE) == 0xFC
    }

    @Volatile private var server: ServerSocket? = null
    @Volatile private var registrationListener: NsdManager.RegistrationListener? = null
    @Volatile private var discoveryListener: NsdManager.DiscoveryListener? = null
    @Volatile private var portReadyLatch = java.util.concurrent.CountDownLatch(1)
    @Volatile private var peerExecutor: java.util.concurrent.ThreadPoolExecutor? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        portReadyLatch = java.util.concurrent.CountDownLatch(1)
        watchdog = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "antired-wifi-watchdog").apply { isDaemon = true }
        }
        peerExecutor = java.util.concurrent.ThreadPoolExecutor(
            4,
            16,
            60L,
            java.util.concurrent.TimeUnit.SECONDS,
            java.util.concurrent.ArrayBlockingQueue(32),
            { runnable -> Thread(runnable, "antired-wifi-peer").apply { isDaemon = true } },
            java.util.concurrent.ThreadPoolExecutor.AbortPolicy()
        )
        runCatching {
            multicastLock = wifiManager?.createMulticastLock("antired_multicast_lock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        Thread({ serve() }, "antired-wifi-server").start()
        // Registration starts after server has bound a port.
        Thread({
            val listo = portReadyLatch.await(3000, java.util.concurrent.TimeUnit.MILLISECONDS)
            val port = server?.localPort
            if (listo && port != null && running.get()) {
                if (anunciar) registerService(port)
                startDiscovery()
            } else if (running.get()) {
                onState("No se pudo iniciar el servidor TCP local")
                onFalloLocal()
            }
        }, "antired-nsd-start").start()
    }

    private fun serve() {
        try {
            val socketServer = ServerSocket()
            socketServer.reuseAddress = true
            socketServer.bind(InetSocketAddress(0))
            server = socketServer
            portReadyLatch.countDown()
            onState("Servidor LAN listo en puerto ${socketServer.localPort}")
            while (running.get()) {
                val socket = socketServer.accept()
                socket.soTimeout = IO_TIMEOUT_MS
                try {
                    val executor = peerExecutor
                    if (executor != null && !executor.isShutdown) {
                        executor.execute { handle(socket) }
                    } else {
                        runCatching { socket.close() }
                    }
                } catch (e: java.util.concurrent.RejectedExecutionException) {
                    Log.w(TAG, "Conexión TCP rechazada por saturación del servidor LAN: ${socket.inetAddress}")
                    runCatching { socket.close() }
                }
            }
        } catch (e: Exception) {
            portReadyLatch.countDown()
            if (running.get()) {
                Log.w(TAG, "Servidor LAN detenido: ${e.message}")
                onState("Error en servidor LAN: ${e.localizedMessage ?: "desconocido"}")
                onFalloLocal()
            }
        }
    }

    private fun registerService(port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = safeServiceName(peerId)
            serviceType = SERVICE_TYPE
            setPort(port)
            setAttribute("peer", peerId.take(120))
            setAttribute("protocol", if (autenticacion == null) "1" else "2")
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                onState("Servicio LAN anunciado")
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                onState("No se pudo anunciar el servicio LAN (código $errorCode)")
                if (running.get()) onFalloLocal()
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.w(TAG, "Error al retirar anuncio NSD: $errorCode")
            }
        }
        registrationListener = listener
        try { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
        catch (e: Exception) {
            onState("NSD no disponible: ${e.localizedMessage}")
            if (running.get()) onFalloLocal()
        }
    }

    @SuppressLint("NewApi")
    private fun startDiscovery() {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = onState("Buscando pares en la Wi-Fi local")
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!running.get() || serviceInfo.serviceType.trimEnd('.') != SERVICE_TYPE.trimEnd('.')) return
                colaResolucionNsd.add(serviceInfo)
                procesarColaResolucionNsd()
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val sName = serviceInfo.serviceName
                val id = idPorServicio.remove(sName)
                    ?: idPorServicio.entries.firstOrNull { it.key.trimEnd('.').equals(sName.trimEnd('.'), ignoreCase = true) }?.let {
                        idPorServicio.remove(it.key)
                        it.value
                    }
                    ?: peers.entries.firstOrNull { it.key == sName || it.value.id == sName }?.key
                    ?: sName
                peers.remove(id)
                cerrarSocket(id)
                onPeerLost?.invoke(id)
            }
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                onState("Falló el descubrimiento Wi-Fi (código $errorCode)")
                runCatching { nsd.stopServiceDiscovery(this) }
                if (running.get()) onFalloLocal()
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "No se pudo detener NSD: $errorCode")
            }
        }
        discoveryListener = listener
        try { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
        catch (e: Exception) {
            onState("No se pudo iniciar NSD: ${e.localizedMessage}")
            if (running.get()) onFalloLocal()
        }
    }

    private fun procesarColaResolucionNsd() {
        if (!running.get()) return
        if (!resolviendoNsd.compareAndSet(false, true)) return
        val siguiente = colaResolucionNsd.poll()
        if (siguiente == null) {
            resolviendoNsd.set(false)
            return
        }
        var timeoutResolve: java.util.concurrent.ScheduledFuture<*>? = null
        val finalizado = AtomicBoolean(false)
        try {
            timeoutResolve = watchdog?.schedule({
                if (finalizado.compareAndSet(false, true)) {
                    Log.w(TAG, "Timeout resolviendo NSD para ${siguiente.serviceName}; continuando cola")
                    resolviendoNsd.set(false)
                    procesarColaResolucionNsd()
                }
            }, 5, java.util.concurrent.TimeUnit.SECONDS)
            nsd.resolveService(siguiente, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    if (!finalizado.compareAndSet(false, true) || !running.get()) return
                    timeoutResolve?.cancel(false)
                    Log.d(TAG, "NSD resolve falló: $errorCode")
                    resolviendoNsd.set(false)
                    procesarColaResolucionNsd()
                }
                override fun onServiceResolved(info: NsdServiceInfo) {
                    if (!finalizado.compareAndSet(false, true) || !running.get()) return
                    timeoutResolve?.cancel(false)
                    val id = info.attributes["peer"]?.toString(Charsets.UTF_8) ?: info.serviceName
                    val host = info.host
                    if (host != null && id != peerId && info.port in 1..65535) {
                        idPorServicio[info.serviceName] = id
                        val oldPeer = peers[id]
                        val peer = WifiLanPeer(id, host, info.port)
                        peers[id] = peer
                        if (oldPeer != null && (oldPeer.host != host || oldPeer.port != info.port)) {
                            cerrarSocket(id)
                        }
                        onPeerFound(peer)
                    }
                    resolviendoNsd.set(false)
                    procesarColaResolucionNsd()
                }
            })
        } catch (e: Exception) {
            if (!finalizado.compareAndSet(false, true) || !running.get()) return
            timeoutResolve?.cancel(false)
            Log.d(TAG, "No se pudo resolver NSD: ${e.message}")
            resolviendoNsd.set(false)
            procesarColaResolucionNsd()
        }
    }

    private fun handle(socket: Socket) {
        socket.use { s ->
            // M-01: Rechazar conexiones desde direcciones no locales (WAN/datos móviles)
            if (!esDireccionLocal(s.inetAddress)) {
                Log.w(TAG, "Rechazada conexión LAN desde dirección no local: ${s.inetAddress}")
                return
            }
            // M-01: Watchdog por inactividad entre frames (15s en control; 120s en stream rápido en vivo)
            val watchdogRef = java.util.concurrent.atomic.AtomicReference<java.util.concurrent.ScheduledFuture<*>?>(null)
            fun reprogramarWatchdogInactividad(timeoutSec: Long = 15L) {
                watchdogRef.getAndSet(
                    watchdog?.schedule({ runCatching { s.close() } }, timeoutSec, java.util.concurrent.TimeUnit.SECONDS)
                )?.cancel(false)
            }
            reprogramarWatchdogInactividad(15L)
            try {
                s.soTimeout = IO_TIMEOUT_MS
                val input = DataInputStream(BufferedInputStream(s.getInputStream()))
                val output = DataOutputStream(BufferedOutputStream(s.getOutputStream()))
                var parAutenticado: AutenticacionWifiLan.Par? = null
                while (running.get() && !s.isClosed) {
                    reprogramarWatchdogInactividad(15L)
                    val primerToken = try {
                        input.readUTF()
                    } catch (e: java.io.EOFException) {
                        break
                    }
                    if (primerToken == AutenticacionWifiLan.SALUDO) {
                        if (parAutenticado != null || autenticacion == null) break
                        parAutenticado = autenticacion.aceptar(input, output)
                        continue
                    }
                    if (autenticacion != null && parAutenticado == null) break
                    if (primerToken == "__PING__") {
                        output.writeBoolean(true)
                        output.flush()
                        break
                    }
                    if (primerToken == "__FAST_STREAM__") {
                        manejarStreamRapido(s, input, output, parAutenticado, ::reprogramarWatchdogInactividad)
                        break
                    }
                    val remoteId = primerToken
                    if (remoteId.isBlank() || remoteId.length > 132 || remoteId == peerId) break

                    val timestamp = input.readLong()
                    val pubKey = input.readUTF()
                    if (pubKey.length > 1024) break
                    val sig = input.readUTF()
                    if (sig.length > 512) break
                    val remoteServerPort = input.readInt()
                    if (parAutenticado != null && parAutenticado != AutenticacionWifiLan.Par(remoteId, remoteServerPort, pubKey)) break

                    val ahora = System.currentTimeMillis()
                    if (kotlin.math.abs(ahora - timestamp) > 300_000L) {
                        Log.w(TAG, "Rechazado frame LAN de $remoteId: timestamp expirado o desfasado")
                        break
                    }

                    // M-01: Handshake fail-closed. Exigir firma y clave pública obligatorias si verificarFirma está configurado
                    if (verificarFirma != null) {
                        if (pubKey.isBlank() || sig.isBlank()) {
                            Log.w(TAG, "Rechazado frame LAN de $remoteId: handshake sin firma o clave")
                            break
                        }
                        val datos = "$remoteId|$timestamp".toByteArray(Charsets.UTF_8)
                        if (!verificarFirma.invoke(datos, sig, pubKey)) {
                            Log.w(TAG, "Rechazado frame LAN de $remoteId: firma criptográfica inválida")
                            break
                        }
                    }

                    // S-02: TOFU — verificar que la clave pública del peer no difiere de la pinada.
                    if (validarClavePeer != null && pubKey.isNotBlank()) {
                        val valido = validarClavePeer.invoke(remoteId, pubKey)
                        if (valido == false) {
                            Log.w(TAG, "Rechazado frame LAN de $remoteId: clave pública no coincide con pin TOFU guardado")
                            break
                        }
                    }

                    val length = input.readInt()
                    if (length !in 1..MAX_FRAME_BYTES) break
                    val payload = ByteArray(length)
                    input.readFully(payload)
                    val peerPort = if (remoteServerPort in 1..65535) remoteServerPort else s.port
                    val peer = WifiLanPeer(remoteId, s.inetAddress, peerPort)
                    if (remoteServerPort in 1..65535) {
                        if (peers.putIfAbsent(remoteId, peer) == null) {
                            onPeerFound(peer)
                        }
                    }
                    output.writeBoolean(onPayload(peer, payload))
                    output.flush()
                }
            } catch (e: Exception) { Log.d(TAG, "Frame LAN rechazado/cortado: ${e.message}") }
            finally { watchdogRef.getAndSet(null)?.cancel(false) }
        }
    }

    /**
     * Canal TCP persistente de baja latencia para tiempo real: valida el handshake criptográfico
     * y TOFU UNA sola vez al abrir el stream y luego ingiere tramas `[len][payload]` sin ACK bloqueante.
     */
    private fun manejarStreamRapido(
        s: Socket,
        input: DataInputStream,
        output: DataOutputStream,
        parAutenticado: AutenticacionWifiLan.Par?,
        reprogramarWatchdog: (Long) -> Unit
    ) {
        val remoteId = input.readUTF()
        if (remoteId.isBlank() || remoteId.length > 132 || remoteId == peerId) return
        val timestamp = input.readLong()
        val pubKey = input.readUTF()
        if (pubKey.length > 1024) return
        val sig = input.readUTF()
        if (sig.length > 512) return
        val remoteServerPort = input.readInt()
        if (parAutenticado != null && parAutenticado != AutenticacionWifiLan.Par(remoteId, remoteServerPort, pubKey)) return

        val ahora = System.currentTimeMillis()
        if (kotlin.math.abs(ahora - timestamp) > 300_000L) return
        if (verificarFirma != null) {
            if (pubKey.isBlank() || sig.isBlank()) return
            val datos = "$remoteId|$timestamp".toByteArray(Charsets.UTF_8)
            if (!verificarFirma.invoke(datos, sig, pubKey)) return
        }
        if (validarClavePeer != null && pubKey.isNotBlank()) {
            if (validarClavePeer.invoke(remoteId, pubKey) == false) return
        }

        val peerPort = if (remoteServerPort in 1..65535) remoteServerPort else s.port
        val peer = WifiLanPeer(remoteId, s.inetAddress, peerPort)
        if (remoteServerPort in 1..65535 && peers.putIfAbsent(remoteId, peer) == null) {
            onPeerFound(peer)
        }
        s.tcpNoDelay = true
        s.soTimeout = FAST_STREAM_IDLE_MS
        output.writeBoolean(true)
        output.flush()

        while (running.get() && !s.isClosed) {
            reprogramarWatchdog(FAST_STREAM_IDLE_SEC)
            val length = try {
                input.readInt()
            } catch (_: java.io.EOFException) {
                break
            }
            if (length !in 1..MAX_FRAME_BYTES) break
            val payload = ByteArray(length)
            input.readFully(payload)
            if (!onPayload(peer, payload)) break
        }
    }

    private val socketsPersistentes = ConcurrentHashMap<String, Socket>()
    private val socketLocks = ConcurrentHashMap<String, Mutex>()
    private val fastSocketsPersistentes = ConcurrentHashMap<String, Socket>()
    private val fastOutputsPersistentes = ConcurrentHashMap<String, DataOutputStream>()
    private val fastSocketLocks = ConcurrentHashMap<String, Mutex>()
    private val fastUnsupportedPeersUntil = ConcurrentHashMap<String, Long>()
    @Volatile private var cacheHandshakeTs: Long = 0L
    @Volatile private var cacheHandshakePub: String = ""
    @Volatile private var cacheHandshakeSig: String = ""

    suspend fun send(peer: WifiLanPeer, payload: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        if (payload.isEmpty() || payload.size > MAX_FRAME_BYTES) return@withContext Result.failure(IllegalArgumentException("El mensaje debe tener entre 1 y $MAX_FRAME_BYTES bytes"))
        val lock = socketLocks.computeIfAbsent(peer.id) { Mutex() }
        lock.withLock {
            runCatching {
                val socket = obtenerOrearSocket(peer)
                try {
                    enviarFrame(socket, payload)
                } catch (e: Exception) {
                    // Si el socket persistente falló (por ejemplo, desconexión remota), descartar y reintentar con uno nuevo
                    cerrarSocket(peer.id)
                    val socketNuevo = obtenerOrearSocket(peer, forzarNuevo = true)
                    enviarFrame(socketNuevo, payload)
                }
            }
        }
    }

    private fun obtenerOrearSocket(peer: WifiLanPeer, forzarNuevo: Boolean = false): Socket {
        if (!forzarNuevo) {
            val existente = socketsPersistentes[peer.id]
            if (existente != null && existente.isConnected && !existente.isClosed) {
                return existente
            }
        }
        cerrarSocket(peer.id)
        val nuevo = Socket().apply {
            connect(InetSocketAddress(peer.host, peer.port), CONNECT_TIMEOUT_MS)
            soTimeout = IO_TIMEOUT_MS
            keepAlive = true
            tcpNoDelay = true
        }
        try {
            autenticacion?.conectar(
                DataInputStream(BufferedInputStream(nuevo.getInputStream())),
                DataOutputStream(BufferedOutputStream(nuevo.getOutputStream())),
                peer.id, server?.localPort ?: 0
            )
            socketsPersistentes[peer.id] = nuevo
            return nuevo
        } catch (e: Exception) {
            runCatching { nuevo.close() }
            throw e
        }
    }

    private fun enviarFrame(socket: Socket, payload: ByteArray) {
        val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
        val input = DataInputStream(BufferedInputStream(socket.getInputStream()))

        val ahora = System.currentTimeMillis()
        val timestamp: Long
        val pub: String
        val sig: String
        if (ahora - cacheHandshakeTs < 10_000L && cacheHandshakeSig.isNotBlank()) {
            timestamp = cacheHandshakeTs
            pub = cacheHandshakePub
            sig = cacheHandshakeSig
        } else {
            timestamp = ahora
            pub = miClavePublica?.invoke() ?: ""
            val datos = "$peerId|$timestamp".toByteArray(Charsets.UTF_8)
            sig = firmarHandshake?.invoke(datos) ?: ""
            if (sig.isNotBlank()) {
                cacheHandshakeTs = timestamp
                cacheHandshakePub = pub
                cacheHandshakeSig = sig
            }
        }

        val sPort = server?.localPort ?: 0
        out.writeUTF(peerId)
        out.writeLong(timestamp)
        out.writeUTF(pub)
        out.writeUTF(sig)
        out.writeInt(sPort)
        out.writeInt(payload.size)
        out.write(payload)
        out.flush()
        check(input.readBoolean()) { "El par no confirmó recepción" }
    }

    /**
     * Envío rápido sin ACK bloqueante por paquete para tráfico en tiempo real (juegos).
     * Hace handshake una vez por stream y cae automáticamente a [send] si el par no lo soporta.
     */
    suspend fun sendFast(peer: WifiLanPeer, payload: ByteArray): Result<Unit> = withContext(Dispatchers.IO) {
        if (payload.isEmpty() || payload.size > MAX_FRAME_BYTES) {
            return@withContext Result.failure(IllegalArgumentException("El mensaje debe tener entre 1 y $MAX_FRAME_BYTES bytes"))
        }
        val until = fastUnsupportedPeersUntil[peer.id]
        if (until != null) {
            if (System.currentTimeMillis() < until) {
                return@withContext send(peer, payload)
            }
            fastUnsupportedPeersUntil.remove(peer.id)
        }
        val lock = fastSocketLocks.computeIfAbsent(peer.id) { Mutex() }
        val resFast = lock.withLock {
            runCatching {
                val out = obtenerOCrearFastStream(peer)
                try {
                    out.writeInt(payload.size)
                    out.write(payload)
                    out.flush()
                } catch (e: Exception) {
                    cerrarFastSocket(peer.id)
                    val nuevoOut = obtenerOCrearFastStream(peer)
                    nuevoOut.writeInt(payload.size)
                    nuevoOut.write(payload)
                    nuevoOut.flush()
                }
            }
        }
        if (resFast.isSuccess) return@withContext resFast
        if (resFast.exceptionOrNull() is IllegalStateException) {
            fastUnsupportedPeersUntil[peer.id] = System.currentTimeMillis() + FAST_UNSUPPORTED_COOLDOWN_MS
        }
        send(peer, payload)
    }

    private fun obtenerOCrearFastStream(peer: WifiLanPeer): DataOutputStream {
        val existenteSock = fastSocketsPersistentes[peer.id]
        val existenteOut = fastOutputsPersistentes[peer.id]
        if (existenteSock != null && existenteOut != null && existenteSock.isConnected && !existenteSock.isClosed) {
            return existenteOut
        }
        cerrarFastSocket(peer.id)
        val nuevo = Socket().apply {
            connect(InetSocketAddress(peer.host, peer.port), CONNECT_TIMEOUT_MS)
            soTimeout = IO_TIMEOUT_MS
            keepAlive = true
            tcpNoDelay = true
        }
        return try {
            val out = DataOutputStream(BufferedOutputStream(nuevo.getOutputStream()))
            val input = DataInputStream(BufferedInputStream(nuevo.getInputStream()))
            autenticacion?.conectar(input, out, peer.id, server?.localPort ?: 0)
            val timestamp = System.currentTimeMillis()
            val pub = miClavePublica?.invoke() ?: ""
            val datos = "$peerId|$timestamp".toByteArray(Charsets.UTF_8)
            val sig = firmarHandshake?.invoke(datos) ?: ""
            val sPort = server?.localPort ?: 0
            out.writeUTF("__FAST_STREAM__")
            out.writeUTF(peerId)
            out.writeLong(timestamp)
            out.writeUTF(pub)
            out.writeUTF(sig)
            out.writeInt(sPort)
            out.flush()
            check(input.readBoolean()) { "El par rechazó stream rápido" }
            nuevo.soTimeout = 0
            fastSocketsPersistentes[peer.id] = nuevo
            fastOutputsPersistentes[peer.id] = out
            out
        } catch (e: Exception) {
            runCatching { nuevo.close() }
            throw e
        }
    }

    private fun cerrarFastSocket(peerId: String) {
        fastOutputsPersistentes.remove(peerId)
        fastSocketsPersistentes.remove(peerId)?.let { runCatching { it.close() } }
    }

    private fun cerrarSocket(peerId: String) {
        socketsPersistentes.remove(peerId)?.let { runCatching { it.close() } }
        cerrarFastSocket(peerId)
    }

    suspend fun ping(peer: WifiLanPeer): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(peer.host, peer.port), 1500)
                socket.soTimeout = 1500
                val out = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                autenticacion?.conectar(input, out, peer.id, server?.localPort ?: 0)
                out.writeUTF("__PING__")
                out.flush()
                check(input.readBoolean())
            }
        }.isSuccess
    }

    override fun close() {
        if (!running.compareAndSet(true, false)) return
        runCatching { discoveryListener?.let { nsd.stopServiceDiscovery(it) } }
        runCatching { registrationListener?.let { nsd.unregisterService(it) } }
        runCatching { server?.close() }
        runCatching {
            socketsPersistentes.values.forEach { runCatching { it.close() } }
            socketsPersistentes.clear()
            socketLocks.clear()
            fastSocketsPersistentes.values.forEach { runCatching { it.close() } }
            fastSocketsPersistentes.clear()
            fastOutputsPersistentes.clear()
            fastSocketLocks.clear()
            fastUnsupportedPeersUntil.clear()
        }
        runCatching { peerExecutor?.shutdownNow() }
        runCatching { watchdog?.shutdownNow() }
        peerExecutor = null
        watchdog = null
        colaResolucionNsd.clear()
        resolviendoNsd.set(false)
        idPorServicio.clear()
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
        multicastLock = null
        discoveryListener = null
        registrationListener = null
        server = null
        peers.clear()
    }

    private fun safeServiceName(value: String): String = "AntiRed-${value.filter { it.isLetterOrDigit() || it == '-' }.take(40)}"

    companion object {
        private const val TAG = "AntiRedWifiLAN"
        private const val SERVICE_TYPE = "_antired._tcp."
        private const val MAX_FRAME_BYTES = 1024 * 1024
        private const val CONNECT_TIMEOUT_MS = 5_000
        private const val IO_TIMEOUT_MS = 10_000
        private const val FAST_STREAM_IDLE_MS = 120_000
        private const val FAST_STREAM_IDLE_SEC = 120L
        private const val FAST_UNSUPPORTED_COOLDOWN_MS = 30_000L
    }
}
