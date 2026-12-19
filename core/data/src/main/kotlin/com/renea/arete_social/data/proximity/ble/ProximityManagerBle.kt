package com.renea.arete_social.data.proximity.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.model.Ubicacion
import com.renea.arete_social.domain.proximity.DetectorProximidad
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.charset.Charset
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow

private const val TAG = "ProximityBLE"

// UUID de servicio dedicado de 16 bits para nodos de AntiRed Social (0xFED0)
// Compatible con paquetes de anuncio legados BLE (límite de 31 bytes)
val ANTIRED_SERVICE_UUID: UUID = UUID.fromString("0000FED0-0000-1000-8000-00805F9B34FB")
val ANTIRED_PARCEL_UUID = ParcelUuid(ANTIRED_SERVICE_UUID)

// Segundo UUID de servicio (0xFED1), exclusivo para el nombre de perfil. Va en un
// paquete de "scan response" separado del anuncio principal porque el ID (16 bytes)
// ya casi llena el límite de 31 bytes del paquete legado: no entran los dos en uno.
val ANTIRED_NOMBRE_SERVICE_UUID: UUID = UUID.fromString("0000FED1-0000-1000-8000-00805F9B34FB")
val ANTIRED_NOMBRE_PARCEL_UUID = ParcelUuid(ANTIRED_NOMBRE_SERVICE_UUID)

private const val VENTANA_EXPIRACION_BLE_MS  = 45_000L
// SEC-04: Límite máximo de dispositivos retenidos en memoria para evitar saturación/DoS en zonas densas
private const val MAX_DISPOSITIVOS_BLE        = 200
private const val TX_POWER_DEFAULT           = -59.0   // Potencia de transmisión promedio medida a 1m
private const val EXPONENTE_PROPAGACION      = 2.0     // Exponente de pérdidas en espacio libre

// §1.1 — Constantes BLE derivadas matemáticamente (sin magic numbers)
// Paquete Scan Response BLE legado: límite absoluto = 31 bytes.
// Overhead por anunciar el UUID128 del servicio de nombre (ANTIRED_NOMBRE_PARCEL_UUID):
//   2 bytes (cabecera AD: longitud + tipo)
//   + 16 bytes (UUID128)
//   + 2 bytes (cabecera AD de datos de servicio: longitud + tipo)
//   = 20 bytes de overhead → quedan 11 bytes para el payload del nombre.
private const val LIMITE_BLE_LEGADO_BYTES    = 31
private const val OVERHEAD_SCAN_RESPONSE_BYTES = 2 + 16 + 2  // AD header + UUID128 + AD data header
private const val MAX_BYTES_NOMBRE           = LIMITE_BLE_LEGADO_BYTES - OVERHEAD_SCAN_RESPONSE_BYTES  // = 11

/**
 * Tiempo en modo LOW_LATENCY antes de bajar a BALANCED para ahorrar batería.
 * 30 s de discovery agresivo son suficientes para encontrar peers cercanos;
 * después BALANCED mantiene el scan activo con menor impacto energético.
 */
private const val DISCOVERY_LATENCY_MS       = 30_000L
private const val REINTENTO_REQUISITOS_MS     = 2_000L

/**
 * Implementación de [DetectorProximidad] basada en Bluetooth Low Energy (BLE).
 *
 * Anuncia la presencia del usuario local (id + nombre de perfil) y escanea en tiempo
 * real otros dispositivos del campus sin necesidad de conexión a Internet ni GPS.
 *
 * ## Modo de escaneo adaptativo (Mejora #8)
 * - Primeros [DISCOVERY_LATENCY_MS] ms: `SCAN_MODE_LOW_LATENCY` (máxima velocidad de discovery).
 * - Después: `SCAN_MODE_BALANCED` (mayor latencia, mucho menor consumo de batería).
 * El scanner se reinicia automáticamente con el nuevo modo al finalizar el periodo inicial.
 *
 * ## truncarUtf8 O(1) (Mejora #9)
 * Reemplaza el bucle O(n²) anterior (drop-one-char + re-encode por iteración) con una
 * codificación directa usando `CharsetEncoder.encode()` con límite de bytes, que opera
 * en tiempo lineal sobre los bytes, no sobre los caracteres.
 *
 * [nombreProveedor] debe devolver el mejor nombre disponible en el momento (lo ideal:
 * el perfil ya cargado; si no, el último recordado localmente).
 */
