package com.renea.arete_social.feature.juegos.mesh

import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CanalLocalJuegoMichiTest {
    @Test
    fun `en automatico firma una sola vez y pide enlace sin difundir si no alcanza al destinatario`() = runTest {
        val router = RouterDePrueba()
        val canal = CanalLocalJuegoMichi(router, "juego", { "yo" })

        var enlaceSolicitado = false
        assertFalse(canal.enviar("yo", "par", "id", "jugada", RutaLocalJuego.AUTOMATICA) {
            enlaceSolicitado = true
        })

        val intento = router.envios.single()
        assertEquals(1, router.firmas)
        assertTrue(router.reenvios.isEmpty())
        assertTrue(enlaceSolicitado)
        assertEquals(setOf("wifi", "ble"), intento.second)
        with(intento.first) {
            assertEquals("firma-de-prueba", firma)
            assertEquals("juego", chatId)
            assertEquals("id", id)
            assertEquals("yo", remitenteId)
            assertEquals("par", destinatarioId)
            assertEquals("jugada", contenido)
            assertEquals(1, ttl)
        }
    }

    @Test
    fun `forzar un transporte no reenvia y solicita enlace cuando falla el envio dirigido`() = runTest {
        for (ruta in listOf(RutaLocalJuego.BLUETOOTH, RutaLocalJuego.WIFI)) {
            val router = RouterDePrueba()
            val canal = CanalLocalJuegoMichi(router, "juego", { "yo" })
            var enlaceSolicitado = false

            assertFalse(canal.enviar("yo", "par", "id", "jugada", ruta) { enlaceSolicitado = true })
            assertEquals(ruta.canales, router.envios.single().second)
            assertTrue(router.reenvios.isEmpty())
            assertTrue(enlaceSolicitado)
        }
    }

    @Test
    fun `un envio directo exitoso no intenta reenviar ni abrir otro enlace`() = runTest {
        val router = RouterDePrueba(envioDirectoOk = true)
        val canal = CanalLocalJuegoMichi(router, "juego", { "yo" })

        assertTrue(canal.enviar("yo", "par", "id", "jugada", RutaLocalJuego.AUTOMATICA) {
            error("No debe abrir otro enlace")
        })
        assertTrue(router.reenvios.isEmpty())
    }

    @Test
    fun `recibe solo paquetes dirigidos a la cuenta actual en el canal del juego`() = runTest {
        val mensaje = PaqueteMesh("id", "juego", "par", "a-b", "jugada")
        val router = RouterDePrueba(entrada = listOf(
            mensaje.copy(chatId = "otro-juego"),
            mensaje.copy(destinatarioId = null),
            mensaje.copy(destinatarioId = "otra-cuenta"),
            mensaje.copy(remitenteId = "ab"),
            mensaje
        ))

        assertEquals(listOf(mensaje), CanalLocalJuegoMichi(router, "juego") { " AB " }.entrantes().toList())
        assertTrue(CanalLocalJuegoMichi(router, "juego") { null }.entrantes().toList().isEmpty())
    }

    @Test
    fun `entrega al abrir la pantalla una invitacion recibida antes de suscribirse`() = runTest {
        val canal = CanalLocalJuegoMichi(RouterDePrueba(), "juego") { "yo" }
        val invitacion = PaqueteMesh("id", "juego", "par", "yo", "invitacion")
        assertEquals(listOf(invitacion), canal.entrantes(invitacion).toList())
        assertTrue(canal.entrantes(invitacion.copy(destinatarioId = "otro")).toList().isEmpty())
    }

    @Test
    fun `recibe la cancelacion que llega durante la apertura del reto`() = runTest {
        val red = MutableSharedFlow<PaqueteMesh>(extraBufferCapacity = 1)
        val canal = CanalLocalJuegoMichi(RouterDePrueba(flujo = red), "juego") { "yo" }
        val invitacion = PaqueteMesh("id", "juego", "par", "yo", "invitacion")
        val cancelacion = invitacion.copy(id = "salida", contenido = "cancelado")

        val recibidos = canal.entrantes(invitacion).onEach {
            if (it == invitacion) {
                assertEquals(1, red.subscriptionCount.value)
                assertTrue(red.tryEmit(cancelacion))
            }
        }.take(2).toList()
        assertEquals(listOf(invitacion, cancelacion), recibidos)
    }

    private class RouterDePrueba(
        private val envioDirectoOk: Boolean = false,
        entrada: List<PaqueteMesh> = emptyList(),
        private val flujo: Flow<PaqueteMesh> = entrada.asFlow()
    ) : MessageRouter {
        var firmas = 0
        val envios = mutableListOf<Pair<PaqueteMesh, Set<String>?>>()
        val reenvios = mutableListOf<Pair<PaqueteMesh, Set<String>>>()

        override val peersConectados = MutableStateFlow(1)
        override fun todosLosPaquetesEntrantes() = flujo
        override fun paquetesEntrantes(chatId: String) = emptyFlow<PaqueteMesh>()
        override fun paquetesParaMi(miId: String) = emptyFlow<PaqueteMesh>()
        override suspend fun enrutar(paquete: PaqueteMesh, origenMac: String?) = error("No debe enrutar")
        override suspend fun reenviar(paquete: PaqueteMesh) = error("No debe usar el reenvío general")
        override fun registrarPeer(peer: PeerConnection) = Unit
        override fun removerPeer(dispositivoId: String) = Unit

        override fun firmarPaquete(paquete: PaqueteMesh): PaqueteMesh {
            firmas++
            return paquete.copy(firma = "firma-de-prueba")
        }

        override suspend fun enviarPorTransporte(
            destinatarioId: String,
            paquete: PaqueteMesh,
            canalesPermitidos: Set<String>?
        ): Boolean {
            assertEquals(destinatarioId, paquete.destinatarioId)
            envios += paquete to canalesPermitidos
            return envioDirectoOk
        }

        override suspend fun reenviarLocal(paquete: PaqueteMesh, canalesPermitidos: Set<String>): Boolean {
            reenvios += paquete to canalesPermitidos
            return true
        }
    }
}
