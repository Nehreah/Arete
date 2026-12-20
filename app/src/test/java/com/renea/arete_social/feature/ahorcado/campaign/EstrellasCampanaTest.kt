package com.renea.arete_social.feature.ahorcado.campaign

import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Fin
import com.renea.arete_social.feature.ahorcado.core.estrellas
import org.junit.Assert.assertEquals
import org.junit.Test

/** La tabla de estrellas del plan para los topes de errores de la campaña (6, 5, 4 y 3). */
class EstrellasCampanaTest {
    private fun resuelta(errores: Int) = Estado(objetivo = "A", errores = errores, fin = Fin.RESUELTO)

    private fun conTiempo(errores: Int, tope: Int, restanteMs: Long = 100_000L, totalMs: Long = 100_000L) =
        estrellas(resuelta(errores), tope, restanteMs, totalMs)

    @Test fun `topes de la campana y sus umbrales segun el plan`() {
        // tope -> (maximo para 2 estrellas, maximo para 3 estrellas)
        val tabla = mapOf(6 to (3 to 1), 5 to (2 to 1), 4 to (2 to 1), 3 to (1 to 1))
        for ((tope, esperado) in tabla) {
            assertEquals("tope $tope: 2 estrellas", esperado.first, ReglaEstrellas.maxErroresParaDos(tope))
            assertEquals("tope $tope: 3 estrellas", esperado.second, ReglaEstrellas.maxErroresParaTres(tope))
        }
    }

    @Test fun `tope 6`() {
        assertEquals(3, conTiempo(0, 6)); assertEquals(3, conTiempo(1, 6))
        assertEquals(2, conTiempo(2, 6)); assertEquals(2, conTiempo(3, 6))
        assertEquals(1, conTiempo(4, 6)); assertEquals(1, conTiempo(5, 6))
    }

    @Test fun `tope 5`() {
        assertEquals(3, conTiempo(1, 5)); assertEquals(2, conTiempo(2, 5)); assertEquals(1, conTiempo(3, 5)); assertEquals(1, conTiempo(4, 5))
    }

    @Test fun `tope 4`() {
        assertEquals(3, conTiempo(1, 4)); assertEquals(2, conTiempo(2, 4)); assertEquals(1, conTiempo(3, 4))
    }

    @Test fun `tope 3 del jefe del mundo 4`() {
        assertEquals(3, conTiempo(0, 3)); assertEquals(3, conTiempo(1, 3))
        assertEquals(1, conTiempo(2, 3))
    }

    @Test fun `tres estrellas piden mas de la mitad del tiempo`() {
        assertEquals(3, estrellas(resuelta(0), 6, restanteMs = 60_001L, totalMs = 120_000L))
        assertEquals(2, estrellas(resuelta(0), 6, restanteMs = 60_000L, totalMs = 120_000L)) // justo la mitad no basta
        assertEquals(2, estrellas(resuelta(0), 6, restanteMs = 0L, totalMs = 120_000L))
        assertEquals(1, estrellas(resuelta(5), 6, restanteMs = 0L, totalMs = 120_000L))
    }

    @Test fun `sin resolver no hay estrellas`() {
        for (fin in listOf(Fin.SIN_INTENTOS, Fin.SIN_TIEMPO, null)) {
            assertEquals("fin $fin", 0, estrellas(Estado(objetivo = "A", errores = 0, fin = fin), 6, 100_000L, 100_000L))
        }
    }

    @Test fun `el texto explicativo coincide con el nucleo para cualquier tope`() {
        for (tope in 1..10) {
            for (errores in 0..tope) {
                val dos = ReglaEstrellas.maxErroresParaDos(tope)
                val tres = ReglaEstrellas.maxErroresParaTres(tope)
                val esperado = when {
                    errores <= tres -> 3
                    errores <= dos -> 2
                    else -> 1
                }
                assertEquals("tope $tope, errores $errores", esperado, conTiempo(errores, tope))
            }
        }
    }

    @Test fun `la explicacion en pantalla`() {
        assertEquals(
            "★ completar el texto · ★★ con hasta 3 errores · ★★★ con hasta 1 error y más de la mitad del tiempo",
            ReglaEstrellas.descripcion(6)
        )
        assertEquals(
            "★ completar el texto · ★★ con hasta 1 error · ★★★ con hasta 1 error y más de la mitad del tiempo",
            ReglaEstrellas.descripcion(3)
        )
    }

    @Test fun `estrellas como texto se distinguen por la forma`() {
        assertEquals("☆☆☆", textoEstrellas(0))
        assertEquals("★☆☆", textoEstrellas(1))
        assertEquals("★★☆", textoEstrellas(2))
        assertEquals("★★★", textoEstrellas(3))
        assertEquals("★★★", textoEstrellas(9))
        assertEquals("☆☆☆", textoEstrellas(-1))
    }
}
