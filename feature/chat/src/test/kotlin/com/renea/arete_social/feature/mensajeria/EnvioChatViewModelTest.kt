package com.renea.arete_social.feature.mensajeria

import androidx.lifecycle.viewModelScope
import com.renea.arete_social.domain.crypto.CifradoE2eeException
import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.model.Mensaje
import com.renea.arete_social.domain.model.Usuario
import com.renea.arete_social.domain.repository.RepositorioMensajes
import com.renea.arete_social.domain.repository.RepositorioUsuarios
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EnvioChatViewModelTest {
    @Test
    fun unDirectoSinClaveNoSaleDesdeUnaRespuestaRapida() = runTest {
        val fixture = Fixture(destinatario = "par")
        conChat(fixture) { vm ->
            assertFalse(vm.enviarSinAbrir("hola"))
            coVerify(exactly = 0) { fixture.mensajes.enviarMensaje(any(), any(), any(), any(), any()) }
        }
    }

    @Test
    fun unFalloDeCifradoBloqueaAmbosEnviosYLaPantallaExplicaElFallo() = runTest {
        val fixture = Fixture(destinatario = "par", clave = "clave")
        every { fixture.cifrador.cifrar("hola", "clave", "yo", "par", "chat") } throws
            CifradoE2eeException("fallo")

        conChat(fixture) { vm ->
            assertFalse(vm.enviarSinAbrir("hola"))
            vm.enviar("hola")
            runCurrent()
            assertEquals(
                "No se pudo cifrar el mensaje; NO se envió. Inténtalo de nuevo.",
                (vm.estado.value as ChatUiState.Listo).errorEnvio
            )
            coVerify(exactly = 0) { fixture.mensajes.enviarMensaje(any(), any(), any(), any(), any()) }
        }
    }

    @Test
    fun elEnvioVisibleConservaElIdYLaFechaDelEcoAlGuardarElTextoCifrado() = runTest {
        val fixture = Fixture(destinatario = "par", clave = "clave")
        val id = slot<String>()
        val fecha = slot<Long>()
        val confirmar = CompletableDeferred<Mensaje>()
        every { fixture.cifrador.cifrar("hola", "clave", "yo", "par", "chat") } returns "cifrado"
        coEvery { fixture.mensajes.enviarMensaje("chat", "yo", "cifrado", capture(id), capture(fecha)) } coAnswers {
            confirmar.await()
        }

        conChat(fixture) { vm ->
            vm.enviar(" hola ")
            runCurrent()
            val visible = (vm.estado.value as ChatUiState.Listo).mensajes.single()
            assertTrue(id.captured.isNotBlank())
            assertEquals(id.captured, visible.id)
            assertEquals(fecha.captured, visible.timestamp)
            confirmar.complete(
                Mensaje(
                    id = visible.id, chatId = "chat", remitenteId = "yo",
                    contenido = "cifrado", timestamp = visible.timestamp
                )
            )
            runCurrent()
            assertEquals(visible.id, (vm.estado.value as ChatUiState.Listo).mensajes.single().id)
            coVerify(exactly = 1) { fixture.mensajes.enviarMensaje("chat", "yo", "cifrado", any(), any()) }
        }
    }

    @Test
    fun conservaElEnvioDeSalaYLosValoresDelRepositorioCuandoNoHayEco() = runTest {
        val fixture = Fixture(destinatario = null)
        coEvery { fixture.mensajes.enviarMensaje("chat", "yo", "hola sala", null, null) } returns
            Mensaje(id = "asignado", contenido = "hola sala")

        conChat(fixture) { vm ->
            assertTrue(vm.enviarSinAbrir(" hola sala "))
            coVerify(exactly = 1) { fixture.mensajes.enviarMensaje("chat", "yo", "hola sala", null, null) }
        }
    }

    private suspend fun TestScope.conChat(fixture: Fixture, probar: suspend (ChatViewModel) -> Unit) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val vm = ChatViewModel(fixture.mensajes, fixture.usuarios, fixture.cifrador, "chat", "yo")
            try {
                runCurrent()
                probar(vm)
            } finally {
                vm.viewModelScope.cancel()
                runCurrent()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class Fixture(destinatario: String?, clave: String? = null) {
        val mensajes = mockk<RepositorioMensajes>()
        val usuarios = mockk<RepositorioUsuarios>()
        val cifrador = mockk<CifradorE2ee>()

        init {
            coEvery { mensajes.obtenerDestinatarioChatDirecto("chat", "yo") } returns destinatario
            every { mensajes.observarMensajes("chat") } returns flowOf(emptyList())
            if (destinatario != null) {
                coEvery { usuarios.obtenerPorId(destinatario) } returns Usuario(destinatario, "Par", clavePublicaE2ee = clave)
                every { cifrador.obtenerClavePublicaConocida(destinatario) } returns clave
                every { cifrador.guardarClavePublicaConocida(destinatario, any(), "verificado") } returns Unit
            }
            coEvery { usuarios.obtenerPorId("yo") } returns null
            every { cifrador.esCifrado(any()) } returns false
        }
    }
}
