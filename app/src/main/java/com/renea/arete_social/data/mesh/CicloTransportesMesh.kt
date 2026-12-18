package com.renea.arete_social.data.mesh

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.renea.arete_social.data.network.internet.InternetMeshBridge
import com.renea.arete_social.data.network.wifi.WifiLanMeshBridge
import com.renea.arete_social.data.proximity.ble.ProximityManagerBle
import com.renea.arete_social.domain.proximity.DetectorProximidad
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/** Activa los transportes permitidos y mantiene el descubrimiento de la sesión sin depender del mapa. */
internal class CicloTransportesMesh(
    private val context: Context,
    private val scope: CoroutineScope,
    private val detectorBle: ProximityManagerBle,
    private val gatt: GattMensajeriaManager?,
    private val proximidad: DetectorProximidad,
    private val wifiLan: WifiLanMeshBridge,
    private val internet: InternetMeshBridge
) {
    private var descubrimiento: Job? = null

    fun iniciar(iniciarServicio: Boolean) {
        // Se puede volver a llamar al conceder permisos sin iniciar otro colector de descubrimiento.
        if (iniciarServicio && MeshForegroundService.tienePermisoDispositivoConectado(context)) {
            MeshForegroundService.iniciar(context.applicationContext)
        }
        if (tienePermisoBle()) {
            detectorBle.iniciar()
            gatt?.iniciar()
            if (descubrimiento?.isActive != true) {
                descubrimiento = scope.launch {
                    proximidad.descubrir()
                        .catch { Log.w("AntiRedBle", "Error en suscripción BLE de app: ${it.message}") }
                        .collect { /* Mantiene activo el flujo compartido mientras dura la sesión. */ }
                }
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            concedido(Manifest.permission.NEARBY_WIFI_DEVICES)
        ) {
            runCatching { wifiLan.start() }
                .onFailure { Log.w("AntiRedNetwork", "No se pudo iniciar Wi-Fi LAN", it) }
        }
        runCatching { internet.start() }
            .onFailure { Log.w("AntiRedInternet", "No se pudo iniciar Internet Mesh", it) }
    }

    fun cancelarDescubrimiento() {
        descubrimiento?.cancel()
        descubrimiento = null
    }

    fun detenerBle() {
        gatt?.detener()
        detectorBle.detener()
    }

    fun detenerRed() {
        wifiLan.close()
        internet.close()
    }

    fun detenerServicio() = MeshForegroundService.detener(context.applicationContext)

    private fun tienePermisoBle(): Boolean =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            concedido(Manifest.permission.ACCESS_FINE_LOCATION) || concedido(Manifest.permission.ACCESS_COARSE_LOCATION)
        } else {
            concedido(Manifest.permission.BLUETOOTH_SCAN) && concedido(Manifest.permission.BLUETOOTH_CONNECT)
        }

    private fun concedido(permiso: String): Boolean =
        ContextCompat.checkSelfPermission(context, permiso) == PackageManager.PERMISSION_GRANTED
}
