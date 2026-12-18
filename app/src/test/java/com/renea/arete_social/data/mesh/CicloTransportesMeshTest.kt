package com.renea.arete_social.data.mesh

import android.Manifest
import com.renea.arete_social.data.network.internet.InternetMeshBridge
import com.renea.arete_social.data.network.wifi.WifiLanMeshBridge
import com.renea.arete_social.data.proximity.ble.ProximityManagerBle
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.proximity.DetectorProximidad
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class CicloTransportesMeshTest {
    @Test
    fun internetArrancaSinPermisosLocalesYWifiNoNecesitaBle() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.ciclo.iniciar(iniciarServicio = true)
        assertNull(fixture.android.nextStartedService)
        verify(exactly = 0) { fixture.ble.iniciar() }
        verify(exactly = 0) { fixture.wifi.start() }
        verify(exactly = 1) { fixture.internet.start() }

        fixture.android.grantPermissions(Manifest.permission.NEARBY_WIFI_DEVICES)
        every { fixture.wifi.start() } throws IOException("fallo temporal")
        fixture.ciclo.iniciar(iniciarServicio = true)
        assertEquals(MeshForegroundService.ACTION_START, fixture.android.nextStartedService?.action)
        verify(exactly = 0) { fixture.gatt.iniciar() }
        verify(exactly = 1) { fixture.wifi.start() }
        verify(exactly = 2) { fixture.internet.start() }
    }

    @Test
    fun pideAmbosPermisosBleYConservaUnSoloColectorHastaElCierre() = runTest {
        var colectoresActivos = 0
        var suscripciones = 0
        val fixture = Fixture(backgroundScope, flow {
            suscripciones++
            colectoresActivos++
            try {
                awaitCancellation()
            } finally {
                colectoresActivos--
            }
        })
        fixture.android.grantPermissions(Manifest.permission.BLUETOOTH_SCAN)
        fixture.ciclo.iniciar(iniciarServicio = false)
        verify(exactly = 0) { fixture.ble.iniciar() }

        fixture.android.grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        repeat(2) { fixture.ciclo.iniciar(iniciarServicio = false) }
        runCurrent()
        assertEquals(1, colectoresActivos)
        assertEquals(1, suscripciones)
        assertNull(fixture.android.nextStartedService)
        verify(exactly = 0) { fixture.wifi.start() }

        fixture.ciclo.cancelarDescubrimiento()
        fixture.ciclo.detenerBle()
        fixture.ciclo.detenerRed()
        runCurrent()
        assertEquals(0, colectoresActivos)
        verifyOrder {
            fixture.gatt.detener()
            fixture.ble.detener()
            fixture.wifi.close()
            fixture.internet.close()
        }

        fixture.ciclo.iniciar(iniciarServicio = false)
        runCurrent()
        assertEquals(1, colectoresActivos)
        assertEquals(2, suscripciones)
    }

    private class Fixture(scope: CoroutineScope, flujo: Flow<List<Dispositivo>> = emptyFlow()) {
        private val app = RuntimeEnvironment.getApplication()
        val android = shadowOf(app)
        val ble = mockk<ProximityManagerBle>(relaxUnitFun = true)
        val gatt = mockk<GattMensajeriaManager>(relaxUnitFun = true)
        val wifi = mockk<WifiLanMeshBridge>(relaxUnitFun = true)
        val internet = mockk<InternetMeshBridge>(relaxUnitFun = true)
        private val proximidad = mockk<DetectorProximidad> {
            every { descubrir() } returns flujo
        }
        val ciclo = CicloTransportesMesh(app, scope, ble, gatt, proximidad, wifi, internet)
    }
}
