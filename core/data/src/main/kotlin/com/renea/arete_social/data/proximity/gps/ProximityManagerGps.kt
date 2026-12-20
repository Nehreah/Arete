package com.renea.arete_social.data.proximity.gps

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.model.Ubicacion
import com.renea.arete_social.domain.proximity.DetectorProximidad
import com.renea.arete_social.domain.repository.RepositorioUsuarios
import com.renea.arete_social.domain.util.distanciaMetros
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "ProximityGPS"

/** Radio canónico de alcance para personas y eventos cercanos en el radar (2 km). */
const val RADIO_CERCANOS_METROS = 2000.0

/**
 * Implementación de DetectorProximidad por GPS nativo de Android (100% software libre, sin Google Play Services).
 * Si no se han concedido los permisos de ubicación, no lanza excepción, sino que suspende limpiamente.
 */
class ProximityManagerGps(
    private val context: Context,
    private val repositorioUsuarios: RepositorioUsuarios,
    private val radioMetros: Double = RADIO_CERCANOS_METROS,
    private val usuarioIdProveedor: (() -> String?)? = null
) : DetectorProximidad {

    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    @Volatile
    var ultimaUbicacionConocida: Ubicacion? = null
        private set

    private val alcanceUbicacion = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val revisarPermiso = Channel<Unit>(Channel.CONFLATED)

    /**
     * Un único registro de proveedores compartido por todos los suscriptores (mapa, mascota,
     * descubrimiento…). Antes cada `collect` volvía a pedir FUSED/GPS/NETWORK/PASSIVE al sistema.
     */
    private val ubicacionCompartida: Flow<Ubicacion> by lazy {
        ubicacionPropiaBase()
            .shareIn(
                alcanceUbicacion,
                SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L, replayExpirationMillis = 0L),
                replay = 1
            )
            .onSubscription { actualizarPermiso() }
    }

    override fun ubicacionPropia(): Flow<Ubicacion> = ubicacionCompartida

    fun actualizarPermiso() {
        revisarPermiso.trySend(Unit)
    }

    private fun tienePermisoUbicacion(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun ubicacionPropiaBase(): Flow<Ubicacion> = callbackFlow {
        val lm = locationManager
        if (lm == null) {
            close()
            return@callbackFlow
        }
        // Si el radar ya estaba suscrito sin permiso, la entrada al mapa vuelve a comprobarlo.
        while (!tienePermisoUbicacion()) revisarPermiso.receive()
        val candadoFix = Any()
        var ultimaEmitida: Ubicacion? = null
        var ultimoFixNanos: Long? = null

        fun emitirLocation(loc: Location?) {
            if (loc == null) return
            if (loc.latitude !in -90.0..90.0 || loc.longitude !in -180.0..180.0) return
            val edadMs = (SystemClock.elapsedRealtimeNanos() - loc.elapsedRealtimeNanos) / 1_000_000L
            if (edadMs !in 0..Ubicacion.VIGENCIA_POSICION_MS) return
            val ubi = Ubicacion(
                loc.latitude,
                loc.longitude,
                System.currentTimeMillis() - edadMs,
                precisionMetros = if (loc.hasAccuracy()) loc.accuracy else null
            )
            synchronized(candadoFix) {
                val previo = ultimaEmitida
                if (ultimoFixNanos == loc.elapsedRealtimeNanos &&
                    previo?.copy(timestamp = ubi.timestamp) == ubi
                ) return
                ultimoFixNanos = loc.elapsedRealtimeNanos
                ultimaEmitida = ubi
                ultimaUbicacionConocida = ubi
                trySend(ubi)
            }
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(loc: Location) = emitirLocation(loc)
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit
        }

        val cancelSignal = CancellationSignal()
        val mainExecutor = ContextCompat.getMainExecutor(context)

        fun leerUltimaMejor() {
            runCatching {
                val candidatos = buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        add(LocationManager.FUSED_PROVIDER)
                    }
                    add(LocationManager.GPS_PROVIDER)
                    add(LocationManager.NETWORK_PROVIDER)
                    add(LocationManager.PASSIVE_PROVIDER)
                }.mapNotNull { prov ->
                    runCatching { lm.getLastKnownLocation(prov) }.getOrNull()
                }
                val mejor = candidatos.maxByOrNull { it.elapsedRealtimeNanos }
                emitirLocation(mejor)
            }.onFailure {
                Log.w(TAG, "Error obteniendo lastKnownLocation: ${it.message}")
            }
        }

        var proveedoresRegistrados: Set<String>? = null

        fun registrarProveedores() {
            val proveedores = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    runCatching { lm.hasProvider(LocationManager.FUSED_PROVIDER) }.getOrDefault(false)
                ) {
                    add(LocationManager.FUSED_PROVIDER)
                }
                if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
                if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
                if (runCatching { lm.isProviderEnabled(LocationManager.PASSIVE_PROVIDER) }.getOrDefault(false)) {
                    add(LocationManager.PASSIVE_PROVIDER)
                }
            }.distinct()
            // Evitar desregistrar/registrar y volver a pedir un fix si el sistema solo
            // notifica un cambio que no altera el conjunto de proveedores disponibles.
            if (proveedores.toSet() == proveedoresRegistrados) return
            proveedoresRegistrados = proveedores.toSet()
            runCatching { lm.removeUpdates(listener) }

            var algunoRegistrado = false
            for (prov in proveedores) {
                val minDist = if (prov == LocationManager.PASSIVE_PROVIDER) 15f else 3f
                val ok = runCatching {
                    lm.requestLocationUpdates(prov, 10_000L, minDist, listener, Looper.getMainLooper())
                }.isSuccess
                if (ok) algunoRegistrado = true
            }

            // Solicitud única inmediata usando el mejor proveedor disponible (ideal en interiores Android 11+)
            val proveedorInstantaneo = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    proveedores.contains(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
                proveedores.contains(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                proveedores.contains(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                else -> null
            }
            if (proveedorInstantaneo != null) {
                runCatching {
                    LocationManagerCompat.getCurrentLocation(
                        lm,
                        proveedorInstantaneo,
                        cancelSignal,
                        mainExecutor
                    ) { loc -> emitirLocation(loc) }
                }
            }
            if (!algunoRegistrado) {
                Log.d(TAG, "Sin proveedores de ubicación activos aún; esperando cambio de proveedor.")
            }
        }

        leerUltimaMejor()
        registrarProveedores()

        val receptorProveedores = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                leerUltimaMejor()
                registrarProveedores()
            }
        }
        ContextCompat.registerReceiver(
            context,
            receptorProveedores,
            IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        awaitClose {
            cancelSignal.cancel()
            runCatching { context.unregisterReceiver(receptorProveedores) }
            runCatching { lm.removeUpdates(listener) }
        }
    }

    override fun descubrir(): Flow<List<Dispositivo>> = callbackFlow {
        suspend fun consultarYEnviar(origen: Ubicacion) {
            val miUsuarioId = usuarioIdProveedor?.invoke()
            val dispositivos = runCatching {
                repositorioUsuarios.usuariosCercanos(origen, radioMetros)
            }.getOrDefault(emptyList())
                .filter { miUsuarioId == null || it.id != miUsuarioId }
                .map { usuario ->
                    Dispositivo(
                        id = usuario.id,
                        nombre = usuario.nombre,
                        señal = null,
                        ultimaConexion = System.currentTimeMillis(),
                        usuarioId = usuario.id,
                        distanciaMetros = usuario.ubicacion?.let { distanciaMetros(origen, it) },
                        ubicacion = usuario.ubicacion,
                        parcheActivo = usuario.parcheActivo,
                        estadoMichi = usuario.estadoMichi?.takeIf { (usuario.estadoMichiHasta ?: 0L) > System.currentTimeMillis() },
                        estadoMichiHasta = usuario.estadoMichiHasta
                    )
                }
            currentCoroutineContext().ensureActive()
            trySend(dispositivos)
        }

        // Emisión inicial vacía para que combine() arranque de inmediato
        trySend(emptyList())

        val ultimaPosicion = MutableStateFlow(ultimaUbicacionConocida?.takeIf { it.esPosicionReciente() })
        val posiciones = ultimaPosicion.filterNotNull()
        launch {
            ubicacionPropia().collect { ultimaPosicion.value = it }
        }
        launch {
            var loc = posiciones.first()
            while (true) {
                if (!loc.esPosicionReciente()) {
                    trySend(emptyList())
                    loc = posiciones.first { it != loc }
                    continue
                }
                consultarYEnviar(loc)
                val hastaVencer = loc.timestamp + Ubicacion.VIGENCIA_POSICION_MS + 1L - System.currentTimeMillis()
                loc = withTimeoutOrNull(hastaVencer.coerceIn(1L, 15_000L)) {
                    posiciones.first { it != loc }
                } ?: loc
            }
        }
        awaitClose()
    }

    override fun detener() = Unit
}
