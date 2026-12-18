package com.renea.arete_social.feature.mensajeria

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.repository.RepositorioMensajes
import com.renea.arete_social.domain.repository.RepositorioModeracion
import com.renea.arete_social.domain.repository.RepositorioUsuarios
import com.renea.arete_social.domain.repository.ResolverIdentidad
import com.renea.arete_social.domain.repository.ResolverPerfiles
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FabricaChatTest {
    @Test
    fun conservaLasOpcionesDeAliasYModeracionPorPantalla() = runTest {
        val mensajes = mockk<RepositorioMensajes>()
        val usuarios = mockk<RepositorioUsuarios>()
        val cifrador = mockk<CifradorE2ee>()
        val router = mockk<MessageRouter>()
        val perfiles = mockk<ResolverPerfiles>()
        val identidad = mockk<ResolverIdentidad>()
        val moderacion = mockk<RepositorioModeracion>()
        val alertas = MutableSharedFlow<String>(extraBufferCapacity = 1)
        coEvery { mensajes.obtenerDestinatarioChatDirecto(any(), "yo") } returns "par"
        every { mensajes.observarMensajes(any()) } returns emptyFlow()
        coEvery { usuarios.obtenerPorId("par") } returns null
        every { cifrador.obtenerClavePublicaConocida("par") } returns null
        every { cifrador.obtenerClavePublicaConocida("ik-par") } returns "clave"
        every { router.alertaClaveTofu } returns alertas
        every { router.todosLosPaquetesEntrantes() } returns emptyFlow()
        coEvery { router.enviarADestino("par", any()) } returns true
        every { identidad.ikDe(any()) } answers { if (firstArg<String>() == "par") "ik-par" else null }
        coEvery { perfiles.resolverNombre("par") } returns "Par"
        coEvery { perfiles.resolverFoto("par") } returns null
        coEvery { perfiles.obtenerPerfil("par") } returns null
        coEvery { moderacion.bloquearUsuario("par") } returns Result.success(Unit)
        coEvery { moderacion.estaBloqueado("par") } returns true
        val fabrica = FabricaChat(mensajes, usuarios, cifrador, router, perfiles, identidad, moderacion)
        val almacen = ViewModelStore()

        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val basico = ViewModelProvider(almacen, fabrica.para("basico", "yo"))["basico", ChatViewModel::class.java]
            val configurado = ViewModelProvider(
                almacen,
                fabrica.para("configurado", "yo", usarAliasIdentidad = true, habilitarModeracion = true)
            )["configurado", ChatViewModel::class.java]
            runCurrent()

            alertas.tryEmit("ik-par")
            basico.bloquearInterlocutor()
            configurado.bloquearInterlocutor()
            runCurrent()

            assertNull(basico.alertaTofuPeerId.value)
            assertNull((basico.estado.value as ChatUiState.Listo).avisoModeracion)
            assertEquals("par", configurado.alertaTofuPeerId.value)
            assertEquals("Usuario bloqueado.", (configurado.estado.value as ChatUiState.Listo).avisoModeracion)
            coVerify(exactly = 1) { moderacion.bloquearUsuario("par") }
        } finally {
            almacen.clear()
            runCurrent()
            Dispatchers.resetMain()
        }
    }
}
