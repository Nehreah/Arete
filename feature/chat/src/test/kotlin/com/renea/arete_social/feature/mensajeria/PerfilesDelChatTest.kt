package com.renea.arete_social.feature.mensajeria

import com.renea.arete_social.domain.model.Usuario
import com.renea.arete_social.domain.repository.PerfilPar
import com.renea.arete_social.domain.repository.RepositorioUsuarios
import com.renea.arete_social.domain.repository.ResolverPerfiles
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PerfilesDelChatTest {
    @Test
    fun usaPrimeroElDirectorioYConsultaUnaSolaVezParaNombreYFoto() = runTest {
        val usuarios = mockk<RepositorioUsuarios>()
        val directorio = mockk<ResolverPerfiles>()
        coEvery { directorio.obtenerPerfil("par") } returns PerfilPar("par", "Ana", foto = "avatar")
        val perfiles = PerfilesDelChat(usuarios, directorio)

        assertEquals("Ana", perfiles.nombreDe("par"))
        assertEquals("avatar", perfiles.fotoDe("par"))
        coVerify(exactly = 1) { directorio.obtenerPerfil("par") }
        coVerify(exactly = 0) { usuarios.obtenerPorId("par") }
    }

    @Test
    fun esperaTreintaSegundosAntesDeReintentarYRegistraElPerfilRecuperado() = runTest {
        val usuarios = mockk<RepositorioUsuarios>()
        val directorio = mockk<ResolverPerfiles>(relaxUnitFun = true)
        var ahora = 0L
        coEvery { directorio.obtenerPerfil("par") } returns null
        coEvery { directorio.resolverNombre("par") } returns "Alguien"
        coEvery { usuarios.obtenerPorId("par") } returnsMany listOf(null, Usuario("par", "Ana", foto = "avatar"))
        val perfiles = PerfilesDelChat(usuarios, directorio, reloj = { ahora })

        assertEquals("Alguien", perfiles.nombreDe("par"))
        ahora = 29_999L
        assertEquals("Alguien", perfiles.nombreDe("par"))
        coVerify(exactly = 1) { usuarios.obtenerPorId("par") }

        ahora = 30_000L
        assertEquals("Ana", perfiles.nombreDe("par"))
        assertEquals("avatar", perfiles.fotoDe("par"))
        coVerify(exactly = 2) { usuarios.obtenerPorId("par") }
        coVerify(exactly = 1) { directorio.registrarInteraccionMensaje("par", "Ana", "avatar") }
    }
}
