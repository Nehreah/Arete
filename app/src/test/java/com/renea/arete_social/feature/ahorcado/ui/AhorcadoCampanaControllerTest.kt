package com.renea.arete_social.feature.ahorcado.ui

import com.renea.arete_social.feature.ahorcado.campaign.CatalogoCampana
import com.renea.arete_social.feature.ahorcado.campaign.NivelSpec
import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.contenidoReal
import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.entrada
import com.renea.arete_social.feature.ahorcado.content.Dificultad
import com.renea.arete_social.feature.ahorcado.core.Fin
import com.renea.arete_social.feature.ahorcado.core.RelojFalso
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El controlador jugando un nivel de campaña: reglas del nivel, estrellas y partida guardada. */
class AhorcadoCampanaControllerTest {
    private val reloj = RelojFalso()
    private val contenido = contenidoReal()
    private val n11: NivelSpec = CatalogoCampana.nivel("m1n1")!! // «dedo», 6 errores, 2:00

    private fun entradaDe(n: NivelSpec) = contenido.entrada(n.entradaId)!!

    private fun nueva(n: NivelSpec = n11, sesion: String? = "s1") =
        AhorcadoPlayController.nueva(entradaDe(n), Dificultad.FACIL, 0L, n.reglas(), sesion, reloj, n)

    private fun AhorcadoPlayController.fallar(cuantas: Int) {
        for (c in "ZXWQKJ".take(cuantas)) letra(c)
    }

    private fun AhorcadoPlayController.resolver() {
        for (c in soloLetras(normalizarTexto(entrada.texto)).toSet()) letra(c)
    }

    @Test fun `un nivel juega con las reglas del nivel`() {
        val c = nueva()
        assertEquals(n11, c.nivel)
        assertEquals(n11.reglas(), c.reglas)
        assertEquals(n11.tiempoMs, c.restanteMs)
        assertEquals("p1_051", c.entrada.id)
    }

    @Test fun `mientras se juega no hay estrellas`() {
        val c = nueva()
        c.letra('D')
        assertEquals(0, c.estrellasGanadas())
    }

    @Test fun `resolver rapido y sin errores da 3 estrellas`() {
        val c = nueva(); c.resolver()
        assertEquals(Fin.RESUELTO, c.estado.fin)
        assertEquals(3, c.estrellasGanadas())
    }

    @Test fun `resolver sin errores pero gastando mas de la mitad del tiempo da 2`() {
        val c = nueva()
        reloj.avanzar(61_000)
        c.resolver()
        assertEquals(Fin.RESUELTO, c.estado.fin)
        assertEquals(2, c.estrellasGanadas())
    }

    @Test fun `los errores bajan las estrellas segun el tope del nivel`() {
        val tres = nueva().also { it.fallar(1); it.resolver() }
        assertEquals(3, tres.estrellasGanadas()) // 1 error: dentro de tope/4
        val dos = nueva().also { it.fallar(3); it.resolver() }
        assertEquals(2, dos.estrellasGanadas()) // 3 de 6: tope/2
        val una = nueva().also { it.fallar(5); it.resolver() }
        assertEquals(1, una.estrellasGanadas())
    }

    @Test fun `perder por errores o por tiempo no da estrellas`() {
        val sinIntentos = nueva().also { it.fallar(6) }
        assertEquals(Fin.SIN_INTENTOS, sinIntentos.estado.fin)
        assertEquals(0, sinIntentos.estrellasGanadas())
        val sinTiempo = nueva().also { reloj.avanzar(n11.tiempoMs); it.tick() }
        assertEquals(Fin.SIN_TIEMPO, sinTiempo.estado.fin)
        assertEquals(0, sinTiempo.estrellasGanadas())
    }

    @Test fun `la partida libre nunca da estrellas`() {
        val gato = entrada(id = "p1_001", texto = "gato")
        val c = AhorcadoPlayController.nueva(gato, Dificultad.FACIL, 1L, AhorcadoBalance.reglasLibre(), "s1", reloj)
        assertNull(c.nivel)
        for (ch in "GATO") c.letra(ch)
        assertEquals(Fin.RESUELTO, c.estado.fin)
        assertEquals(0, c.estrellasGanadas())
    }

    @Test fun `la partida guardada lleva el nivel y se restaura igual`() {
        val c = nueva()
        c.letra('D'); c.letra('Z'); reloj.avanzar(5_000)
        val g = c.aGuardada()
        assertEquals("m1n1", g.nivelId)
        assertEquals(n11.maxErrores, g.maxErrores)
        assertEquals(n11.tiempoMs, g.tiempoTotalMs)
        val r = AhorcadoPlayController.restaurar(g, entradaDe(n11), reloj, n11)!!
        assertEquals(c.estado, r.estado)
        assertEquals(n11, r.nivel)
        assertEquals(FasePartida.Pausada, r.fase)
        assertEquals(5_000L, r.transcurridoMs())
    }

    @Test fun `una campana ya resuelta conserva sus estrellas al restaurarse`() {
        val c = nueva(); c.resolver()
        val r = AhorcadoPlayController.restaurar(c.aGuardada(), entradaDe(n11), reloj, n11)!!
        assertEquals(FasePartida.Terminada, r.fase)
        assertEquals(3, r.estrellasGanadas())
    }

    @Test fun `restaurar rechaza lo que no coincide con el nivel`() {
        val g = nueva().also { it.letra('D') }.aGuardada()
        val e = entradaDe(n11)
        assertNull("campaña restaurada como libre", AhorcadoPlayController.restaurar(g, e, reloj, null))
        val libre = g.copy(nivelId = null)
        assertNull("libre restaurada como campaña", AhorcadoPlayController.restaurar(libre, e, reloj, n11))
        assertNull("errores reajustados", AhorcadoPlayController.restaurar(g.copy(maxErrores = n11.maxErrores + 1), e, reloj, n11))
        assertNull("tiempo reajustado", AhorcadoPlayController.restaurar(g.copy(tiempoTotalMs = n11.tiempoMs + 5_000), e, reloj, n11))
        val n12 = CatalogoCampana.nivel("m1n2")!!
        assertNull("otro nivel", AhorcadoPlayController.restaurar(g, entradaDe(n12), reloj, n12))
        assertTrue(AhorcadoPlayController.restaurar(g, e, reloj, n11) != null)
    }
}
