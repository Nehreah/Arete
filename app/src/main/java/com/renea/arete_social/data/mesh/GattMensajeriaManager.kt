package com.renea.arete_social.data.mesh

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.proximity.DetectorProximidad
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "GattManager"

val ANTIRED_GATT_SERVICE_UUID: UUID = UUID.fromString("0000FED3-0000-1000-8000-00805F9B34FB")
val ANTIRED_GATT_MSG_UUID: UUID     = UUID.fromString("0000FED4-0000-1000-8000-00805F9B34FB")
val ANTIRED_GATT_LOC_UUID: UUID     = UUID.fromString("0000FED5-0000-1000-8000-00805F9B34FB")
val ANTIRED_GATT_ESTADO_UUID: UUID  = UUID.fromString("0000FED6-0000-1000-8000-00805F9B34FB")
val ANTIRED_CCCD_UUID: UUID         = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

/**
 * Mensajería offline vía BLE GATT (sin Bluetooth clásico, sin pairing, sin internet).
 *
 * **Servidor**: característica escribible; los fragmentos entrantes se ensamblan con [GattFramer]
 * y se entregan al [MessageRouter]. **Cliente**: una conexión por peer descubierto.
 *
 * ## Correcciones v2
 * - `iniciar()` es idempotente (se llamaba desde ContenedorApp y de nuevo desde MapaScreen; cada
 *   llamada abría otro colector de descubrimiento).
 * - Envío SERIALIZADO por peer: un único consumidor por cliente escribe un fragmento y espera su
 *   `onCharacteristicWrite` antes del siguiente. Antes el flag `escribiendo` no se volvía a activar
 *   tras un ACK, `encolar()` podía lanzar un segundo escritor concurrente y Android (una operación
 *   GATT a la vez) rechazaba escrituras; además los fragmentos NO_RESPONSE también disparan
 *   `onCharacteristicWrite` y desbloqueaban la cola a mitad de un paquete.
 * - Reconexión con retroceso exponencial y límite de fallos (antes: cada 3 s para siempre).
 * - Límite de conexiones salientes simultáneas (Android admite ~7 en total).
 * - `detener()` cierra de verdad las conexiones GATT (antes solo vaciaba el mapa).
 * - Reacciona a Bluetooth apagado/encendido: cierra y reabre el servidor GATT.
 * - El servidor rechaza escrituras preparadas/desplazadas y tramas desproporcionadas.
 * - Característica ANTIRED_GATT_LOC_UUID para intercambiar ubicación GPS sin depender de Internet.
 */
