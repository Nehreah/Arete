package com.renea.arete_social.data.local.moderacion

import com.renea.arete_social.domain.model.MotivoReporte
import com.renea.arete_social.domain.model.TipoReporte
import com.renea.arete_social.domain.repository.EnvioDeReporteNoDisponible
import com.renea.arete_social.testutils.FakeSharedPreferences
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepositorioModeracionLocalTest {
    @Test
    fun nuncaConfirmaUnReporteSinServicioNiBloqueaSinConsentimiento() = runTest {
        val repositorio = RepositorioModeracionLocal(prefsOverride = FakeSharedPreferences())

        val resultado = repositorio.enviarReporte(TipoReporte.PUBLICACION, MotivoReporte.SPAM, "par", "post", "detalle")

        assertTrue(resultado.exceptionOrNull() is EnvioDeReporteNoDisponible)
        assertFalse(repositorio.estaBloqueado("par"))
    }

    @Test
    fun conservaElBloqueoOpcionalEnSuCuentaAunqueNoPuedaEnviarElReporte() = runTest {
        val prefs = FakeSharedPreferences()
        var cuenta = "A"
        val repositorio = RepositorioModeracionLocal(miUsuarioIdProveedor = { cuenta }, prefsOverride = prefs)

        val resultado = repositorio.enviarReporte(
            TipoReporte.USUARIO, MotivoReporte.SPAM, "par", null, "detalle", bloquearTambien = true
        )

        assertTrue(resultado.exceptionOrNull() is EnvioDeReporteNoDisponible)
        assertTrue(repositorio.estaBloqueado("par"))
        cuenta = "B"
        assertFalse(repositorio.estaBloqueado("par"))
    }

    @Test
    fun notificaElBloqueoParaPurgarLosDatosLocalesDelUsuario() = runTest {
        val prefs = FakeSharedPreferences()
        val purgados = mutableListOf<String>()
        val repositorio = RepositorioModeracionLocal(
            miUsuarioIdProveedor = { "A" },
            prefsOverride = prefs,
            onUsuarioBloqueado = { purgados += it }
        )

        val resultado = repositorio.bloquearUsuario("par")

        assertTrue(resultado.isSuccess)
        assertTrue(repositorio.estaBloqueado("par"))
        assertEquals(listOf("par"), purgados)
    }
}
