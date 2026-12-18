package com.renea.arete_social.feature.mensajeria

import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.domain.model.Usuario
import com.renea.arete_social.domain.repository.RepositorioUsuarios
import com.renea.arete_social.domain.repository.ResolverIdentidad
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IdentidadDelChatTest {
    @Test
    fun distingueElPerfilVerificadoDelAnuncioMeshYReiniciaSoloAlConfirmar() = runTest {
        val avisos = MutableSharedFlow<String>(extraBufferCapacity = 4)
        val paquetes = MutableSharedFlow<PaqueteMesh>(extraBufferCapacity = 4)
        val router = mockk<MessageRouter>(relaxUnitFun = true)
        val cifrador = mockk<CifradorE2ee>(relaxUnitFun = true)
        val usuarios = mockk<RepositorioUsuarios>()
        val resolver = mockk<ResolverIdentidad>()
        val solicitud = slot<PaqueteMesh>()
        every { router.alertaClaveTofu } returns avisos
        every { router.todosLosPaquetesEntrantes() } returns paquetes
        coEvery { router.enviarADestino("par", capture(solicitud)) } returns false
        coEvery { usuarios.obtenerPorId("par") } returns Usuario("par", "Par", clavePublicaE2ee = "verificada")
        every { resolver.ikDe(any()) } answers { if (firstArg<String>() == "par") "ik-par" else null }
        every { resolver.usuarioDe(any()) } returns null
        val identidad = IdentidadDelChat(usuarios, cifrador, resolver, router, "yo", backgroundScope)
        var cambios = 0
        identidad.cargar("par")
        identidad.observar { cambios++ }
        runCurrent()

        avisos.tryEmit("otro")
        paquetes.tryEmit(anuncio("otro", "ajena"))
        runCurrent()
        assertNull(identidad.alertaTofu.value)
        assertEquals("verificada", identidad.claveDestinatario)
        assertEquals(0, cambios)

        avisos.tryEmit("ik-par")
        paquetes.tryEmit(anuncio("ik-par", "mesh"))
        runCurrent()
        assertEquals("par", identidad.alertaTofu.value)
        assertEquals("mesh", identidad.claveDestinatario)
        assertEquals(1, cambios)
        verify(exactly = 1) { cifrador.guardarClavePublicaConocida("par", "verificada", "verificado") }
        verify(exactly = 1) { cifrador.guardarClavePublicaConocida("par", "mesh", "mesh_no_verificada") }
        verify(exactly = 0) { router.confiarEnNuevaIdentidad(any()) }

        identidad.confiarEnNuevaIdentidad("par")
        runCurrent()
        assertNull(identidad.alertaTofu.value)
        assertNull(identidad.claveDestinatario)
        verify(exactly = 1) { router.confiarEnNuevaIdentidad("par") }
        verify(exactly = 1) { cifrador.borrarClavePublicaConocida("par") }
        assertTrue(solicitud.captured.id.startsWith("ident-req-"))
        assertEquals(ProtocoloCanalesMesh.CANAL_IDENT_SYNC, solicitud.captured.chatId)
        assertEquals("par", solicitud.captured.destinatarioId)
        assertEquals("yo", solicitud.captured.remitenteId)
        assertEquals("[IDENT_REQ:par:yo]", solicitud.captured.contenido)
        coVerify(exactly = 1) { router.reenviar(solicitud.captured) }
    }

    @Test
    fun resuelveAliasGuardadosAntesDeConsultarElRepositorioYLosRecuerda() = runTest {
        val usuarios = mockk<RepositorioUsuarios>()
        val cifrador = mockk<CifradorE2ee>()
        val resolver = mockk<ResolverIdentidad>()
        every { cifrador.obtenerClavePublicaConocida("par") } returns null
        every { cifrador.obtenerClavePublicaConocida("ik-par") } returns "clave"
        every { resolver.ikDe("par") } returns "ik-par"
        val identidad = IdentidadDelChat(usuarios, cifrador, resolver, null, "yo", backgroundScope)

        assertEquals("clave", identidad.clavePublicaDe("par"))
        assertEquals("clave", identidad.clavePublicaDe("par"))
        verify(exactly = 1) { cifrador.obtenerClavePublicaConocida("ik-par") }
        coVerify(exactly = 0) { usuarios.obtenerPorId(any()) }
    }

    private fun anuncio(remitenteId: String, clave: String) = PaqueteMesh(
        id = "ident-$remitenteId",
        chatId = ProtocoloCanalesMesh.CANAL_IDENT_SYNC,
        remitenteId = remitenteId,
        contenido = "[IDENT:v2:identidad:$clave]"
    )
}