class ProximityManagerBle(
    private val context: Context,
    private val usuarioIdProveedor: () -> String?,
    private val nombreProveedor: () -> String? = { null },
    private val visibilidadProveedor: () -> com.renea.arete_social.domain.model.Visibilidad = { com.renea.arete_social.domain.model.Visibilidad.VISIBLE },
    private val onDispositivoDetectado: ((String, String?) -> Unit)? = null,
    private val resolverNombreProveedor: ((String) -> String?)? = null,
    private val visibilidadFlujo: kotlinx.coroutines.flow.StateFlow<com.renea.arete_social.domain.model.Visibilidad>? = null,
    private val usuarioIdFlujo: kotlinx.coroutines.flow.StateFlow<String?>? = null
) : DetectorProximidad {

    private val bluetoothManager: BluetoothManager? by lazy {
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    }

    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    private val advertiserScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val discoveryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var advertiserJob: Job? = null
    private var advertiserTimeout: Job? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertiseCallback: AdvertiseCallback? = null
    private var ultimoUsuarioAnunciado: String? = null
    @Volatile private var publicidadActiva = false
    @Volatile private var publicidadIniciandose = false
    @Volatile private var tierActivo = 0

    // §1.2 — true cuando la publicidad con nombre (scan response) o de baja latencia falló
    // y se cayó a un tier de respaldo (BALANCED o LOW_POWER). Se resetea a false cuando
    // una llamada a iniciarPublicidad() tiene éxito con el paquete completo (Tier 1).
    @Volatile private var cayoEnFallback = false

    private val dispositivosDescubiertos = ConcurrentHashMap<String, Dispositivo>()
    private val dispositivosBt = ConcurrentHashMap<String, android.bluetooth.BluetoothDevice>()
    private val paquetesConectables = ConcurrentHashMap<String, Boolean>()
    private val activo = MutableStateFlow(true)
    private val despertaresPublicidad = Channel<Unit>(Channel.CONFLATED)
    private val despertarExpiracion = Channel<Unit>(Channel.CONFLATED)
    private val despertaresEscaneo = Channel<Unit>(Channel.CONFLATED)
    private val estadosLocalesPorUsuario = ConcurrentHashMap<String, Pair<String, Long>>()

    fun obtenerBluetoothDevice(mac: String): android.bluetooth.BluetoothDevice? = dispositivosBt[mac]
    fun permiteConexion(mac: String): Boolean = paquetesConectables[mac] == true

    fun iniciar() {
        activo.value = true
    }

    @SuppressLint("MissingPermission")
    fun registrarPresenciaVerificada(usuarioId: String, dispositivo: android.bluetooth.BluetoothDevice) {
        if (!activo.value) return
        val mac = dispositivo.address
        if (!dispositivosDescubiertos.containsKey(mac)) {
            dispositivosDescubiertos[mac] = Dispositivo(
                id = usuarioId, nombre = resolverNombreProveedor?.invoke(usuarioId) ?: "Cargando…",
                señal = null, ultimaConexion = System.currentTimeMillis(), usuarioId = usuarioId,
                distanciaMetros = null, macAddress = mac
            )
            dispositivosBt[mac] = dispositivo
            limpiarDispositivosExpirados()
            emisorDescubrimiento?.trySend(dispositivosDescubiertos.values.toList())
            onDispositivoDetectado?.invoke(usuarioId, null)
            despertarExpiracion.trySend(Unit)
        } else {
            dispositivosDescubiertos.computeIfPresent(mac) { _, previo -> previo.copy(ultimaConexion = System.currentTimeMillis()) }
        }
    }

    private fun tienePermisosBle(): Boolean {
        val hasLocation = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val scan      = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN)      == PackageManager.PERMISSION_GRANTED
            val advertise = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
            val connect   = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT)   == PackageManager.PERMISSION_GRANTED
            return scan && advertise && connect && hasLocation
        }
        return hasLocation
    }

    override fun ubicacionPropia(): Flow<Ubicacion> = emptyFlow()

    @SuppressLint("MissingPermission")
    fun actualizarVisibilidad() {
        if (visibilidadProveedor() == com.renea.arete_social.domain.model.Visibilidad.INVISIBLE) {
            detenerPublicidad()
        } else {
            iniciarPublicidad()
        }
    }

    @Synchronized
    @SuppressLint("MissingPermission")
    private fun iniciarPublicidad() {
        val adapter = bluetoothAdapter ?: return
        if (!activo.value || !tienePermisosBle() || !adapter.isEnabled) return

        // H-03: si el modo es INVISIBLE, detener de inmediato cualquier anuncio para
        // evitar fugar el ID de usuario estable y el nombre por radiofrecuencia BLE
        if (visibilidadProveedor() == com.renea.arete_social.domain.model.Visibilidad.INVISIBLE) {
            detenerPublicidad()
            return
        }

        val usuarioId = usuarioIdProveedor() ?: return
        if (advertiser != null && advertiseCallback != null && ultimoUsuarioAnunciado == usuarioId &&
            (publicidadActiva || publicidadIniciandose) && !cayoEnFallback
        ) {
            return
        }

        publicidadIniciandose = true
        advertiserJob?.cancel()
        advertiserJob = advertiserScope.launch {
            detenerPublicidadInterno()
            publicidadIniciandose = true
            // Pausa de enfriamiento (300 ms) para que el daemon Bluetooth de Android libere el slot en HAL
            delay(300)
            ejecutarTierPublicidad(usuarioId, tier = 1)
        }
    }

    private data class PaquetesPublicidad(
        val settings: AdvertiseSettings,
        val data: AdvertiseData,
        val scanResponse: AdvertiseData?
    )

    private fun construirPaquetesTier(usuarioId: String, tier: Int): PaquetesPublicidad {
        // Empaquetar el ID de usuario en bytes binarios con cabecera de tipo (17 bytes total para UUIDs)
        val dataBytes = when {
            usuarioId.startsWith("invitado-local-") -> {
                val uuidPart = usuarioId.removePrefix("invitado-local-")
                runCatching {
                    val uuid = UUID.fromString(uuidPart)
                    java.nio.ByteBuffer.allocate(17)
                        .put(0x02.toByte()) // Tipo 0x02: UUID sintético de invitado local
                        .putLong(uuid.mostSignificantBits)
                        .putLong(uuid.leastSignificantBits)
                        .array()
                }.getOrElse {
                    val raw = usuarioId.toByteArray(Charsets.UTF_8)
                    val len = minOf(raw.size, 16)
                    java.nio.ByteBuffer.allocate(1 + len)
                        .put(0x03.toByte())
                        .put(raw, 0, len)
                        .array()
                }
            }
            usuarioId.startsWith("usuario-local-") -> {
                val uuidPart = usuarioId.removePrefix("usuario-local-")
                runCatching {
                    val uuid = UUID.fromString(uuidPart)
                    java.nio.ByteBuffer.allocate(17)
                        .put(0x04.toByte()) // Tipo 0x04: UUID de usuario local
                        .putLong(uuid.mostSignificantBits)
                        .putLong(uuid.leastSignificantBits)
                        .array()
                }.getOrElse {
                    val raw = usuarioId.toByteArray(Charsets.UTF_8)
                    val len = minOf(raw.size, 16)
                    java.nio.ByteBuffer.allocate(1 + len)
                        .put(0x03.toByte())
                        .put(raw, 0, len)
                        .array()
                }
            }
            else -> {
                runCatching {
                    val uuid = UUID.fromString(usuarioId)
                    java.nio.ByteBuffer.allocate(17)
                        .put(0x01.toByte()) // Tipo 0x01: UUID binario estándar (16 bytes)
                        .putLong(uuid.mostSignificantBits)
                        .putLong(uuid.leastSignificantBits)
                        .array()
                }.getOrElse {
                    val raw = usuarioId.toByteArray(Charsets.UTF_8)
                    val len = minOf(raw.size, 16)
                    java.nio.ByteBuffer.allocate(1 + len)
                        .put(0x03.toByte()) // Tipo 0x03: Texto plano UTF-8
                        .put(raw, 0, len)
                        .array()
                }
            }
        }

        // Paquete principal: 28 bytes (Flags: 3B + ServiceUuid: 4B + ServiceData: 21B) <= límite 31B legado.
        val data = AdvertiseData.Builder()
            .addServiceUuid(ANTIRED_PARCEL_UUID)
            .addServiceData(ANTIRED_PARCEL_UUID, dataBytes)
            .setIncludeDeviceName(false)
            .build()

        // Paquete separado (scan response) con el nombre de perfil truncado a bytes UTF-8 completos.
        // NOTA: Solo en Tier ≥ 2: en Tier 1 con LOW_LATENCY + scan response, el stack BLE interno
        // genera "vendorInterval invalid: 0" en chips modernos (Motorola Edge 50, Dimensity, etc.)
        // y el callback onStartSuccess/onStartFailure nunca llega → el dispositivo queda mudo (sin advertise).
        // El nombre sigue disponible por GATT una vez conectados.
        val nombreBytes = nombreProveedor()
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { truncarUtf8(it, MAX_BYTES_NOMBRE) }

        val scanResponse = if (tier >= 2 && nombreBytes != null) {
            AdvertiseData.Builder()
                .addServiceData(ANTIRED_NOMBRE_PARCEL_UUID, nombreBytes)
                .setIncludeDeviceName(false)
                .build()
        } else {
            null
        }

        val settings = when (tier) {
            1 -> AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                .setConnectable(true)
                .setTimeout(0)
                .build()
            2 -> AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                .setConnectable(true)
                .setTimeout(0)
                .build()
            3 -> AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
                .setConnectable(true)
                .setTimeout(0)
                .build()
            else -> AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_LOW)
                .setConnectable(false)
                .setTimeout(0)
                .build()
        }

        return PaquetesPublicidad(settings, data, scanResponse)
    }

    @SuppressLint("MissingPermission")
    private fun ejecutarTierPublicidad(usuarioId: String, tier: Int) {
        val adapter = bluetoothAdapter ?: run {
            publicidadIniciandose = false
            return
        }
        if (!activo.value || !tienePermisosBle() || !adapter.isEnabled ||
            visibilidadProveedor() == com.renea.arete_social.domain.model.Visibilidad.INVISIBLE
        ) {
            publicidadIniciandose = false
            return
        }

        // Diagnóstico para dispositivos de gama baja: chips económicos sin soporte publicitario
        if (!adapter.isMultipleAdvertisementSupported) {
            Log.w(TAG, "Hardware BLE: isMultipleAdvertisementSupported = false. El dispositivo opera en modo recepción/escaneo.")
        }
        val adv = adapter.bluetoothLeAdvertiser ?: run {
            Log.w(TAG, "Hardware BLE: bluetoothLeAdvertiser es null. Anuncio omitido; solo recepción BLE activa.")
            publicidadIniciandose = false
            return
        }
        advertiser = adv

        val (settings, data, scanResponse) = construirPaquetesTier(usuarioId, tier)

        lateinit var callback: AdvertiseCallback
        callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                if (advertiseCallback !== callback || !activo.value) return
                advertiserTimeout?.cancel()
                Log.d(TAG, "Publicidad BLE iniciada exitosamente (Tier $tier) para $usuarioId")
                publicidadActiva = true
                publicidadIniciandose = false
                ultimoUsuarioAnunciado = usuarioId
                tierActivo = tier
                cayoEnFallback = (tier > 1)
                despertaresPublicidad.trySend(Unit)
            }

            override fun onStartFailure(errorCode: Int) {
                if (advertiseCallback !== callback || !activo.value) return
                advertiserTimeout?.cancel()
                val errorMsg = when (errorCode) {
                    ADVERTISE_FAILED_DATA_TOO_LARGE -> "ADVERTISE_FAILED_DATA_TOO_LARGE (1)"
                    ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "ADVERTISE_FAILED_TOO_MANY_ADVERTISERS (2)"
                    ADVERTISE_FAILED_ALREADY_STARTED -> "ADVERTISE_FAILED_ALREADY_STARTED (3)"
                    ADVERTISE_FAILED_INTERNAL_ERROR -> "ADVERTISE_FAILED_INTERNAL_ERROR (4)"
                    ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "ADVERTISE_FAILED_FEATURE_UNSUPPORTED (5)"
                    else -> "código desconocido: $errorCode"
                }
                Log.e(TAG, "Publicidad BLE Tier $tier falló ($errorMsg)")
                publicidadActiva = false
                cayoEnFallback = true
                despertaresPublicidad.trySend(Unit)

                if (errorCode == ADVERTISE_FAILED_FEATURE_UNSUPPORTED) {
                    Log.w(TAG, "Hardware BLE no soporta anuncios (FEATURE_UNSUPPORTED). Abortando tiers adicionales.")
                    publicidadIniciandose = false
                    return
                }

                if (tier < 4) {
                    advertiserJob?.cancel()
                    advertiserJob = advertiserScope.launch {
                        runCatching { adv.stopAdvertising(callback) }
                        delay(350) // Pausa para que MediaTek/Xiaomi libere el set de publicidad
                        ejecutarTierPublicidad(usuarioId, tier + 1)
                    }
                } else {
                    publicidadIniciandose = false
                    Log.e(TAG, "Todos los tiers de publicidad BLE fallaron para $usuarioId")
                }
            }
        }
        advertiseCallback = callback
        advertiserTimeout?.cancel()
        advertiserTimeout = advertiserScope.launch {
            delay(2_000L)
            if (advertiseCallback === callback && publicidadIniciandose && activo.value) {
                advertiseCallback = null
                runCatching { adv.stopAdvertising(callback) }
                if (tier < 4) {
                    delay(350L)
                    ejecutarTierPublicidad(usuarioId, tier + 1)
                } else {
                    publicidadIniciandose = false
                    despertaresPublicidad.trySend(Unit)
                }
            }
        }

        runCatching {
            Log.d(TAG, "Invocando startAdvertising Tier $tier (conScanResponse=${scanResponse != null})...")
            if (scanResponse != null) {
                adv.startAdvertising(settings, data, scanResponse, callback)
            } else {
                adv.startAdvertising(settings, data, callback)
            }
        }.onFailure { e ->
            Log.e(TAG, "Fallo al invocar startAdvertising Tier $tier: ${e.message}", e)
            if (tier < 4) {
                advertiserJob?.cancel()
                advertiserJob = advertiserScope.launch {
                    delay(350)
                    ejecutarTierPublicidad(usuarioId, tier + 1)
                }
            } else {
                publicidadIniciandose = false
                despertaresPublicidad.trySend(Unit)
            }
        }
    }

    /**
     * Trunca [texto] a lo sumo [maxBytes] en codificación UTF-8 sin partir caracteres
     * multi-byte a la mitad.
     *
     * ## Implementación O(1) (respecto al nº de caracteres del string)
     * Usa `CharsetEncoder.encode(CharBuffer)` con un `ByteBuffer` de capacidad [maxBytes].
     * El encoder rellena el buffer hasta el límite y corta en el límite de código-punto
     * más cercano, devolviendo sólo los bytes válidos. Sin bucles de re-encoding.
     */
    private fun truncarUtf8(texto: String, maxBytes: Int): ByteArray {
        val encoder = Charset.forName("UTF-8").newEncoder()
        val buffer  = java.nio.ByteBuffer.allocate(maxBytes)
        val result  = encoder.encode(java.nio.CharBuffer.wrap(texto), buffer, true)
        // CoderResult puede ser OVERFLOW (truncado) o UNDERFLOW (cupó entero) — ambos válidos aquí
        buffer.flip()
        return ByteArray(buffer.remaining()).also { buffer.get(it) }
    }

    @Synchronized
    @SuppressLint("MissingPermission")
    private fun detenerPublicidad() {
        advertiserJob?.cancel()
        advertiserJob = null
        detenerPublicidadInterno()
    }

    @SuppressLint("MissingPermission")
    private fun detenerPublicidadInterno() {
        advertiserTimeout?.cancel()
        advertiserTimeout = null
        runCatching {
            advertiseCallback?.let { advertiser?.stopAdvertising(it) }
        }
        advertiseCallback = null
        advertiser        = null
        ultimoUsuarioAnunciado = null
        publicidadActiva  = false
        publicidadIniciandose = false
        tierActivo        = 0
        despertaresPublicidad.trySend(Unit)
    }

    @Volatile
    private var emisorDescubrimiento: kotlinx.coroutines.channels.SendChannel<List<Dispositivo>>? = null

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val flujoCompartido: SharedFlow<List<Dispositivo>> by lazy {
        activo.flatMapLatest { vigente ->
            if (vigente) crearFlujoDescubrimiento() else kotlinx.coroutines.flow.flowOf(emptyList())
        }.shareIn(
            scope = discoveryScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 2_000L, replayExpirationMillis = 0L),
            replay = 1
        )
    }

    override fun descubrir(): Flow<List<Dispositivo>> = flujoCompartido

    @SuppressLint("MissingPermission")
    private fun crearFlujoDescubrimiento(): Flow<List<Dispositivo>> = callbackFlow {
        emisorDescubrimiento = channel
        // Emisión inicial inmediata para no bloquear a combine() en ProximityManagerHibrido
        trySend(emptyList())

        val despertaresRequisitos = Channel<Unit>(Channel.CONFLATED)
        val receptorRequisitos = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    BluetoothAdapter.ACTION_STATE_CHANGED,
                    android.location.LocationManager.PROVIDERS_CHANGED_ACTION -> {
                        despertaresRequisitos.trySend(Unit)
                        despertaresPublicidad.trySend(Unit)
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receptorRequisitos,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED
        )
        ContextCompat.registerReceiver(
            context,
            receptorRequisitos,
            IntentFilter(android.location.LocationManager.PROVIDERS_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        val cicloVisible = ProcessLifecycleOwner.get().lifecycle.currentStateFlow
            .map { it.isAtLeast(Lifecycle.State.STARTED) }
            .distinctUntilChanged()
        launch {
            cicloVisible.collect {
                despertaresRequisitos.trySend(Unit)
                despertaresPublicidad.trySend(Unit)
            }
        }
        usuarioIdFlujo?.let { flujo ->
            launch {
                flujo.collect {
                    despertaresRequisitos.trySend(Unit)
                    despertaresPublicidad.trySend(Unit)
                }
            }
        }

        // Esperar (sin terminar el flujo) a que existan: sesión (id para anunciar), permisos y
        // Bluetooth encendido. Con flujo compartido, solo existe una única instancia activa de
        // escáner y publicidad BLE para toda la app.
        var adapter = bluetoothAdapter
        var scanner: BluetoothLeScanner? = if (tienePermisosBle()) adapter?.bluetoothLeScanner else null
        var avisado = false
        var esperaRequisitos = REINTENTO_REQUISITOS_MS
        try {
            while (!tienePermisosBle() || adapter == null || !adapter.isEnabled || scanner == null ||
                !com.renea.arete_social.util.GestorCompatibilidadFabricantes.estaUbicacionHabilitada(context) ||
                usuarioIdProveedor() == null
            ) {
                if (!avisado) {
                    val ubiActiva = com.renea.arete_social.util.GestorCompatibilidadFabricantes.estaUbicacionHabilitada(context)
                    Log.d(TAG, "BLE en espera: adaptador=${adapter != null}, scanner=${scanner != null}, permisos=${tienePermisosBle()}, ubicación=$ubiActiva")
                    avisado = true
                }
                // Despertar por eventos del sistema/sesión; el respaldo crece hasta 60 s.
                withTimeoutOrNull(esperaRequisitos) { despertaresRequisitos.receive() }
                esperaRequisitos = (esperaRequisitos * 2).coerceAtMost(60_000L)
                adapter = bluetoothAdapter
                scanner = if (tienePermisosBle()) adapter?.bluetoothLeScanner else null
            }
        } finally {
            runCatching { context.unregisterReceiver(receptorRequisitos) }
        }

        Log.d(TAG, "Requisitos BLE cumplidos. Iniciando publicidad y escáner...")
        iniciarPublicidad()
        val scannerListo = scanner

        // ── Escaneo por filtro de servicio AntiRed (0xFED0) ──────────────────────────
        // El filtro de servicio permite conservar el escaneo cuando se apaga la pantalla.
        val filtros = listOf(
            ScanFilter.Builder().setServiceUuid(ANTIRED_PARCEL_UUID).build()
        )
        val filtrosActuales = filtros

        val settingsAgresivos = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0L)
            .build()

        // Referencia mutable a los settings activos para que el backoff de onScanFailed
        // siempre use el mismo modo que estaba vigente cuando el scanner murió.
        var settingsActivos: ScanSettings = settingsAgresivos
        var ultimaEmisionScanMs = 0L

        // Contador de reintentos activos: evita acumular corrutinas paralelas si el
        // throttle dispara onScanFailed varias veces antes de que el backoff expire.
        var reintentosActivosScan = 0
        lateinit var scanCallback: ScanCallback

        scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                result?.let { procesarResultadoScan(it) }
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>?) {
                results?.forEach { procesarResultadoScan(it) }
            }

            override fun onScanFailed(errorCode: Int) {
                // errorCode 1 = SCAN_FAILED_ALREADY_STARTED (inofensivo, ignorar)
                if (errorCode == 1) {
                    Log.d(TAG, "Escaneo BLE: ya estaba iniciado (errorCode=1), ignorando")
                    return
                }
                Log.e(TAG, "Escaneo BLE fallido (código: $errorCode) — programando reintento con backoff")
                if (reintentosActivosScan > 0) return  // ya hay un reintento pendiente
                reintentosActivosScan++
                launch {
                    // Backoff exponencial: 5 s, 10 s, 20 s … máximo 60 s
                    var esperaMs = 5_000L
                    val esperaMaxMs = 60_000L
                    var intentos = 0
                    while (isActive) {
                        delay(esperaMs)
                        val sc = bluetoothAdapter?.bluetoothLeScanner
                        if (sc == null || bluetoothAdapter?.isEnabled != true) {
                            Log.d(TAG, "BLE aún no disponible en reintento de scan, esperando ${esperaMs}ms más")
                        } else {
                            runCatching { sc.stopScan(scanCallback) }
                            val r = runCatching { sc.startScan(filtrosActuales, settingsActivos, scanCallback) }
                            if (r.isSuccess) {
                                Log.d(TAG, "Escaneo BLE recuperado tras $intentos reintento(s) (backoff=${esperaMs}ms, filtros=${filtrosActuales.size})")
                                break
                            } else {
                                Log.e(TAG, "Reintento de scan fallido: ${r.exceptionOrNull()?.message}")
                            }
                        }
                        intentos++
                        esperaMs = minOf(esperaMs * 2, esperaMaxMs)
                    }
                    reintentosActivosScan--
                }
            }

            private fun procesarResultadoScan(result: ScanResult) {
                val record = result.scanRecord
                val serviceData = record?.getServiceData(ANTIRED_PARCEL_UUID)
                    ?: record?.serviceData?.entries?.firstOrNull { it.key.uuid == ANTIRED_SERVICE_UUID }?.value
                val nombreData  = record?.getServiceData(ANTIRED_NOMBRE_PARCEL_UUID)
                    ?: record?.serviceData?.entries?.firstOrNull { it.key.uuid == ANTIRED_NOMBRE_SERVICE_UUID }?.value
                val tieneUuid   = record?.serviceUuids?.any { it.uuid == ANTIRED_SERVICE_UUID } == true ||
                                  record?.serviceData?.keys?.any { it.uuid == ANTIRED_SERVICE_UUID } == true

                // Ignorar dispositivos que no contengan firmas de AntiRed Social
                if (serviceData == null && nombreData == null && !tieneUuid) {
                    return
                }

                val usuarioId = serviceData?.let { bytes ->
                    when {
                        bytes.size == 17 && bytes[0] == 0x01.toByte() -> {
                            val buffer = java.nio.ByteBuffer.wrap(bytes, 1, 16)
                            UUID(buffer.long, buffer.long).toString()
                        }
                        bytes.size == 17 && bytes[0] == 0x02.toByte() -> {
                            val buffer = java.nio.ByteBuffer.wrap(bytes, 1, 16)
                            "invitado-local-${UUID(buffer.long, buffer.long)}"
                        }
                        bytes.size == 17 && bytes[0] == 0x04.toByte() -> {
                            val buffer = java.nio.ByteBuffer.wrap(bytes, 1, 16)
                            "usuario-local-${UUID(buffer.long, buffer.long)}"
                        }
                        bytes.size in 2..21 && bytes[0] == 0x03.toByte() -> {
                            val str = String(bytes, 1, bytes.size - 1, Charsets.UTF_8).trim()
                            if (str.length >= 3 && str.all { it.isLetterOrDigit() || it in "-_." }) str else null
                        }
                        bytes.size == 16 -> {
                            val str = String(bytes, Charsets.UTF_8).trim()
                            if (str.startsWith("invita") && str.length >= 8) {
                                str
                            } else {
                                runCatching {
                                    val buffer = java.nio.ByteBuffer.wrap(bytes)
                                    UUID(buffer.long, buffer.long).toString()
                                }.getOrNull()
                            }
                        }
                        else -> null
                    }
                }
                val miUsuarioId = usuarioIdProveedor()

                // Filtrar el propio dispositivo para no detectarse a sí mismo
                if (usuarioId != null && miUsuarioId != null) {
                    val u1 = usuarioId.replace("-", "").trim().lowercase()
                    val u2 = miUsuarioId.replace("-", "").trim().lowercase()
                    if (u1 == u2) {
                        return
                    }
                }

                val deviceAddress      = result.device?.address ?: return
                val rssi               = result.rssi
                val distanciaEstimada  = calcularDistanciaRssi(rssi)

                // Fusión por MAC: si el paquete principal (0xFED0) y el scan response (0xFED1)
                // llegan por separado (frecuente en Android/MediaTek), se combinan de forma atómica.
                val existente = dispositivosDescubiertos[deviceAddress]
                    ?: dispositivosDescubiertos.values.firstOrNull { it.macAddress == deviceAddress }

                val usuarioIdFinal = usuarioId ?: existente?.usuarioId
                val idFinal        = usuarioIdFinal ?: deviceAddress

                val nombreAnunciado = nombreData
                    ?.let { String(it, Charsets.UTF_8).trim() }
                    ?.takeIf { it.isNotEmpty() }

                val nombreFinal = nombreAnunciado
                    ?: (if (existente?.nombre != null && existente.nombre != "Cargando…" && existente.nombre != "Alguien") existente.nombre else null)
                    ?: resolverNombreProveedor?.invoke(idFinal)?.takeIf { it.isNotBlank() && it != "Alguien" }
                    ?: result.scanRecord?.deviceName
                    ?: "Cargando…"

                onDispositivoDetectado?.invoke(idFinal, nombreAnunciado)

                val ubicacionPrevia = existente?.ubicacion
                    ?: (if (usuarioIdFinal != null) dispositivosDescubiertos.values.firstOrNull { it.usuarioId == usuarioIdFinal }?.ubicacion else null)

                val ahoraMs = System.currentTimeMillis()
                // ⚠️ Bug fix: se eliminó el fallback a dispositivosDescubiertos porque restauraba
                // el estado anterior del peer incluso después de que fue limpiado en actualizarEstadoDispositivo(),
                // haciendo que la segunda actualización de estado (p.ej. borrado) no se propagara.
                val estadoPrevioPar = usuarioIdFinal?.let { estadosLocalesPorUsuario[it] }
                    ?: estadosLocalesPorUsuario[deviceAddress]
                val estadoVigente = estadoPrevioPar?.first?.takeIf { estadoPrevioPar.second > ahoraMs }

                val dispositivo = Dispositivo(
                    id              = idFinal,
                    nombre          = nombreFinal,
                    señal           = rssi,
                    ultimaConexion  = ahoraMs,
                    usuarioId       = usuarioIdFinal,
                    distanciaMetros = (distanciaEstimada * 10.0).toInt() / 10.0, // 1 decimal
                    ubicacion       = ubicacionPrevia,
                    macAddress      = deviceAddress,   // Dirección MAC necesaria para conexiones RFCOMM/GATT
                    estadoMichi     = estadoVigente,
                    estadoMichiHasta = estadoPrevioPar?.second
                )

                // Guardar siempre indexado por MAC física para evitar duplicados entre paquetes principales y scan response
                val esNuevo = !dispositivosDescubiertos.containsKey(deviceAddress)
                dispositivosDescubiertos[deviceAddress] = dispositivo
                result.device?.let { dispositivosBt[deviceAddress] = it }
                if (serviceData != null) paquetesConectables[deviceAddress] = result.isConnectable
                // Los paquetes repetidos solo renuevan la vigencia. La limpieza ya tiene su alarma.
                if (esNuevo) {
                    limpiarDispositivosExpirados()
                    despertarExpiracion.trySend(Unit)
                }
                val ahoraMsEmision = System.currentTimeMillis()
                if (esNuevo || ahoraMsEmision - ultimaEmisionScanMs >= 400L) {
                    ultimaEmisionScanMs = ahoraMsEmision
                    trySend(dispositivosDescubiertos.values.toList())
                }
            }
        }

        runCatching {
            scannerListo.startScan(filtrosActuales, settingsAgresivos, scanCallback)
            Log.d(TAG, "Escaneo BLE iniciado en modo LOW_LATENCY con filtro 0xFED0 (filtros=${filtrosActuales.size})")
        }.onFailure {
            Log.e(TAG, "Error al iniciar escaneo BLE: ${it.message}")
        }

        // Mantener escaneo filtrado y rápido con la app visible, aunque se haya abierto antes que el par.
        launch {
            delay(DISCOVERY_LATENCY_MS)
            val settingsBalanceados = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
                .setReportDelay(0L)
                .build()
            val observadorVisible = launch {
                cicloVisible.collect { despertaresEscaneo.trySend(Unit) }
            }
            try {
                var ultimoCambio = 0L
                while (isActive) {
                    val visible = ProcessLifecycleOwner.get().lifecycle.currentState
                        .isAtLeast(Lifecycle.State.STARTED)
                    val deseado = if (visible) settingsAgresivos else settingsBalanceados
                    if (settingsActivos !== deseado) {
                        val ahora = android.os.SystemClock.elapsedRealtime()
                        val restante = 6_000L - (ahora - ultimoCambio)
                        if (restante > 0L) {
                            withTimeoutOrNull(restante) { despertaresEscaneo.receive() }
                            continue
                        }
                        val actual = if (tienePermisosBle()) bluetoothAdapter?.bluetoothLeScanner else null
                        if (actual == null) {
                            despertaresEscaneo.receive()
                            continue
                        }
                        ultimoCambio = ahora
                        runCatching {
                            actual.stopScan(scanCallback)
                            actual.startScan(filtrosActuales, deseado, scanCallback)
                            settingsActivos = deseado
                        }
                    }
                    // Sin cambio de estado, esperar un evento de ciclo de vida o Bluetooth.
                    despertaresEscaneo.receive()
                }
            } finally {
                observadorVisible.cancel()
            }
        }

        // Reanudación automática si el usuario enciende/apaga Bluetooth o la Ubicación del sistema
        val receptorBt = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    BluetoothAdapter.ACTION_STATE_CHANGED -> {
                        val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                        despertaresEscaneo.trySend(Unit)
                        despertaresPublicidad.trySend(Unit)
                        if (state == BluetoothAdapter.STATE_ON) {
                            Log.d(TAG, "Bluetooth reactivado por el sistema: reiniciando publicidad y escáner")
                            if (com.renea.arete_social.util.GestorCompatibilidadFabricantes.estaUbicacionHabilitada(context)) {
                                iniciarPublicidad()
                                val nuevoScanner = bluetoothAdapter?.bluetoothLeScanner
                                if (nuevoScanner != null) {
                                    runCatching { nuevoScanner.stopScan(scanCallback) }
                                    runCatching { nuevoScanner.startScan(filtrosActuales, settingsActivos, scanCallback) }
                                }
                            }
                        } else if (state == BluetoothAdapter.STATE_OFF) {
                            Log.d(TAG, "Bluetooth desactivado por el sistema: limpiando dispositivos")
                            detenerPublicidad()
                            dispositivosDescubiertos.clear()
                            despertarExpiracion.trySend(Unit)
                            trySend(emptyList())
                        }
                    }
                    android.location.LocationManager.PROVIDERS_CHANGED_ACTION -> {
                        despertaresEscaneo.trySend(Unit)
                        despertaresPublicidad.trySend(Unit)
                        val adapterActual = bluetoothAdapter
                        if (adapterActual != null && adapterActual.isEnabled && tienePermisosBle() &&
                            com.renea.arete_social.util.GestorCompatibilidadFabricantes.estaUbicacionHabilitada(context)
                        ) {
                            Log.d(TAG, "Ubicación del sistema reactivada: reiniciando escáner BLE")
                            iniciarPublicidad()
                            val nuevoScanner = adapterActual.bluetoothLeScanner
                            if (nuevoScanner != null) {
                                runCatching { nuevoScanner.stopScan(scanCallback) }
                                runCatching { nuevoScanner.startScan(filtrosActuales, settingsActivos, scanCallback) }
                            }
                        }
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receptorBt,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED
        )
        ContextCompat.registerReceiver(
            context,
            receptorBt,
            IntentFilter(android.location.LocationManager.PROVIDERS_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        // Limpieza por vencimiento de dispositivos BLE (despierta solo en la próxima fecha límite).
        launch {
            while (isActive) {
                val ahora = System.currentTimeMillis()
                val venceDispositivo = dispositivosDescubiertos.values
                    .minOfOrNull { it.ultimaConexion + VENTANA_EXPIRACION_BLE_MS }
                val venceEstado = estadosLocalesPorUsuario.values.minOfOrNull { it.second }
                val vencimiento = listOfNotNull(venceDispositivo, venceEstado).minOrNull()
                if (vencimiento == null) {
                    despertarExpiracion.receive()
                    continue
                }
                val espera = vencimiento - ahora + 1L
                if (espera > 0L) {
                    withTimeoutOrNull(espera) { despertarExpiracion.receive() }
                    continue
                }
                if (limpiarDispositivosExpirados()) {
                    trySend(dispositivosDescubiertos.values.toList())
                } else {
                    withTimeoutOrNull(1_000L) { despertarExpiracion.receive() }
                }
            }
        }

        // §1.2 y H-03 — Reacción a visibilidad y reintento de publicidad con nombre.
        val flujoVisibilidad = visibilidadFlujo
        if (flujoVisibilidad != null) {
            launch {
                var ultimaVisibilidad = visibilidadProveedor()
                flujoVisibilidad.collect { visActual ->
                    if (visActual != ultimaVisibilidad) {
                        ultimaVisibilidad = visActual
                        Log.d(TAG, "Cambio de visibilidad detectado en BLE: $visActual")
                        if (visActual == com.renea.arete_social.domain.model.Visibilidad.INVISIBLE) {
                            detenerPublicidad()
                        } else {
                            iniciarPublicidad()
                        }
                        despertaresPublicidad.trySend(Unit)
                    }
                }
            }
        } else {
            // Respaldo para usos sin flujo de visibilidad (sondeo lento).
            launch {
                val INTERVALO_CHECK_MS = 5_000L
                var ultimaVisibilidad = visibilidadProveedor()
                while (isActive) {
                    delay(INTERVALO_CHECK_MS)
                    val visActual = visibilidadProveedor()
                    if (visActual != ultimaVisibilidad) {
                        ultimaVisibilidad = visActual
                        Log.d(TAG, "Cambio de visibilidad detectado en BLE: $visActual")
                        if (visActual == com.renea.arete_social.domain.model.Visibilidad.INVISIBLE) {
                            detenerPublicidad()
                        } else {
                            iniciarPublicidad()
                        }
                        despertaresPublicidad.trySend(Unit)
                    }
                }
            }
        }
        launch {
            var proximoReintento: Long? = null
            while (isActive) {
                val visible = visibilidadProveedor() != com.renea.arete_social.domain.model.Visibilidad.INVISIBLE
                val listo = visible && tienePermisosBle() && bluetoothAdapter?.isEnabled == true &&
                    usuarioIdProveedor() != null
                if (publicidadActiva || publicidadIniciandose || !listo) {
                    proximoReintento = null
                    despertaresPublicidad.receive()
                    continue
                }
                val ahora = android.os.SystemClock.elapsedRealtime()
                val objetivo = proximoReintento ?: (ahora + 60_000L).also { proximoReintento = it }
                if (objetivo > ahora) {
                    withTimeoutOrNull(objetivo - ahora) { despertaresPublicidad.receive() }
                    continue
                }
                proximoReintento = null
                Log.d(TAG, "Reintentando publicidad BLE óptima (cayoEnFallback=$cayoEnFallback, activa=$publicidadActiva)...")
                iniciarPublicidad()
            }
        }

        awaitClose {
            if (emisorDescubrimiento === channel) emisorDescubrimiento = null
            runCatching { context.unregisterReceiver(receptorBt) }
            runCatching { (bluetoothAdapter?.bluetoothLeScanner ?: scannerListo).stopScan(scanCallback) }
            detenerPublicidad()
            dispositivosDescubiertos.clear()
            Log.d(TAG, "Escaneo BLE detenido")
        }
    }

    private fun coincideDispositivo(disp: Dispositivo, idOMac: String): Boolean {
        if (idOMac.isBlank()) return false
        val targetNorm = idOMac.replace("-", "").trim().lowercase()
        val sinPrefijo = when {
            idOMac.startsWith("invitado-local-") -> idOMac.removePrefix("invitado-local-")
            idOMac.startsWith("usuario-local-")  -> idOMac.removePrefix("usuario-local-")
            else -> null
        }
        val rawId = (sinPrefijo ?: idOMac).trim()
        val rawNorm = rawId.replace("-", "").lowercase()
        val idInvitado = "invitado-local-$rawId"
        val idUsuario  = "usuario-local-$rawId"

        return disp.id.equals(idOMac, ignoreCase = true) ||
            disp.id.equals(rawId, ignoreCase = true) ||
            disp.id.equals(idInvitado, ignoreCase = true) ||
            disp.id.equals(idUsuario, ignoreCase = true) ||
            disp.usuarioId?.equals(idOMac, ignoreCase = true) == true ||
            disp.usuarioId?.equals(rawId, ignoreCase = true) == true ||
            disp.usuarioId?.equals(idInvitado, ignoreCase = true) == true ||
            disp.usuarioId?.equals(idUsuario, ignoreCase = true) == true ||
            disp.macAddress?.equals(idOMac, ignoreCase = true) == true ||
            disp.macAddress?.equals(rawId, ignoreCase = true) == true ||
            (rawNorm.isNotEmpty() && (
                disp.id.replace("-", "").trim().lowercase() == rawNorm ||
                disp.usuarioId?.replace("-", "")?.trim()?.lowercase() == rawNorm ||
                disp.macAddress?.replace("-", "")?.trim()?.lowercase() == rawNorm
            )) ||
            (targetNorm.isNotEmpty() && (
                disp.id.replace("-", "").trim().lowercase() == targetNorm ||
                disp.usuarioId?.replace("-", "")?.trim()?.lowercase() == targetNorm ||
                disp.macAddress?.replace("-", "")?.trim()?.lowercase() == targetNorm
            ))
    }

    fun actualizarUbicacionDispositivo(idOMac: String, ubicacion: Ubicacion, macAlternativa: String? = null) {
        val ahora = System.currentTimeMillis()
        var modificado = false
        dispositivosDescubiertos.forEach { (key, disp) ->
            if (coincideDispositivo(disp, idOMac) || (macAlternativa != null && coincideDispositivo(disp, macAlternativa))) {
                dispositivosDescubiertos[key] = disp.copy(
                    ubicacion = ubicacion,
                    ultimaConexion = ahora
                )
                modificado = true
            }
        }
        if (modificado) {
            limpiarDispositivosExpirados()
            emisorDescubrimiento?.trySend(dispositivosDescubiertos.values.toList())
        }
    }

    override fun actualizarEstadoDispositivo(idOMac: String, estado: String?, vence: Long?) {
        val ahora = System.currentTimeMillis()
        var modificado = false
        val targetNorm = idOMac.replace("-", "").trim().lowercase()
        val sinPrefijo = when {
            idOMac.startsWith("invitado-local-") -> idOMac.removePrefix("invitado-local-")
            idOMac.startsWith("usuario-local-")  -> idOMac.removePrefix("usuario-local-")
            else -> null
        }
        val rawId = (sinPrefijo ?: idOMac).trim()
        val rawNorm = rawId.replace("-", "").lowercase()
        val idInvitado = "invitado-local-$rawId"
        val idUsuario  = "usuario-local-$rawId"

        dispositivosDescubiertos.forEach { (key, disp) ->
            if (coincideDispositivo(disp, idOMac)) {
                dispositivosDescubiertos[key] = disp.copy(
                    estadoMichi = estado,
                    estadoMichiHasta = vence,
                    ultimaConexion = ahora
                )
                modificado = true
                // Vincular también la MAC del dispositivo en la caché de estados
                disp.macAddress?.let { mac ->
                    if (estado != null && vence != null && vence > ahora) {
                        estadosLocalesPorUsuario[mac] = estado to vence
                    } else {
                        estadosLocalesPorUsuario.remove(mac)
                    }
                }
            }
        }
        if (idOMac.isNotBlank()) {
            val claves = listOfNotNull(
                idOMac.takeIf { it.isNotBlank() },
                rawId.takeIf { it.isNotBlank() },
                idInvitado.takeIf { it.isNotBlank() },
                idUsuario.takeIf { it.isNotBlank() },
                targetNorm.takeIf { it.isNotBlank() },
                rawNorm.takeIf { it.isNotBlank() }
            ).distinct()

            if (estado != null && vence != null && vence > ahora) {
                claves.forEach { k -> estadosLocalesPorUsuario[k] = estado to vence }
            } else {
                claves.forEach { k -> estadosLocalesPorUsuario.remove(k) }
            }
        }
        if (modificado || dispositivosDescubiertos.isNotEmpty()) {
            limpiarDispositivosExpirados()
            emisorDescubrimiento?.trySend(dispositivosDescubiertos.values.toList())
        }
        despertarExpiracion.trySend(Unit)
    }

    private fun limpiarDispositivosExpirados(): Boolean {
        val ahora = System.currentTimeMillis()
        val tamInicial = dispositivosDescubiertos.size
        dispositivosDescubiertos.entries.removeIf { ahora - it.value.ultimaConexion > VENTANA_EXPIRACION_BLE_MS }
        var estadoVencido = false
        for ((mac, dispositivo) in dispositivosDescubiertos) {
            if (dispositivo.estadoMichiHasta?.let { it <= ahora } == true) {
                val limpio = dispositivo.copy(estadoMichi = null, estadoMichiHasta = null)
                if (dispositivosDescubiertos.replace(mac, dispositivo, limpio)) estadoVencido = true
            }
        }

        // SEC-04: Cap máximo para prevenir acumulación desmedida de memoria en zonas con alta densidad BLE
        if (dispositivosDescubiertos.size > MAX_DISPOSITIVOS_BLE) {
            val exceso = dispositivosDescubiertos.size - MAX_DISPOSITIVOS_BLE
            val masAntiguos = dispositivosDescubiertos.entries
                .sortedBy { it.value.ultimaConexion }
                .take(exceso)
            for (entrada in masAntiguos) {
                dispositivosDescubiertos.remove(entrada.key)
                dispositivosBt.remove(entrada.key)
            }
        }

        // Sincronizar dispositivosBt con las claves vigentes
        dispositivosBt.keys.retainAll(dispositivosDescubiertos.keys)
        paquetesConectables.keys.retainAll(dispositivosDescubiertos.keys)
        estadosLocalesPorUsuario.entries.removeIf { it.value.second <= ahora }
        if (estadosLocalesPorUsuario.size > MAX_DISPOSITIVOS_BLE * 4) {
            estadosLocalesPorUsuario.clear()
        }

        return estadoVencido || dispositivosDescubiertos.size != tamInicial
    }

    /**
     * Modelo de pérdidas en el trayecto logarítmico (Log-Distance Path Loss Model).
     */
    private fun calcularDistanciaRssi(rssi: Int): Double {
        if (rssi == 0) return -1.0
        val ratio = (TX_POWER_DEFAULT - rssi) / (10.0 * EXPONENTE_PROPAGACION)
        return 10.0.pow(ratio)
    }

    override fun detener() {
        activo.value = false
        detenerPublicidad()
        dispositivosDescubiertos.clear()
        dispositivosBt.clear()
        paquetesConectables.clear()
        estadosLocalesPorUsuario.clear()
        emisorDescubrimiento?.trySend(emptyList())
        Log.d(TAG, "ProximityManagerBle detenido")
    }
}
