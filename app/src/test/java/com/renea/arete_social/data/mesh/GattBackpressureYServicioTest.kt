package com.renea.arete_social.data.mesh

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.proximity.DetectorProximidad
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Collections

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class GattBackpressureYServicioTest {

    @Test
    fun `encolarEntrante rechaza exceso sin descartar paquetes antiguos y detener corta cola`() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val adapter = mockk<BluetoothAdapter>(relaxed = true) {
            every { isEnabled } returns false
        }
        val detector = mockk<DetectorProximidad>(relaxed = true) {
            every { descubrir() } returns emptyFlow()
        }
        val primerRecibido = CompletableDeferred<Unit>()
        val liberarConsumidor = CompletableDeferred<Unit>()
        val procesados = Collections.synchronizedList(mutableListOf<String>())
        val router = mockk<MessageRouter>(relaxed = true) {
            coEvery { enrutar(any(), any()) } coAnswers {
                val pkt = firstArg<PaqueteMesh>()
                if (pkt.id == "gate-0") {
                    primerRecibido.complete(Unit)
                    liberarConsumidor.await()
                }
                procesados.add(pkt.id)
                true
            }
        }

        val gestor = GattMensajeriaManager(
            context = ctx,
            bluetoothAdapter = adapter,
            detectorProximidad = detector,
            messageRouter = router,
            usuarioIdProveedor = { "usr-local" }
        )

        val pktGate = PaqueteMesh(id = "gate-0", chatId = "c1", remitenteId = "p1", contenido = "gate")
        assertFalse("Antes de iniciar no debe encolar", gestor.encolarEntrante(pktGate, "AA:BB:CC:DD:EE:01"))

        gestor.iniciar()
        // Llamada idempotente debe mantener el enlace/colas operativas
        gestor.iniciar()

        assertTrue(gestor.encolarEntrante(pktGate, "AA:BB:CC:DD:EE:01"))
        withTimeout(5_000L) { primerRecibido.await() }

        // Con el consumidor bloqueado en gate-0, el canal (capacidad 1024) acepta exactamente 1024 y rechaza el siguiente sin perder antiguos
        for (i in 1..1024) {
            val p = PaqueteMesh(id = "pkt-$i", chatId = "c1", remitenteId = "p1", contenido = "m$i")
            assertTrue("Debe encolar paquete $i", gestor.encolarEntrante(p, "AA:BB:CC:DD:EE:01"))
        }
        val extra = PaqueteMesh(id = "pkt-overflow", chatId = "c1", remitenteId = "p1", contenido = "overflow")
        assertFalse("Debe rechazar al llenar la cola sin DROP_OLDEST", gestor.encolarEntrante(extra, "AA:BB:CC:DD:EE:01"))

        liberarConsumidor.complete(Unit)
        withTimeout(10_000L) {
            while (procesados.size < 1025) {
                delay(20L)
            }
        }
        assertEquals("gate-0", procesados.first())
        assertEquals("pkt-1", procesados[1])
        assertEquals("pkt-1024", procesados.last())

        gestor.detener()
        assertFalse("Tras detener no debe aceptar más entradas", gestor.encolarEntrante(pktGate, "AA:BB:CC:DD:EE:01"))
    }

    @Test
    fun `MeshForegroundService sin permisos o sin sesion retorna START_NOT_STICKY y se detiene`() {
        val controller = Robolectric.buildService(MeshForegroundService::class.java)
        val service = controller.create().get()
        val resultNullIntent = service.onStartCommand(null, 0, 1)
        assertEquals(android.app.Service.START_NOT_STICKY, resultNullIntent)

        val stopResult = service.onStartCommand(Intent(MeshForegroundService.ACTION_STOP), 0, 2)
        assertEquals(android.app.Service.START_NOT_STICKY, stopResult)
    }
}
