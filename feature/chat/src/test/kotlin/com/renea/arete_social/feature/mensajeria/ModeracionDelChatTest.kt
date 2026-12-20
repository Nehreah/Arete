package com.renea.arete_social.feature.mensajeria

import androidx.lifecycle.viewModelScope
import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.model.MotivoReporte
import com.renea.arete_social.domain.model.TipoReporte
import com.renea.arete_social.domain.repository.EnvioDeReporteNoDisponible
import com.renea.arete_social.domain.repository.RepositorioMensajes
import com.renea.arete_social.domain.repository.RepositorioModeracion
import com.renea.arete_social.domain.repository.RepositorioUsuarios
import io.mockk.coEvery
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ModeracionDelChatTest {
    @Test
    fun bloquearCompruebaElEstadoRealDelInterlocutor() = runTest {
        val repositorio = mockk<RepositorioModeracion>()
        coEvery { repositorio.bloquearUsuario("par") } returns Result.success(Unit)
        coEvery { repositorio.estaBloqueado("par") } returns false

        assertFalse(ModeracionDelChat(repositorio, "chat").bloquear("par"))
        coVerifyOrder {
            repositorio.bloquearUsuario("par")
            repositorio.estaBloqueado("par")
        }
    }

    @Test
    fun reportarConservaElTipoYLaReferenciaDeLaConversacion() = runTest {
        val repositorio = mockk<RepositorioModeracion>()
        coEvery {
            repositorio.enviarReporte(TipoReporte.MENSAJE, MotivoReporte.SPAM, "par", "chat", "detalle", false)
        } returns Result.success(Unit)

        assertTrue(ModeracionDelChat(repositorio, "chat").reportar("par", MotivoReporte.SPAM, "detalle").isSuccess)
    }

    @Test
    fun unaExcepcionDelRepositorioNoConfirmaElReporte() = runTest {
        val repositorio = mockk<RepositorioModeracion>()
        coEvery { repositorio.enviarReporte(any(), any(), any(), any(), any(), any()) } throws IOException()

        assertTrue(ModeracionDelChat(repositorio, "chat").reportar("par", MotivoReporte.SPAM, "detalle").isFailure)
    }

    @Test
    fun unResultadoFallidoDelRepositorioTampocoConfirmaElReporte() = runTest {
        val repositorio = mockk<RepositorioModeracion>()
        val fallo = EnvioDeReporteNoDisponible()
        coEvery { repositorio.enviarReporte(any(), any(), any(), any(), any(), any()) } returns Result.failure(fallo)

        val resultado = ModeracionDelChat(repositorio, "chat").reportar("par", MotivoReporte.SPAM, "detalle")
        assertSame(fallo, resultado.exceptionOrNull())
    }

    @Test
    fun elChatMuestraLaIndisponibilidadEnLugarDeConfirmarElEnvio() = runTest {
        val mensajes = mockk<RepositorioMensajes>()
        val usuarios = mockk<RepositorioUsuarios>()
        val cifrador = mockk<CifradorE2ee>()
        val repositorio = mockk<RepositorioModeracion>()
        val fallo = EnvioDeReporteNoDisponible()
        coEvery { mensajes.obtenerDestinatarioChatDirecto("chat", "yo") } returns "par"
        every { mensajes.observarMensajes("chat") } returns emptyFlow()
        coEvery { usuarios.obtenerPorId("par") } returns null
        every { cifrador.obtenerClavePublicaConocida("par") } returns null
        coEvery { repositorio.enviarReporte(any(), any(), any(), any(), any(), any()) } returns Result.failure(fallo)

        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val vm = ChatViewModel(mensajes, usuarios, cifrador, "chat", "yo", repositorioModeracion = repositorio)
            try {
                runCurrent()
                vm.enviarReporteConversacion(MotivoReporte.SPAM, "detalle")
                runCurrent()
                assertEquals(fallo.message, (vm.estado.value as ChatUiState.Listo).avisoModeracion)
            } finally {
                vm.viewModelScope.cancel()
                runCurrent()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
