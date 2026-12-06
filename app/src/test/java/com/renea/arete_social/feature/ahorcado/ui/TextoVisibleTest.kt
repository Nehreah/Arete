package com.renea.arete_social.feature.ahorcado.ui

import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.aplicar
import com.renea.arete_social.feature.ahorcado.core.esLetra
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextoVisibleTest {
    @Test fun `los huecos conservan espacios y signos y muestran la tilde original`() {
        assertEquals("Á_B__", textoVisible("árbol", setOf('A', 'B'), revelarTodo = false))
        assertEquals("A_AÑA", textoVisible("araña", setOf('A', 'Ñ'), revelarTodo = false))
        assertEquals("__ ___, _.", textoVisible("No hay, a.", emptySet(), revelarTodo = false))
    }

    @Test fun `un texto de varias palabras solo se parte en los espacios`() {
        val v = textoVisible("Más vale tarde que nunca", setOf('A'), false)
        assertEquals("_Á_ _A__ _A___ ___ ____A", v)
        assertEquals(5, v.split(' ').size)
        assertTrue(v.none { it == '\u00A0' })
    }

    @Test fun `al terminar no queda ningun hueco`() {
        assertEquals("ÁRBOL", textoVisible("árbol", emptySet(), revelarTodo = true))
        assertEquals("AÑO NUEVO", textoVisible("año nuevo", emptySet(), revelarTodo = true))
    }

    @Test fun `el lector de pantalla lee huecos en vez de guiones bajos`() {
        assertEquals("G, hueco, T, hueco", descripcionAccesible("gato", setOf('G', 'T'), false))
        assertEquals("hueco, A. hueco, hueco", descripcionAccesible("sa es", setOf('A'), false))
    }

    @Test fun `el tiempo se redondea hacia arriba como cuenta atras`() {
        assertEquals("2:00", formatoTiempo(120_000))
        assertEquals("2:00", formatoTiempo(119_001))
        assertEquals("1:59", formatoTiempo(119_000))
        assertEquals("0:59", formatoTiempo(59_000))
        assertEquals("0:01", formatoTiempo(1))
        assertEquals("0:00", formatoTiempo(0))
        assertEquals("0:00", formatoTiempo(-500))
        assertEquals("1:01", formatoTiempo(61_000))
    }

    @Test fun `el muneco avanza proporcional al tope y el ultimo error lo completa`() {
        for (max in 3..6) {
            assertEquals(0, etapaMuneco(0, max))
            assertEquals(ETAPAS_MUNECO, etapaMuneco(max, max))
            var anterior = 0
            for (e in 1 until max) {
                val etapa = etapaMuneco(e, max)
                assertTrue("max=$max e=$e", etapa in 1 until ETAPAS_MUNECO)
                assertTrue(etapa >= anterior)
                anterior = etapa
            }
        }
        for (e in 1..5) assertEquals(e, etapaMuneco(e, 6)) // con 6 errores, una parte por error
        assertEquals(ETAPAS_MUNECO, etapaMuneco(10, 6))
    }

    @Test fun `las falladas salen en orden alfabetico con la Ñ entre N y O`() {
        val e = Estado.nuevo("gato")
        assertEquals("B, K, Ñ, Z", letrasFalladas(e.copy(falladas = setOf('Z', 'Ñ', 'K', 'B'))))
        assertEquals("N, Ñ, O", letrasFalladas(e.copy(falladas = setOf('O', 'Ñ', 'N'))))
    }

    @Test fun `el aviso dice si la letra estaba y cuantos errores van`() {
        val r = Reglas()
        val a = Estado.nuevo("gato")
        val ok = aplicar(a, r, Jugada.Letra('G'))
        assertEquals("La G sí está.", avisoJugada(a, ok, Jugada.Letra('G'), 6))
        val mal = aplicar(ok, r, Jugada.Letra('z'))
        assertEquals("La Z no está. Errores: 1 de 6.", avisoJugada(ok, mal, Jugada.Letra('z'), 6))
        val completa = aplicar(a, r, Jugada.Completa("perro"))
        assertEquals("Esa no es. Errores: 1 de 6.", avisoJugada(a, completa, Jugada.Completa("perro"), 6))
        assertEquals("¡Correcto!", avisoJugada(a, aplicar(a, r, Jugada.Completa("gato")), Jugada.Completa("gato"), 6))
    }

    @Test fun `el teclado tiene las 27 letras con Ñ entre N y O`() {
        assertEquals(27, LETRAS_TECLADO.size)
        assertEquals(27, LETRAS_TECLADO.toSet().size)
        assertTrue(LETRAS_TECLADO.all { it.esLetra() })
        assertEquals('N', LETRAS_TECLADO[LETRAS_TECLADO.indexOf('Ñ') - 1])
        assertEquals('O', LETRAS_TECLADO[LETRAS_TECLADO.indexOf('Ñ') + 1])
    }

    @Test fun `las teclas nunca bajan de 48 dp de ancho en pantallas normales`() {
        assertEquals(6, columnasTeclado(344f))
        assertEquals(4, columnasTeclado(100f))
        assertEquals(9, columnasTeclado(1200f))
        var w = 220
        while (w <= 900) {
            val c = columnasTeclado(w.toFloat())
            val ancho = (w - 4f * (c - 1)) / c
            assertTrue("ancho=$w columnas=$c tecla=$ancho", ancho >= TECLA_MIN_DP)
            w += 5
        }
        assertTrue(TECLA_MIN_DP >= 48f)
    }
}