@SuppressLint("MissingPermission")
class GattMensajeriaManager(
    private val context: Context,
    private val bluetoothAdapter: BluetoothAdapter,
    private val detectorProximidad: DetectorProximidad,
    private val messageRouter: MessageRouter,
    private val ubicacionPropiaProveedor: () -> com.renea.arete_social.domain.model.Ubicacion? = { null },
    private val onUbicacionPeerRecibida: (mac: String, usuarioId: String?, com.renea.arete_social.domain.model.Ubicacion) -> Unit = { _, _, _ -> },
    private val esPeerAutorizadoParaUbicacion: (mac: String) -> Boolean = { false },
    private val puedeCompartirEstadoPublico: () -> Boolean = { true },
    private val onEstadoPeerRecibido: (mac: String, usuarioId: String?, estado: String?, vence: Long?) -> Unit = { _, _, _, _ -> },
    private val usuarioIdProveedor: () -> String? = { null },
    private val dispositivoBtProveedor: ((mac: String) -> BluetoothDevice?)? = null,
    private val onPeerConectado: ((usuarioId: String?, mac: String) -> Unit)? = null,
    private val onPresenciaVerificada: ((usuarioId: String, dispositivo: BluetoothDevice) -> Unit)? = null,
    private val permiteConexionSaliente: (String) -> Boolean = { true }
) {
    private val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private var managerJob = SupervisorJob()
    private var scope = CoroutineScope(Dispatchers.IO + managerJob)
    private val json      = Json { ignoreUnknownKeys = true }
    private val iniciado  = AtomicBoolean(false)

    private var gattServer: BluetoothGattServer? = null
    private var caracteristicaMensajesServidor: BluetoothGattCharacteristic? = null
    private val servidoresPeers = ConcurrentHashMap<String, PeerConnection>()
    private val centralesSuscritas = ConcurrentHashMap<String, BluetoothDevice>()
    private val generacionServidor = java.util.concurrent.atomic.AtomicLong()
    private val mtuPorCentral = ConcurrentHashMap<String, Int>()
    private val notifAck = ConcurrentHashMap<String, CompletableDeferred<Int>>()
    private val notifMutex = ConcurrentHashMap<String, Mutex>()
    private val ultimoLiveStateServidor = ConcurrentHashMap<String, String>()
    private data class SesionServidorGatt(val generacion: Long, val usuarioId: String)
    private val sesionesServidorAutenticadas = ConcurrentHashMap<String, SesionServidorGatt>()
    private val sesionesServidorPendientes = ConcurrentHashMap<String, AutenticacionSesionGatt.SesionPendienteServidor>()
    private val authInboundChannel = Channel<Triple<PaqueteMesh, BluetoothDevice, Long>>(capacity = 64)
    private var jobAuthInbound: Job? = null
    private val authSesionGatt: AutenticacionSesionGatt? by lazy {
        val router = messageRouter as? MessageRouterMesh ?: return@lazy null
        AutenticacionSesionGatt(
            clavePublica = { router.miClavePublicaEcdsa() },
            firmar = { router.firmarDatosSesionGatt(it) },
            verificar = { datos, firma, clave -> router.verificarFirmaSesionGatt(datos, firma, clave) },
            validarPin = { id, clave -> router.validarPinSesionGatt(id, clave) },
            coincidenIds = { a, b -> router.coincidenIdsPublic(a, b) }
        )
    }
    private val inboundChannel = Channel<Pair<PaqueteMesh, String?>>(capacity = 1024)
    private var jobInbound: Job? = null
    private var jobConector: Job? = null
    @Volatile var onModoTiempoRealCambiado: ((Boolean) -> Unit)? = null

    private fun esJuegoLiveState(p: PaqueteMesh): Boolean =
        p.chatId == com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH &&
            p.contenido.contains("|LS|")

    private fun esJuegoLiveTurn(p: PaqueteMesh): Boolean =
        p.chatId == com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH &&
            p.contenido.contains("|LT|")

    internal fun encolarEntrante(paquete: PaqueteMesh, origenMac: String): Boolean {
        if (!iniciado.get() || jobInbound?.isActive != true) return false
        val encolado = inboundChannel.trySend(paquete to origenMac).isSuccess
        if (!encolado) Log.w(TAG, "Cola de entrada GATT llena (capacidad 1024)")
        return encolado
    }

    private fun encolarAuthServidor(paquete: PaqueteMesh, device: BluetoothDevice, generacion: Long): Boolean {
        if (!iniciado.get() || jobAuthInbound?.isActive != true) return false
        return authInboundChannel.trySend(Triple(paquete, device, generacion)).isSuccess
    }

    private suspend fun procesarAuthServidor(paquete: PaqueteMesh, device: BluetoothDevice, generacion: Long) {
        if (generacion != generacionServidor.get()) return
        val auth = authSesionGatt ?: return
        val router = messageRouter as? MessageRouterMesh ?: return
        val miId = usuarioIdProveedor() ?: return
        val mac = device.address
        if (!centralesSuscritas.containsKey(mac)) return

        if (auth.esHello(paquete.contenido)) {
            val (pendiente, challengeJson) = auth.procesarHelloServidor(mac, miId, paquete.contenido) ?: return
            sesionesServidorPendientes[mac] = pendiente
            val pktChallenge = PaqueteMesh(
                id = "gauth-${UUID.randomUUID()}",
                chatId = com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_GATT_AUTH,
                remitenteId = miId,
                destinatarioId = pendiente.idCliente,
                contenido = challengeJson,
                ttl = 1
            )
            enviarNotificacionAlCliente(device, pktChallenge)
        } else {
            val pendiente = sesionesServidorPendientes.remove(mac) ?: return
            val par = auth.procesarResponseServidor(pendiente, miId, paquete.contenido) ?: return
            if (!router.registrarSesionGattAutenticada(mac, par.idCliente, par.claveCliente)) return
            sesionesServidorAutenticadas[mac] = SesionServidorGatt(generacion, par.idCliente)
            val pktOk = PaqueteMesh(
                id = "gauth-${UUID.randomUUID()}",
                chatId = com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_GATT_AUTH,
                remitenteId = miId,
                destinatarioId = par.idCliente,
                contenido = par.okJson,
                ttl = 1
            )
            enviarNotificacionAlCliente(device, pktOk)
            registrarClienteComoPeer(device, par.idCliente)
            if (par.visible) onPresenciaVerificada?.invoke(par.idCliente, device)
        }
    }

    private fun tienePermisoConnect(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    // ── Ciclo de vida ────────────────────────────────────────────────────────

    /** Idempotente. Reanuda servidor, conector y colas si permisos o Bluetooth cambiaron después. */
    fun iniciar() {
        val primerInicio = iniciado.compareAndSet(false, true)
        if (!managerJob.isActive) {
            managerJob = SupervisorJob()
            scope = CoroutineScope(Dispatchers.IO + managerJob)
        }
        asegurarTrabajosActivos()
        if (primerInicio) {
            ContextCompat.registerReceiver(
                context,
                receptorBluetooth,
                IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
                ContextCompat.RECEIVER_EXPORTED
            )
        }
        iniciarServidor()
        iniciarConector()
    }

    private fun asegurarTrabajosActivos() {
        if (jobAuthInbound?.isActive != true) {
            jobAuthInbound = scope.launch {
                for ((pkt, device, gen) in authInboundChannel) {
                    runCatching { procesarAuthServidor(pkt, device, gen) }
                }
            }
        }
        if (jobInbound?.isActive != true) {
            jobInbound = scope.launch {
                for ((pkt, mac) in inboundChannel) {
                    runCatching {
                        val router = messageRouter as? MessageRouterMesh
                        if (router != null && mac != null && pkt.chatId == "DIRECTO" &&
                            pkt.contenido in setOf("[PING_DIRECTO]", "[PING_DIRECTO:VISIBLE]")
                        ) {
                            if (router.verificarPresenciaGatt(pkt, mac)) centralesSuscritas[mac]?.let { device ->
                                registrarClienteComoPeer(device, pkt.remitenteId)
                                if (pkt.contenido == "[PING_DIRECTO:VISIBLE]") onPresenciaVerificada?.invoke(pkt.remitenteId, device)
                            }
                        } else {
                            if (router != null && mac != null) {
                                sesionesServidorAutenticadas[mac]?.let { ses ->
                                    router.renovarSesionGatt(mac, ses.usuarioId)
                                }
                            }
                            messageRouter.enrutar(pkt, origenMac = mac)
                        }
                    }
                }
            }
        }
    }

    fun detener() {
        if (!iniciado.compareAndSet(true, false)) return
        Log.d(TAG, "Deteniendo GattMensajeriaManager")
        runCatching { context.unregisterReceiver(receptorBluetooth) }
        jobConector?.cancel()
        jobConector = null
        jobAuthInbound?.cancel()
        jobAuthInbound = null
        while (authInboundChannel.tryReceive().isSuccess) {}
        jobInbound?.cancel()
        jobInbound = null
        while (inboundChannel.tryReceive().isSuccess) {}
        cerrarClientes()
        cerrarServidor()
        ultimosDispositivos.clear()
        GattFramer.limpiarTodo()
        managerJob.cancelChildren()
    }

    private val receptorBluetooth = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, intent: Intent?) {
            if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED || !iniciado.get() || !tienePermisoConnect()) return
            when (intent?.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_OFF -> {
                    if (bluetoothAdapter.isEnabled) return
                    Log.d(TAG, "Bluetooth apagado: cerrando servidor y clientes GATT")
                    cerrarClientes()
                    cerrarServidor()
                }
                BluetoothAdapter.STATE_ON -> {
                    Log.d(TAG, "Bluetooth encendido: reabriendo servidor GATT")
                    iniciarServidor()   // los clientes se recrean con el siguiente descubrimiento
                }
            }
        }
    }

    // ── Servidor GATT ────────────────────────────────────────────────────────

    @Synchronized
    fun iniciarServidor() {
        if (gattServer != null) return
        if (!bluetoothAdapter.isEnabled) return
        if (!tienePermisoConnect()) {
            Log.w(TAG, "No se puede iniciar servidor GATT: falta permiso BLUETOOTH_CONNECT")
            return
        }
        try {
            val generacion = generacionServidor.incrementAndGet()
            val server = btManager.openGattServer(context, crearCallbackServidor(generacion))
            if (server == null) {
                Log.e(TAG, "openGattServer devolvió null")
                return
            }
            val service = BluetoothGattService(ANTIRED_GATT_SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
            val carMsg = BluetoothGattCharacteristic(
                ANTIRED_GATT_MSG_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE or
                    BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE or
                    BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_WRITE
            )
            val cccd = BluetoothGattDescriptor(
                ANTIRED_CCCD_UUID,
                BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE
            )
            carMsg.addDescriptor(cccd)
            service.addCharacteristic(carMsg)

            val carLoc = BluetoothGattCharacteristic(
                ANTIRED_GATT_LOC_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
            service.addCharacteristic(carLoc)

            val carEstado = BluetoothGattCharacteristic(
                ANTIRED_GATT_ESTADO_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
            service.addCharacteristic(carEstado)

            gattServer = server
            if (!server.addService(service)) cerrarServidor()
            else scope.launch {
                delay(3_000L)
                synchronized(this@GattMensajeriaManager) {
                    if (generacion == generacionServidor.get() && caracteristicaMensajesServidor == null) cerrarServidor()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error al abrir servidor GATT: ${e.message}")
        }
    }

    @Synchronized
    private fun cerrarServidor() {
        generacionServidor.incrementAndGet()
        servidoresPeers.keys.forEach { peerId ->
            messageRouter.removerPeer(peerId)
        }
        servidoresPeers.clear()
        centralesSuscritas.clear()
        sesionesServidorPendientes.clear()
        sesionesServidorAutenticadas.keys.forEach { mac ->
            (messageRouter as? MessageRouterMesh)?.limpiarSesionGatt(mac)
        }
        sesionesServidorAutenticadas.clear()
        mtuPorCentral.clear()
        notifAck.values.forEach { it.complete(-1) }
        notifAck.clear()
        notifMutex.clear()
        ultimoLiveStateServidor.clear()
        caracteristicaMensajesServidor = null
        runCatching { gattServer?.close() }
        gattServer = null
    }

    private fun crearCallbackServidor(generacion: Long) = object : BluetoothGattServerCallback() {
        override fun onServiceAdded(status: Int, service: BluetoothGattService) {
            synchronized(this@GattMensajeriaManager) {
                if (generacion != generacionServidor.get()) return
                if (status == BluetoothGatt.GATT_SUCCESS && service.uuid == ANTIRED_GATT_SERVICE_UUID) {
                    caracteristicaMensajesServidor = service.getCharacteristic(ANTIRED_GATT_MSG_UUID)
                } else cerrarServidor()
            }
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray
        ) {
            if (generacion != generacionServidor.get()) return
            val activar = value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            val desactivar = value.contentEquals(BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE)
            val valido = descriptor.uuid == ANTIRED_CCCD_UUID && !preparedWrite && offset == 0 && (activar || desactivar)
            if (responseNeeded) runCatching {
                gattServer?.sendResponse(device, requestId, if (valido) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE, 0, null)
            }
            if (valido && activar) {
                centralesSuscritas[device.address] = device
            } else if (valido) {
                centralesSuscritas.remove(device.address)
                sesionesServidorPendientes.remove(device.address)
                sesionesServidorAutenticadas.remove(device.address)
                (messageRouter as? MessageRouterMesh)?.limpiarSesionGatt(device.address)
                val id = "srv-${device.address}"
                if (servidoresPeers.remove(id) != null) messageRouter.removerPeer(id)
            }
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice, requestId: Int,
            offset: Int, characteristic: BluetoothGattCharacteristic
        ) {
            if (generacion != generacionServidor.get()) return
            if (characteristic.uuid == ANTIRED_GATT_LOC_UUID) {
                val mac = device.address
                if (!esPeerAutorizadoParaUbicacion(mac)) {
                    Log.w(TAG, "Lectura de ubicación GATT rechazada para dispositivo no autorizado: $mac")
                    runCatching {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                    }
                    return
                }
                val ubi = ubicacionPropiaProveedor()
                if (ubi == null) {
                    // Si el usuario configuró visibilidad INVISIBLE o no hay ubicación disponible, denegar
                    runCatching {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                    }
                    return
                }
                val bytes = java.nio.ByteBuffer.allocate(16)
                .putDouble(ubi.latitud)
                .putDouble(ubi.longitud)
                .array()
                val respuesta = if (offset < bytes.size) bytes.copyOfRange(offset, bytes.size) else ByteArray(0)
                runCatching {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, respuesta)
                }
            } else if (characteristic.uuid == ANTIRED_GATT_ESTADO_UUID) {
                if (!puedeCompartirEstadoPublico()) {
                    Log.w(TAG, "Lectura de estado Parche GATT rechazada en modo invisible: ${device.address}")
                    runCatching {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                    }
                    return
                }
                val estadoActual = com.renea.arete_social.data.local.ajustes.AjustesParche.estado(context)
                val vence = com.renea.arete_social.data.local.ajustes.AjustesParche.venceEstado(context)
                val bytes = if (estadoActual != null && vence > System.currentTimeMillis()) {
                    val strBytes = estadoActual.toByteArray(Charsets.UTF_8)
                    java.nio.ByteBuffer.allocate(8 + strBytes.size)
                        .putLong(vence)
                        .put(strBytes)
                        .array()
                } else {
                    ByteArray(0)
                }
                val respuesta = if (offset < bytes.size) bytes.copyOfRange(offset, bytes.size) else ByteArray(0)
                runCatching {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, respuesta)
                }
            } else {
                runCatching {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED, offset, null)
                }
            }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice, requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean, responseNeeded: Boolean,
            offset: Int, value: ByteArray
        ) {
            if (generacion != generacionServidor.get()) return
            Log.d(TAG, "GattServer onCharacteristicWriteRequest: dev=${device.address} prep=$preparedWrite resp=$responseNeeded off=$offset len=${value.size}")
            // Escrituras "preparadas"/con desplazamiento y tramas enormes no forman parte del
            // protocolo: se rechazan (cualquier dispositivo BLE puede escribir en esta característica).
            var aceptable = characteristic.uuid == ANTIRED_GATT_MSG_UUID && !preparedWrite &&
                offset == 0 && value.size in 1..MAX_TRAMA_BYTES
            var colaLlena = false
            if (aceptable) {
                val payloadCompleto = GattFramer.ensamblar(device.address, value)
                if (payloadCompleto != null) {
                    val paquete = runCatching {
                        json.decodeFromString<PaqueteMesh>(String(payloadCompleto, Charsets.UTF_8))
                    }.getOrNull()
                    aceptable = if (paquete == null) {
                        false
                    } else if (paquete.chatId == com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_GATT_AUTH) {
                        val encolado = centralesSuscritas.containsKey(device.address) &&
                            encolarAuthServidor(paquete, device, generacion)
                        if (!encolado && centralesSuscritas.containsKey(device.address)) colaLlena = true
                        encolado
                    } else if (authSesionGatt != null) {
                        val ses = sesionesServidorAutenticadas[device.address]
                        val sesionValida = ses != null && ses.generacion == generacion
                        val directoValido = paquete.chatId != "DIRECTO" ||
                            (messageRouter as? MessageRouterMesh)?.coincidenIdsPublic(paquete.remitenteId, ses?.usuarioId) == true
                        if (!sesionValida || !directoValido) {
                            false
                        } else {
                            val encolado = encolarEntrante(paquete, device.address)
                            if (!encolado) colaLlena = true
                            encolado
                        }
                    } else {
                        val encolado = encolarEntrante(paquete, device.address)
                        if (!encolado) colaLlena = true
                        encolado
                    }
                }
            } else {
                Log.w(TAG, "[${device.address}] Escritura rechazada (prep=$preparedWrite off=$offset len=${value.size})")
            }
            if (responseNeeded) {
                val statusResp = when {
                    aceptable -> BluetoothGatt.GATT_SUCCESS
                    colaLlena -> BluetoothGatt.GATT_FAILURE
                    else -> BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED
                }
                runCatching {
                    gattServer?.sendResponse(device, requestId, statusResp, 0, null)
                }
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            if (generacion != generacionServidor.get()) return
            Log.d(TAG, "GattServer onMtuChanged: dev=${device.address} mtu=$mtu")
            mtuPorCentral[device.address] = mtu
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            if (generacion != generacionServidor.get()) return
            Log.d(TAG, "GattServer onNotificationSent: dev=${device.address} status=$status")
            notifAck.remove(device.address)?.complete(status)
        }

        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (generacion != generacionServidor.get()) return
            Log.d(TAG, "GattServer onConnectionStateChange: dev=${device.address} status=$status newState=$newState")
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val peerId = "srv-${device.address}"
                centralesSuscritas.remove(device.address)
                sesionesServidorPendientes.remove(device.address)
                sesionesServidorAutenticadas.remove(device.address)
                (messageRouter as? MessageRouterMesh)?.limpiarSesionGatt(device.address)
                GattFramer.limpiarSesion(device.address)
                mtuPorCentral.remove(device.address)
                notifAck.remove(device.address)?.complete(-1)
                notifMutex.remove(device.address)
                ultimoLiveStateServidor.remove(device.address)
                servidoresPeers.remove(peerId)?.let {
                    messageRouter.removerPeer(peerId)
                }
            }
        }
    }

    private fun registrarClienteComoPeer(device: BluetoothDevice, remitenteId: String) {
        val claveServidor = "srv-${device.address}"
        val existente = servidoresPeers[claveServidor]
        if (existente != null) {
            if (existente.dispositivo.usuarioId == device.address && remitenteId != device.address) {
                val actualizado = Dispositivo(
                    id = claveServidor,
                    nombre = "Par conectado (Servidor)",
                    señal = null,
                    ultimaConexion = System.currentTimeMillis(),
                    usuarioId = remitenteId,
                    distanciaMetros = null,
                    macAddress = device.address
                )
                val peerActualizado = object : PeerConnection {
                    override val dispositivo = actualizado
                    override fun estaConectado() = true
                    override suspend fun conectar(): Boolean = true
                    override suspend fun desconectar() {}
                    override fun observarPaquetes() = emptyFlow<PaqueteMesh>()
                    override suspend fun enviar(paquete: PaqueteMesh): Boolean {
                        return enviarNotificacionAlCliente(device, paquete)
                    }
                }
                servidoresPeers[claveServidor] = peerActualizado
                messageRouter.registrarPeer(peerActualizado)
                Log.d(TAG, "GattServer: Peer actualizado con usuarioId real verificado: $claveServidor -> $remitenteId")
                onPeerConectado?.invoke(remitenteId, device.address)
            }
            return
        }
        val disp = Dispositivo(
            id = claveServidor,
            nombre = "Par conectado (Servidor)",
            señal = null,
            ultimaConexion = System.currentTimeMillis(),
            usuarioId = remitenteId,
            distanciaMetros = null,
            macAddress = device.address
        )
        val peerServidor = object : PeerConnection {
            override val dispositivo = disp
            override fun estaConectado() = true
            override suspend fun conectar(): Boolean = true
            override suspend fun desconectar() {}
            override fun observarPaquetes() = emptyFlow<PaqueteMesh>()
            override suspend fun enviar(paquete: PaqueteMesh): Boolean {
                return enviarNotificacionAlCliente(device, paquete)
            }
        }
        if (servidoresPeers.putIfAbsent(claveServidor, peerServidor) == null) {
            messageRouter.registrarPeer(peerServidor)
            Log.d(TAG, "GattServer: Peer registrado como receptor de notificaciones: $claveServidor ($remitenteId)")
            onPeerConectado?.invoke(remitenteId, device.address)
        }
    }

    private suspend fun enviarNotificacionAlCliente(device: BluetoothDevice, paquete: PaqueteMesh): Boolean {
        val server = gattServer ?: return false
        val charMsg = caracteristicaMensajesServidor ?: return false
        val jsonBytes = runCatching {
            json.encodeToString(paquete).toByteArray(Charsets.UTF_8)
        }.getOrNull() ?: return false

        val esSnap = esJuegoLiveState(paquete)
        if (esSnap) {
            ultimoLiveStateServidor[device.address] = paquete.id
        }

        val mutex = notifMutex.computeIfAbsent(device.address) { Mutex() }
        return mutex.withLock {
            if (esSnap && ultimoLiveStateServidor[device.address] != paquete.id) {
                return@withLock true
            }
            val mtu = mtuPorCentral[device.address] ?: 23
            val tamanoFragmento = (mtu - 3).coerceIn(20, 512)
            if (!GattFramer.soporta(jsonBytes.size, tamanoFragmento)) return@withLock false
            val trozos = GattFramer.fragmentar(jsonBytes, mtu = tamanoFragmento)

            for (trozo in trozos) {
                val ack = CompletableDeferred<Int>()
                notifAck[device.address] = ack
                val enviado = try {
                    val exitoDisparo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        server.notifyCharacteristicChanged(device, charMsg, false, trozo) == BluetoothStatusCodes.SUCCESS
                    } else {
                        synchronized(charMsg) {
                            @Suppress("DEPRECATION")
                            charMsg.value = trozo
                            @Suppress("DEPRECATION")
                            server.notifyCharacteristicChanged(device, charMsg, false)
                        }
                    }
                    if (!exitoDisparo) {
                        Log.w(TAG, "GattServer: Error o rechazo al disparar notificación a ${device.address}")
                        return@withLock false
                    }
                    val status = withTimeoutOrNull(3000L) { ack.await() }
                    status == BluetoothGatt.GATT_SUCCESS
                } finally {
                    if (notifAck[device.address] === ack) {
                        notifAck.remove(device.address)
                    }
                }
                if (!enviado) {
                    Log.w(TAG, "GattServer: Falló entrega de fragmento de notificación a ${device.address}")
                    return@withLock false
                }
            }
            true
        }
    }

    // ── Clientes GATT ────────────────────────────────────────────────────────

    private val clientes = ConcurrentHashMap<String, ClienteGatt>()
    private val ultimosDispositivos = ConcurrentHashMap<String, Dispositivo>()
    @Volatile private var modoTiempoRealActivo = false
    @Volatile private var peerTiempoRealNorm: String? = null

    /**
     * Activa o desactiva CONNECTION_PRIORITY_HIGH (11.25–15 ms) en los enlaces BLE GATT
     * durante partidas o interacciones en vivo para reducir ping y jitter.
     */
    fun configurarModoTiempoReal(peerId: String?, activo: Boolean) {
        val targetNorm = peerId?.trim()?.lowercase()?.replace("-", "")?.takeIf { it.isNotEmpty() }
        modoTiempoRealActivo = activo
        peerTiempoRealNorm = if (activo) targetNorm else null
        onModoTiempoRealCambiado?.invoke(activo)
        clientes.values.forEach { cli ->
            if (!activo || targetNorm == null || cli.coincideCon(targetNorm)) {
                cli.solicitarPrioridadTiempoReal(activo)
            }
        }
    }

    private fun cerrarClientes() {
        modoTiempoRealActivo = false
        peerTiempoRealNorm = null
        onModoTiempoRealCambiado?.invoke(false)
        clientes.values.forEach { it.cerrar() }
        clientes.clear()
    }

    /** Fuerza conexión prioritaria con un peer por usuarioId o mac address si está visible en BLE */
    fun forzarConexionConPeer(destinatarioId: String) {
        val targetNorm = destinatarioId.trim().lowercase().replace("-", "")
        scope.launch {
            val yaConectado = clientes.values.any { cli ->
                cli.estaListo() && cli.dispositivo.usuarioId?.trim()?.lowercase()?.replace("-", "") == targetNorm
            } || servidoresPeers.values.any { srv ->
                srv.estaConectado() && srv.dispositivo.usuarioId?.trim()?.lowercase()?.replace("-", "") == targetNorm
            }
            if (yaConectado) return@launch

            val disp = ultimosDispositivos.values.firstOrNull { d ->
                val uidNorm = d.usuarioId?.trim()?.lowercase()?.replace("-", "")
                val idNorm = d.id.trim().lowercase().replace("-", "")
                uidNorm == targetNorm || idNorm == targetNorm || d.macAddress.equals(destinatarioId, ignoreCase = true)
            } ?: return@launch

            val mac = disp.macAddress ?: return@launch
            if (!permiteConexionSaliente(mac)) return@launch
            val cliExistente = clientes[mac]
            if (cliExistente != null) {
                if (!cliExistente.estaListo()) {
                    Log.d(TAG, "[$mac] Forzando reconexión prioritaria con peer $destinatarioId")
                    cliExistente.conectar()
                }
            } else if (clientes.size < MAX_CLIENTES) {
                Log.d(TAG, "[$mac] Forzando conexión cliente prioritaria con peer $destinatarioId")
                val cliente = ClienteGatt(mac, disp)
                if (clientes.putIfAbsent(mac, cliente) == null) cliente.conectar()
            }
        }
    }

    private fun iniciarConector() {
        if (jobConector?.isActive == true) return
        jobConector = scope.launch {
            detectorProximidad.descubrir().collect { dispositivos ->
                if (gattServer == null) iniciarServidor()
                dispositivos.forEach { dispositivo ->
                    if (ultimosDispositivos.size > 96) {
                        ultimosDispositivos.clear()
                    }
                    ultimosDispositivos[dispositivo.id] = dispositivo
                    dispositivo.macAddress?.let { ultimosDispositivos[it] = dispositivo }
                    val mac = dispositivo.macAddress ?: return@forEach
                    if (!permiteConexionSaliente(mac)) return@forEach
                    val uid = dispositivo.usuarioId

                    // Limpiar sesiones previas asociadas al mismo usuario con MAC rotada
                    if (uid != null) {
                        clientes.entries.forEach { (prevMac, prevCli) ->
                            if (prevMac != mac && prevCli.dispositivo.usuarioId == uid) {
                                Log.d(TAG, "Reemplazando MAC rotada para $uid: $prevMac -> $mac")
                                prevCli.cerrar()
                                clientes.remove(prevMac)
                            }
                        }
                    }

                    val cliExistente = clientes[mac]
                    if (cliExistente != null) {
                        if (!cliExistente.estaListo() && cliExistente.debeReintentar()) {
                            cliExistente.conectar()
                        }
                        return@forEach
                    }

                    if (clientes.size >= MAX_CLIENTES) {
                        val desconectado = clientes.entries.firstOrNull { !it.value.estaListo() }
                        if (desconectado != null) {
                            desconectado.value.cerrar()
                            clientes.remove(desconectado.key)
                        } else {
                            return@forEach
                        }
                    }

                    val miId = usuarioIdProveedor()
                    // B-04 Desempate determinista con fallback rápido (1.5s): si el par tiene un ID mayor que el nuestro,
                    // nosotros somos el iniciador prioritario. Si el par tiene un ID menor,
                    // esperamos un tiempo de gracia corto (1.5s) para permitir que el par inicie la conexión
                    // entrante a nuestro servidor GATT y así evitar colisiones status=133.
                    val esIniciador = when {
                        miId == null || uid == null -> true
                        else -> miId < uid
                    }

                    if (!esIniciador) {
                        // Si ya tenemos conexión entrante de este peer en el servidor, no iniciamos cliente activo
                        if (servidoresPeers.containsKey("srv-$mac")) {
                            return@forEach
                        }
                        // Lanzar conexión diferida como fallback rápido (1.5s en lugar de 6s)
                        scope.launch {
                            delay(1_500L)
                            if (!servidoresPeers.containsKey("srv-$mac") && !clientes.containsKey(mac)) {
                                if (clientes.size < MAX_CLIENTES) {
                                    val cliente = ClienteGatt(mac, dispositivo)
                                    if (clientes.putIfAbsent(mac, cliente) == null) cliente.conectar()
                                }
                            }
                        }
                        return@forEach
                    }

                    val cliente = ClienteGatt(mac, dispositivo)
                    if (clientes.putIfAbsent(mac, cliente) == null) cliente.conectar()
                }
            }
        }
    }

    // ── Cliente GATT de un peer ──────────────────────────────────────────────

    private inner class ClienteGatt(val mac: String, val dispositivo: Dispositivo) {
        @Volatile private var gatt: BluetoothGatt? = null
        @Volatile private var mtu = 23
        @Volatile private var cerrado = false
        @Volatile private var ackPendiente: CompletableDeferred<Int>? = null
        @Volatile private var cccdAck: CompletableDeferred<Boolean>? = null
        @Volatile private var readAckPendiente: CompletableDeferred<Unit>? = null
        @Volatile private var ultimoIntentoConexion = 0L
        @Volatile private var ultimoEnvioMs = 0L
        private val secuenciaConexion = java.util.concurrent.atomic.AtomicLong(0L)
        private val listo = AtomicBoolean(false)
        private val conectando = AtomicBoolean(false)
        private val gattOpMutex = Mutex()
        private val cola = ArrayDeque<PaqueteMesh>()           // protegido con synchronized(cola)
        private val senal = Channel<Unit>(Channel.CONFLATED)
        private var jobMtuTimeout: Job? = null
        private var jobConexionTimeout: Job? = null
        private var jobSetup: Job? = null
        private var jobEnvio: Job? = null
        private var jobLecturaUbicacion: Job? = null
        private var fallosSeguidos = 0
        private val canalAuthCliente = Channel<String>(capacity = 8)
        @Volatile private var sesionAutenticada = false

        private suspend fun autenticarSesionCliente(
            g: BluetoothGatt,
            char: BluetoothGattCharacteristic
        ): Pair<Boolean, String?> {
            while (canalAuthCliente.tryReceive().isSuccess) {}
            val auth = authSesionGatt ?: return true to dispositivo.usuarioId
            val router = messageRouter as? MessageRouterMesh ?: return true to dispositivo.usuarioId
            val miId = usuarioIdProveedor() ?: return false to null
            val esperadoId = dispositivo.usuarioId?.takeUnless { it == mac || it.isBlank() }
            val (desafio, helloJson) = auth.iniciarHandshakeCliente(
                idCliente = miId,
                visible = puedeCompartirEstadoPublico(),
                esperadoId = esperadoId
            ) ?: return false to null

            val pktHello = PaqueteMesh(
                id = "gauth-${UUID.randomUUID()}",
                chatId = com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_GATT_AUTH,
                remitenteId = miId,
                destinatarioId = esperadoId,
                contenido = helloJson,
                ttl = 1
            )
            if (!enviarPaquete(g, char, pktHello)) return false to null

            val challengeJson = withTimeoutOrNull(4_000L) { canalAuthCliente.receive() } ?: return false to null
            val resChallenge = auth.procesarChallengeCliente(desafio, challengeJson) ?: return false to null
            if (!router.registrarSesionGattAutenticada(mac, resChallenge.idServidor, resChallenge.claveServidor)) {
                return false to null
            }

            val pktResponse = PaqueteMesh(
                id = "gauth-${UUID.randomUUID()}",
                chatId = com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_GATT_AUTH,
                remitenteId = miId,
                destinatarioId = resChallenge.idServidor,
                contenido = resChallenge.responseJson,
                ttl = 1
            )
            if (!enviarPaquete(g, char, pktResponse)) return false to null

            val okJson = withTimeoutOrNull(4_000L) { canalAuthCliente.receive() } ?: return false to null
            if (!auth.confirmarOkCliente(desafio, resChallenge.retoServidor, okJson)) return false to null
            return true to resChallenge.idServidor
        }

        private suspend fun habilitarCccd(g: BluetoothGatt, char: BluetoothGattCharacteristic): Boolean =
            gattOpMutex.withLock {
                val cccd = char.getDescriptor(ANTIRED_CCCD_UUID) ?: return@withLock false
                val ack = CompletableDeferred<Boolean>()
                cccdAck = ack
                try {
                    g.setCharacteristicNotification(char, true)
                    val ok = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        g.writeDescriptor(cccd)
                    }
                    if (!ok) return@withLock false
                    withTimeoutOrNull(2500L) { ack.await() } ?: false
                } finally {
                    if (cccdAck === ack) cccdAck = null
                }
            }

        private val maxPayload get() = (mtu - 3).coerceIn(20, 512)

        fun estaListo() = listo.get() && !cerrado

        fun coincideCon(targetNorm: String): Boolean {
            val uidNorm = dispositivo.usuarioId?.trim()?.lowercase()?.replace("-", "")
            val idNorm = dispositivo.id.trim().lowercase().replace("-", "")
            val macNorm = mac.trim().lowercase().replace("-", "")
            val authNorm = messageRouter.usuarioAutenticadoDe(mac)?.trim()?.lowercase()?.replace("-", "")
            return uidNorm == targetNorm || idNorm == targetNorm || macNorm == targetNorm || authNorm == targetNorm
        }

        fun solicitarPrioridadTiempoReal(activo: Boolean) {
            if (cerrado || !tienePermisoConnect()) return
            val gActual = gatt ?: return
            val prio = if (activo) {
                BluetoothGatt.CONNECTION_PRIORITY_HIGH
            } else {
                BluetoothGatt.CONNECTION_PRIORITY_BALANCED
            }
            runCatching { gActual.requestConnectionPriority(prio) }
        }

        fun debeReintentar(): Boolean {
            val ahora = System.currentTimeMillis()
            val bloqueoColgado = conectando.get() && (ahora - ultimoIntentoConexion > 15_000L)
            return !cerrado && !listo.get() && (!conectando.get() || bloqueoColgado) && (ahora - ultimoIntentoConexion > 4_000L)
        }

        fun conectar() {
            if (cerrado || !tienePermisoConnect() || !bluetoothAdapter.isEnabled) return
            val ahora = System.currentTimeMillis()
            if (!conectando.compareAndSet(false, true)) {
                if (ahora - ultimoIntentoConexion <= 15_000L) return
                // Recuperar de un intento GATT colgado en HAL/requestMtu tras 15 s sin callback
                secuenciaConexion.incrementAndGet()
                jobSetup?.cancel()
                runCatching { gatt?.close() }
                gatt = null
            }
            val intentoId = secuenciaConexion.incrementAndGet()
            val inicioConexion = android.os.SystemClock.elapsedRealtime()
            ultimoIntentoConexion = ahora
            val device = dispositivoBtProveedor?.invoke(mac)
                ?: runCatching { bluetoothAdapter.getRemoteDevice(mac) }.getOrNull()
            if (device == null) {
                conectando.set(false)
                return
            }
            listo.set(false)
            mtu = 23
            Log.d(TAG, "[$mac] Iniciando conexión GATT (fallos=$fallosSeguidos, intento=$intentoId)")

            val cb = object : BluetoothGattCallback() {
                private val serviciosSolicitados = AtomicBoolean(false)

                private fun descubrir(g: BluetoothGatt) {
                    if (serviciosSolicitados.compareAndSet(false, true) && !g.discoverServices()) {
                        alDesconectar(g, BluetoothGatt.GATT_FAILURE, intentoId)
                    }
                }

                override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                    if (intentoId != secuenciaConexion.get()) {
                        runCatching { g.close() }
                        return
                    }
                    Log.d(TAG, "ClienteGatt onConnectionStateChange: mac=$mac status=$status newState=$newState")
                    if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                        gatt = g
                        jobMtuTimeout?.cancel()
                        if (!g.requestMtu(512)) {
                            descubrir(g)
                        } else {
                            jobMtuTimeout = scope.launch {
                                delay(3_000L)
                                if (!cerrado && intentoId == secuenciaConexion.get() && gatt === g && !listo.get()) {
                                    Log.w(TAG, "[$mac] Timeout en requestMtu; forzando discoverServices()")
                                    runCatching { descubrir(g) }
                                }
                            }
                        }
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                        alDesconectar(g, status, intentoId)
                    }
                }

                override fun onMtuChanged(g: BluetoothGatt, mtuSize: Int, status: Int) {
                    if (intentoId != secuenciaConexion.get()) return
                    Log.d(TAG, "ClienteGatt onMtuChanged: mac=$mac mtuSize=$mtuSize status=$status")
                    jobMtuTimeout?.cancel()
                    if (status == BluetoothGatt.GATT_SUCCESS) mtu = mtuSize
                    descubrir(g)
                }

                override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                    if (intentoId != secuenciaConexion.get()) return
                    Log.d(TAG, "ClienteGatt onServicesDiscovered: mac=$mac status=$status")
                    jobMtuTimeout?.cancel()
                    val srv = g.getService(ANTIRED_GATT_SERVICE_UUID)
                    val char = srv?.getCharacteristic(ANTIRED_GATT_MSG_UUID)
                    if (status != BluetoothGatt.GATT_SUCCESS || char == null) {
                        Log.w(TAG, "[$mac] Servicio AntiRed no encontrado (status=$status)")
                        alDesconectar(g, status, intentoId)
                        return
                    }
                    jobSetup?.cancel()
                    jobSetup = scope.launch {
                        val bidireccional = habilitarCccd(g, char)
                        if (!isActive || cerrado || intentoId != secuenciaConexion.get()) return@launch
                        if (!bidireccional) {
                            alDesconectar(g, BluetoothGatt.GATT_FAILURE, intentoId)
                            return@launch
                        }
                        val (authOk, peerVerificadoId) = autenticarSesionCliente(g, char)
                        if (!isActive || cerrado || intentoId != secuenciaConexion.get()) return@launch
                        if (!authOk) {
                            Log.w(TAG, "[$mac] Falló autenticación mutua de sesión GATT")
                            (messageRouter as? MessageRouterMesh)?.limpiarSesionGatt(mac)
                            alDesconectar(g, BluetoothGatt.GATT_FAILURE, intentoId)
                            return@launch
                        }
                        sesionAutenticada = true
                        jobConexionTimeout?.cancel()
                        if (com.renea.arete_social.BuildConfig.DEBUG) {
                            val duracion = android.os.SystemClock.elapsedRealtime() - inicioConexion
                            Log.d(TAG, "GATT autenticado para ida y vuelta: ${duracion} ms, ATT MTU=$mtu")
                        }
                        fallosSeguidos = 0
                        listo.set(true)
                        conectando.set(false)
                        if (modoTiempoRealActivo && (peerTiempoRealNorm?.let(::coincideCon) != false)) {
                            solicitarPrioridadTiempoReal(true)
                        }
                        val self = this@ClienteGatt
                        val peerUid = peerVerificadoId ?: self.dispositivo.usuarioId
                        val dispCli = self.dispositivo.copy(id = "cli-$mac", usuarioId = peerUid)
                        messageRouter.registrarPeer(object : PeerConnection {
                            override val dispositivo = dispCli
                            override fun estaConectado() = self.estaListo()
                            override suspend fun conectar() = self.estaListo()
                            override suspend fun desconectar() { self.listo.set(false) }
                            override fun observarPaquetes() = emptyFlow<PaqueteMesh>()
                            override suspend fun enviar(paquete: PaqueteMesh): Boolean = self.encolar(paquete)
                        })

                        // 2. Iniciar transmisión serial
                        iniciarEnvio(g, char)

                        // 3. Keepalive de presencia sobre sesión ya autenticada
                        fun enviarPresencia() {
                            val miId = usuarioIdProveedor() ?: return
                            if (peerUid.isNullOrBlank()) return
                            self.encolar(messageRouter.firmarPaquete(PaqueteMesh(
                                id = "ping-${UUID.randomUUID()}",
                                chatId = "DIRECTO",
                                remitenteId = miId,
                                destinatarioId = peerUid,
                                contenido = if (puedeCompartirEstadoPublico()) "[PING_DIRECTO:VISIBLE]" else "[PING_DIRECTO]",
                                ttl = 1
                            )))
                        }
                        onPeerConectado?.invoke(peerUid, mac)

                        // 4. Iniciar keepalive y lectura de ubicación/estado
                        val charLoc = srv.getCharacteristic(ANTIRED_GATT_LOC_UUID)
                        val charEstado = srv.getCharacteristic(ANTIRED_GATT_ESTADO_UUID)
                        jobLecturaUbicacion?.cancel()
                        jobLecturaUbicacion = scope.launch {
                            var paso = 0
                            while (isActive && estaListo() && intentoId == secuenciaConexion.get()) {
                                if (paso > 0 && paso % 4 == 0 && !modoTiempoRealActivo) enviarPresencia()
                                val caracteristica = if (paso % 2 == 0) charLoc else charEstado
                                val inactivoReciente = System.currentTimeMillis() - ultimoEnvioMs >= 2_000L
                                if (!modoTiempoRealActivo && caracteristica != null && inactivoReciente && synchronized(cola) { cola.isEmpty() }) {
                                    if (gattOpMutex.tryLock()) {
                                        try {
                                            if (estaListo() && synchronized(cola) { cola.isEmpty() }) {
                                                val ack = CompletableDeferred<Unit>()
                                                readAckPendiente = ack
                                                try {
                                                    val ok = runCatching { g.readCharacteristic(caracteristica) }.getOrDefault(false)
                                                    if (ok) withTimeoutOrNull(2_500L) { ack.await() }
                                                } finally {
                                                    if (readAckPendiente === ack) readAckPendiente = null
                                                }
                                            }
                                        } finally {
                                            gattOpMutex.unlock()
                                        }
                                    }
                                }
                                paso++
                                delay(5_000L)
                            }
                        }
                    }
                }

                override fun onDescriptorWrite(g: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                    if (intentoId != secuenciaConexion.get() || gatt !== g) return
                    Log.d(TAG, "ClienteGatt onDescriptorWrite: mac=$mac desc=${descriptor.uuid} status=$status")
                    if (descriptor.uuid == ANTIRED_CCCD_UUID) {
                        cccdAck?.complete(status == BluetoothGatt.GATT_SUCCESS)
                    }
                }

                override fun onCharacteristicWrite(g: BluetoothGatt, char: BluetoothGattCharacteristic, status: Int) {
                    if (intentoId != secuenciaConexion.get() || gatt !== g) return
                    Log.d(TAG, "ClienteGatt onCharacteristicWrite: mac=$mac status=$status")
                    ackPendiente?.complete(status)
                }

                @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
                override fun onCharacteristicChanged(g: BluetoothGatt, char: BluetoothGattCharacteristic) {
                    if (intentoId != secuenciaConexion.get() || gatt !== g) return
                    if (char.uuid == ANTIRED_GATT_MSG_UUID) {
                        val datos = char.value
                        procesarNotificacionEntrante(mac, datos)
                    }
                }

                override fun onCharacteristicChanged(g: BluetoothGatt, char: BluetoothGattCharacteristic, value: ByteArray) {
                    if (intentoId != secuenciaConexion.get() || gatt !== g) return
                    if (char.uuid == ANTIRED_GATT_MSG_UUID) {
                        procesarNotificacionEntrante(mac, value)
                    }
                }

                @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
                override fun onCharacteristicRead(g: BluetoothGatt, char: BluetoothGattCharacteristic, status: Int) {
                    if (intentoId != secuenciaConexion.get() || gatt !== g) return
                    procesarLecturaCaracteristica(char, char.value, status)
                }

                override fun onCharacteristicRead(
                    g: BluetoothGatt,
                    char: BluetoothGattCharacteristic,
                    value: ByteArray,
                    status: Int
                ) {
                    if (intentoId != secuenciaConexion.get() || gatt !== g) return
                    procesarLecturaCaracteristica(char, value, status)
                }

                private fun procesarLecturaCaracteristica(
                    char: BluetoothGattCharacteristic,
                    datos: ByteArray?,
                    status: Int
                ) {
                    readAckPendiente?.complete(Unit)
                    val peerId = dispositivo.usuarioId ?: messageRouter.usuarioAutenticadoDe(mac)
                    if (status == BluetoothGatt.GATT_SUCCESS && char.uuid == ANTIRED_GATT_LOC_UUID) {
                        if (datos != null && datos.size >= 16) {
                            val bb = java.nio.ByteBuffer.wrap(datos)
                            val lat = bb.double
                            val lon = bb.double
                            // M-03: Validar que sean números finitos y dentro de rango geográfico real
                            if (lat.isFinite() && lon.isFinite() &&
                                lat in -90.0..90.0 && lon in -180.0..180.0 &&
                                (lat != 0.0 || lon != 0.0)) {
                                val ubi = com.renea.arete_social.domain.model.Ubicacion(
                                    latitud = lat,
                                    longitud = lon,
                                    timestamp = System.currentTimeMillis()
                                )
                                onUbicacionPeerRecibida(mac, peerId, ubi)
                            }
                        }
                    } else if (status == BluetoothGatt.GATT_SUCCESS && char.uuid == ANTIRED_GATT_ESTADO_UUID) {
                        if (datos != null && datos.size >= 8) {
                            val bb = java.nio.ByteBuffer.wrap(datos)
                            val vence = bb.long
                            val textoBytes = ByteArray(datos.size - 8)
                            bb.get(textoBytes)
                            val estadoTexto = String(textoBytes, Charsets.UTF_8).trim()
                            if (estadoTexto.isNotEmpty() && vence > System.currentTimeMillis()) {
                                onEstadoPeerRecibido(mac, peerId, estadoTexto, vence)
                            } else {
                                onEstadoPeerRecibido(mac, peerId, null, null)
                            }
                        } else if (datos != null && datos.isEmpty()) {
                            onEstadoPeerRecibido(mac, peerId, null, null)
                        }
                    }
                }
            }

            val nuevoGatt = runCatching {
                device.connectGatt(context, false, cb, BluetoothDevice.TRANSPORT_LE)
            }.onFailure { Log.e(TAG, "[$mac] Error en connectGatt: ${it.message}") }.getOrNull()
            if (nuevoGatt != null) {
                if (cerrado || intentoId != secuenciaConexion.get()) {
                    nuevoGatt.close()
                    return
                }
                gatt = nuevoGatt
                jobConexionTimeout?.cancel()
                jobConexionTimeout = scope.launch {
                    delay(12_000L)
                    if (!estaListo() && intentoId == secuenciaConexion.get()) {
                        alDesconectar(nuevoGatt, BluetoothGatt.GATT_FAILURE, intentoId)
                    }
                }
            } else {
                conectando.set(false)
            }
        }

        private fun procesarNotificacionEntrante(origenMac: String, value: ByteArray?) {
            if (value == null || value.isEmpty()) return
            val payloadCompleto = GattFramer.ensamblar(origenMac, value)
            if (payloadCompleto != null) {
                val paquete = runCatching {
                    json.decodeFromString<PaqueteMesh>(String(payloadCompleto, Charsets.UTF_8))
                }.getOrNull()
                if (paquete != null) {
                    if (paquete.chatId == com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_GATT_AUTH) {
                        canalAuthCliente.trySend(paquete.contenido)
                    } else if (sesionAutenticada || authSesionGatt == null) {
                        if (!encolarEntrante(paquete, origenMac)) {
                            Log.w(TAG, "[$origenMac] Notificación entrante descartada: cola llena")
                        }
                    }
                }
            }
        }

        private fun alDesconectar(g: BluetoothGatt, status: Int, intentoId: Long) {
            val gattActual = gatt
            if (intentoId != secuenciaConexion.get() || (gattActual != null && g !== gattActual)) {
                Log.d(TAG, "[$mac] Ignorando desconexión obsoleta de instancia GATT previa (status=$status, intento=$intentoId)")
                runCatching { g.close() }
                return
            }
            Log.d(TAG, "[$mac] Desconectado (status=$status)")
            sesionAutenticada = false
            while (canalAuthCliente.tryReceive().isSuccess) {}
            conectando.set(false)
            listo.set(false)
            jobConexionTimeout?.cancel()
            jobMtuTimeout?.cancel()
            jobSetup?.cancel()
            jobEnvio?.cancel()
            jobLecturaUbicacion?.cancel()
            ackPendiente?.complete(-1)
            ackPendiente = null
            cccdAck?.complete(false)
            cccdAck = null
            readAckPendiente?.complete(Unit)
            readAckPendiente = null
            messageRouter.removerPeer("cli-$mac")
            (messageRouter as? MessageRouterMesh)?.limpiarSesionGatt(mac)
            GattFramer.limpiarSesion(mac)
            runCatching { g.close() }
            gatt = null
            if (cerrado) return

            fallosSeguidos++
            if (fallosSeguidos > MAX_FALLOS_SEGUIDOS) {
                // Se libera el hueco; el descubrimiento lo recreará si el peer sigue a la vista.
                clientes.remove(mac, this)
                return
            }
            // Si fue una desconexión tras haber estado conectado, reintentar pronto sin castigar con 60s
            val espera = if (fallosSeguidos <= 1) 2_000L else minOf(3_000L shl minOf(fallosSeguidos - 2, 3), 20_000L)
            scope.launch {
                delay(espera)
                if (!cerrado && clientes[mac] === this@ClienteGatt && !listo.get()) conectar()
            }
        }

        fun cerrar() {
            cerrado = true
            sesionAutenticada = false
            while (canalAuthCliente.tryReceive().isSuccess) {}
            secuenciaConexion.incrementAndGet()
            conectando.set(false)
            listo.set(false)
            jobConexionTimeout?.cancel()
            jobMtuTimeout?.cancel()
            jobSetup?.cancel()
            jobEnvio?.cancel()
            jobLecturaUbicacion?.cancel()
            ackPendiente?.complete(-1)
            ackPendiente = null
            cccdAck?.complete(false)
            cccdAck = null
            readAckPendiente?.complete(Unit)
            readAckPendiente = null
            messageRouter.removerPeer("cli-$mac")
            (messageRouter as? MessageRouterMesh)?.limpiarSesionGatt(mac)
            runCatching { gatt?.disconnect() }
            runCatching { gatt?.close() }
            gatt = null
        }

        /** @return true si se aceptó en la cola (la entrega real es asíncrona). */
        fun encolar(paquete: PaqueteMesh): Boolean {
            if (cerrado) return false
            synchronized(cola) {
                if (esJuegoLiveState(paquete)) {
                    val it = cola.iterator()
                    while (it.hasNext()) {
                        if (esJuegoLiveState(it.next())) it.remove()
                    }
                }
                if (cola.size >= MAX_COLA_POR_PEER) return false
                if (esJuegoLiveTurn(paquete)) {
                    var turnsEnFrente = 0
                    for (item in cola) {
                        if (esJuegoLiveTurn(item)) turnsEnFrente++ else break
                    }
                    if (turnsEnFrente == 0) {
                        cola.addFirst(paquete)
                    } else {
                        val prefijo = ArrayList<PaqueteMesh>(turnsEnFrente)
                        repeat(turnsEnFrente) { prefijo.add(cola.removeFirst()) }
                        cola.addFirst(paquete)
                        for (i in prefijo.indices.reversed()) cola.addFirst(prefijo[i])
                    }
                } else {
                    cola.addLast(paquete)
                }
            }
            if (!estaListo()) {
                conectar()
            } else {
                senal.trySend(Unit)
            }
            return true
        }

        /** Un único consumidor por conexión: la cola se procesa estrictamente en serie. */
        private fun iniciarEnvio(g: BluetoothGatt, char: BluetoothGattCharacteristic) {
            jobEnvio?.cancel()
            jobEnvio = scope.launch {
                senal.trySend(Unit)   // por si quedó algo en cola de una conexión anterior
                while (isActive && listo.get()) {
                    val paquete = synchronized(cola) { cola.removeFirstOrNull() }
                    if (paquete == null) {
                        senal.receive()
                        continue
                    }
                    // Snake repone el tablero y reintenta giros por paso. Reinsertar un paquete
                    // efímero fallido al frente podía dejar bloqueados los paquetes más recientes.
                    if (!enviarPaquete(g, char, paquete)) delay(REINTENTO_ENVIO_MS)
                }
            }
        }

        private suspend fun enviarPaquete(g: BluetoothGatt, char: BluetoothGattCharacteristic, paquete: PaqueteMesh): Boolean {
            val bytes = runCatching { json.encodeToString(paquete).toByteArray(Charsets.UTF_8) }.getOrNull()
                ?: return true   // no serializable: descartar (reintentar no lo arreglaría)
            ultimoEnvioMs = System.currentTimeMillis()
            // Una instantánea nueva sustituye a la anterior. Para un giro, GATT confirma
            // la escritura: si falla, el juego puede reintentar ese mismo paso.
            val tipoEscritura = if (esCanalBajaLatencia(paquete.chatId) && !esJuegoLiveTurn(paquete)) {
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            } else {
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            }
            if (!GattFramer.soporta(bytes.size, maxPayload)) return false
            val fragmentos = GattFramer.fragmentar(bytes, maxPayload)
            for (fragmento in fragmentos) {
                val okFrag = gattOpMutex.withLock {
                    val ack = CompletableDeferred<Int>()
                    ackPendiente = ack
                    try {
                        if (!escribir(g, char, fragmento, tipoEscritura)) return@withLock false
                        val status = withTimeoutOrNull(TIMEOUT_ACK_MS) { ack.await() }
                        if (status != BluetoothGatt.GATT_SUCCESS) {
                            Log.w(TAG, "[$mac] Fragmento sin ACK válido (status=$status)")
                            return@withLock false
                        }
                        true
                    } finally {
                        if (ackPendiente === ack) {
                            ackPendiente = null
                        }
                    }
                }
                if (!okFrag) return false
            }
            return true
        }

        private fun esCanalBajaLatencia(chatId: String): Boolean =
            chatId == com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH ||
                chatId == com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH ||
                chatId == com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_ENCUENTROS_MESH ||
                chatId == com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_SENALES_MESH

        /** Todos los fragmentos se serializan esperando onCharacteristicWrite (1 operación GATT en vuelo). */
        @Suppress("DEPRECATION")
        private suspend fun escribir(
            g: BluetoothGatt,
            char: BluetoothGattCharacteristic,
            datos: ByteArray,
            tipoEscritura: Int
        ): Boolean {
            repeat(3) {
                val ok = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        g.writeCharacteristic(char, datos, tipoEscritura) ==
                            BluetoothStatusCodes_SUCCESS
                    } else {
                        char.writeType = tipoEscritura
                        char.value = datos
                        g.writeCharacteristic(char)
                    }
                }.getOrDefault(false)
                if (ok) return true
                delay(50)   // el stack estaba ocupado: reintento breve
            }
            return false
        }
    }

    companion object {
        /** android.bluetooth.BluetoothStatusCodes.SUCCESS (0) sin depender de la clase (API 33). */
        private const val BluetoothStatusCodes_SUCCESS = 0
        private const val MAX_TRAMA_BYTES = 600
        private const val MAX_CLIENTES = 6
        private const val MAX_FALLOS_SEGUIDOS = 8
        private const val MAX_COLA_POR_PEER = 256
        private const val TIMEOUT_ACK_MS = 5_000L
        private const val REINTENTO_ENVIO_MS = 500L
    }
}
