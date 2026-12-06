package com.renea.arete_social.feature.ahorcado.content

import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.contenidoReal
import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.leerAsset
import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Fin
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.aplicar
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Falla si una entrada real viola las reglas: un error de contenido nunca debe llegar a la app. */
class ContenidoAssetsTest {
    private val todas: List<Entrada> by lazy {
        CargadorContenido.parsear(leerAsset(CargadorContenido.ASSET_PALABRAS)) +
            CargadorContenido.parsear(leerAsset(CargadorContenido.ASSET_FRASES)) +
            CargadorContenido.parsear(leerAsset(CargadorContenido.ASSET_CULTURA))
    }

    @Test fun `todo el contenido real cumple las reglas`() {
        assertEquals(emptyList<String>(), ValidadorContenido.problemas(todas))
    }

    @Test fun `cada bolsa alcanza su meta del plan`() {
        for (b in Bolsa.entries) {
            assertEquals("bolsa $b", b.meta, todas.count { it.bolsa == b })
        }
    }

    @Test fun `cada bolsa supera el minimo exigido al cargar`() {
        val c = contenidoReal()
        for (b in Bolsa.entries) assertTrue("bolsa $b", c.bolsa(b).size >= CargadorContenido.MINIMO_EN_APP)
    }

    @Test fun `palabras y frases viven en su archivo`() {
        val palabras = CargadorContenido.parsear(leerAsset(CargadorContenido.ASSET_PALABRAS))
        val frases = CargadorContenido.parsear(leerAsset(CargadorContenido.ASSET_FRASES))
        assertTrue(palabras.all { it.bolsa.esPalabra })
        assertTrue(frases.none { it.bolsa.esPalabra || it.bolsa.esCultura })
        val cultura = CargadorContenido.parsear(leerAsset(CargadorContenido.ASSET_CULTURA))
        assertTrue(cultura.isNotEmpty() && cultura.all { it.bolsa.esCultura })
    }

    @Test fun `ninguna entrada real queda sin fuente ni categoria`() {
        assertTrue(todas.all { it.fuente.isNotBlank() && it.categoria.isNotBlank() })
    }

    @Test fun `las frases de dominio publico citan autor u origen y obra o tradicion`() {
        val f3 = todas.filter { it.bolsa == Bolsa.F3 }
        assertTrue(f3.all { it.fuente.length >= 15 && '(' in it.fuente || "Anónimo" in it.fuente })
    }

    @Test fun `cada entrada real se puede resolver letra a letra sin errores`() {
        val r = Reglas(maxErrores = 1)
        for (e in todas) {
            val objetivo = soloLetras(normalizarTexto(e.texto))
            var s = Estado.nuevo(e.texto)
            for (c in objetivo.toSet()) s = aplicar(s, r, Jugada.Letra(c))
            assertEquals(e.id, Fin.RESUELTO, s.fin)
            assertEquals(e.id, 0, s.errores)
        }
    }

    @Test fun `las bolsas de palabras respetan su rango de largo`() {
        for (e in todas.filter { it.bolsa.esPalabra }) {
            assertTrue(e.id, e.texto.length in e.bolsa.largoMin..e.bolsa.largoMax)
        }
    }
}
