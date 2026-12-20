package com.renea.arete_social.data.local.moderacion

import com.renea.arete_social.domain.model.MotivoReporte
import com.renea.arete_social.domain.model.ReporteModeracion
import com.renea.arete_social.domain.model.TipoReporte
import com.renea.arete_social.testutils.FakeSharedPreferences
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepositorioReportesComunidadLocalTest {
    private fun reporte(
        id: String,
        reportadorId: String = "denunciante",
        reportadoId: String = "reportado",
        motivo: MotivoReporte = MotivoReporte.ACOSO
    ) = ReporteModeracion(
        id = id,
        reportadorId = reportadorId,
        reportadoId = reportadoId,
        tipo = TipoReporte.USUARIO,
        referenciaId = "espacio",
        motivo = motivo,
        descripcion = "detalle $id",
        creadoEn = 1_700_000_000_000L
    )

    @Test
    fun `guarda reportes separados por comunidad y evento y los persiste`() {
        val prefs = FakeSharedPreferences()
        val repo = RepositorioReportesComunidadLocal(prefsOverride = prefs)
        val comunidad = RepositorioReportesComunidadLocal.ambitoComunidad("com-1")
        val evento = RepositorioReportesComunidadLocal.ambitoEvento("evt-1")

        assertTrue(repo.guardarReporte(comunidad, reporte("r-com", motivo = MotivoReporte.SPAM)))
        assertTrue(repo.guardarReporte(evento, reporte("r-evt", motivo = MotivoReporte.ODIO)))

        assertEquals(listOf("r-com"), repo.listarReportes(comunidad).map { it.id })
        assertEquals(listOf("r-evt"), repo.listarReportes(evento).map { it.id })

        val reabierto = RepositorioReportesComunidadLocal(prefsOverride = prefs)
        assertEquals(listOf("r-com"), reabierto.listarReportes(comunidad).map { it.id })
        assertEquals(MotivoReporte.ODIO, reabierto.listarReportes(evento).single().motivo)
        assertEquals("detalle r-evt", reabierto.listarReportes(evento).single().descripcion)
    }

    @Test
    fun `descarta y no duplica reportes con el mismo id`() {
        val repo = RepositorioReportesComunidadLocal(prefsOverride = FakeSharedPreferences())
        val ambito = RepositorioReportesComunidadLocal.ambitoComunidad("com-1")

        assertTrue(repo.guardarReporte(ambito, reporte("r-1")))
        assertFalse(repo.guardarReporte(ambito, reporte("r-1")))
        assertEquals(1, repo.listarReportes(ambito).size)

        assertTrue(repo.eliminarReporte(ambito, "r-1"))
        assertTrue(repo.listarReportes(ambito).isEmpty())
        assertFalse(repo.eliminarReporte(ambito, "r-1"))
    }

    @Test
    fun `filtra reportes de usuarios bloqueados y los purga por alias en todos los ambitos`() = runTest {
        val repo = RepositorioReportesComunidadLocal(prefsOverride = FakeSharedPreferences())
        val comunidad = RepositorioReportesComunidadLocal.ambitoComunidad("com-1")
        val evento = RepositorioReportesComunidadLocal.ambitoEvento("evt-1")

        repo.guardarReporte(comunidad, reporte("r-1", reportadorId = "alias-bloqueado", reportadoId = "tercero"))
        repo.guardarReporte(comunidad, reporte("r-2", reportadorId = "otro", reportadoId = "persona"))
        repo.guardarReporte(evento, reporte("r-3", reportadorId = "otro", reportadoId = "otro-alias"))

        repo.configurarBloqueo { it == "alias-bloqueado" }
        assertEquals(listOf("r-2"), repo.listarReportes(comunidad).map { it.id })

        val borrados = repo.purgarDatosDeUsuario { id ->
            id.equals("alias-bloqueado", ignoreCase = true) ||
                id.equals("otro-alias", ignoreCase = true) ||
                id == "persona"
        }

        assertEquals(3, borrados)
        assertTrue(repo.listarReportes(comunidad).isEmpty())
        assertTrue(repo.listarReportes(evento).isEmpty())
        assertTrue(repo.listarReportes(RepositorioReportesComunidadLocal.ambitoComunidad("otra")).isEmpty())
    }
}
