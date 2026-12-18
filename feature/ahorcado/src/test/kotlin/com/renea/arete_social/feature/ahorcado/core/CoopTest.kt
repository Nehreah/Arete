package com.renea.arete_social.feature.ahorcado.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CoopTest {
    private val r4 = ReglasCoop(erroresPorJugador = 4, tiempoTurnoMs = 20_000, tiempoTotalMs = 300_000)

    @Test fun `el estado nuevo requiere jugadores distintos y respeta quien empieza`() {
        assertThrows(IllegalArgumentException::class.java) {
            EstadoCoop.nuevo("sol", "A", "A", empiezaAnfitrion = true)
        }
        val aEmpieza = EstadoCoop.nuevo("sol", "A", "B", empiezaAnfitrion = true)
        assertEquals("A", aEmpieza.turnoDe)
        assertEquals(mapOf("A" to 0, "B" to 0), aEmpieza.errores)
        val bEmpieza = EstadoCoop.nuevo("sol", "A", "B", empiezaAnfitrion = false)
        assertEquals("B", bEmpieza.turnoDe)
    }

    @Test fun `los turnos alternan y los errores se atribuyen al jugador activo`() {
        var c = EstadoCoop.nuevo("gato", "A", "B", empiezaAnfitrion = true)
        c = aplicarCoop(c, r4, Jugada.Letra('G')) // A acierta
        assertEquals("B", c.turnoDe)
        assertEquals(0, c.errores.getValue("A"))
        assertEquals(0, c.errores.getValue("B"))

        c = aplicarCoop(c, r4, Jugada.Letra('Z')) // B falla
        assertEquals("A", c.turnoDe)
        assertEquals(0, c.errores.getValue("A"))
        assertEquals(1, c.errores.getValue("B"))
    }

    @Test fun `un jugador eliminado pierde sus turnos y el companero juega todos los siguientes`() {
        val r2 = ReglasCoop(erroresPorJugador = 2, tiempoTurnoMs = 20_000, tiempoTotalMs = 300_000)
        var c = EstadoCoop.nuevo("gato", "A", "B", empiezaAnfitrion = true)
        c = aplicarCoop(c, r2, Jugada.Letra('Z')) // A falla 1 -> turno B
        c = aplicarCoop(c, r2, Jugada.Letra('G')) // B acierta -> turno A
        c = aplicarCoop(c, r2, Jugada.Letra('X')) // A falla 2 (eliminado) -> turno B
        assertEquals(2, c.errores.getValue("A"))
        assertEquals("B", c.turnoDe)
        assertNull(c.fin)

        // A está eliminado: cada jugada de B mantiene el turno en B.
        c = aplicarCoop(c, r2, Jugada.Letra('A'))
        assertEquals("B", c.turnoDe)
        c = aplicarCoop(c, r2, Jugada.Letra('Q')) // B falla 1, sigue vivo -> sigue B
        assertEquals(1, c.errores.getValue("B"))
        assertEquals("B", c.turnoDe)
        c = aplicarCoop(c, r2, Jugada.Completa("gato"))
        assertEquals(Fin.RESUELTO, c.fin)
    }

    @Test fun `cuando ambos se quedan sin errores la partida termina en SIN_INTENTOS`() {
        val r1 = ReglasCoop(erroresPorJugador = 1, tiempoTurnoMs = 20_000, tiempoTotalMs = 300_000)
        var c = EstadoCoop.nuevo("gato", "A", "B", empiezaAnfitrion = true)
        c = aplicarCoop(c, r1, Jugada.Letra('Z')) // A eliminado -> turno B
        assertNull(c.fin)
        c = aplicarCoop(c, r1, Jugada.Letra('X')) // B eliminado -> fin
        assertEquals(Fin.SIN_INTENTOS, c.fin)
        assertEquals(Fin.SIN_INTENTOS, c.base.fin)
    }

    @Test fun `tiempo agotado suma un error al jugador activo y pasa el turno`() {
        var c = EstadoCoop.nuevo("gato", "A", "B", empiezaAnfitrion = true)
        c = aplicarCoop(c, r4, Jugada.TiempoAgotado)
        assertEquals(1, c.errores.getValue("A"))
        assertEquals(0, c.errores.getValue("B"))
        assertEquals("B", c.turnoDe)
    }

    @Test fun `jugada invalida o posterior al final no cambia estado ni turno`() {
        val inicial = EstadoCoop.nuevo("gato", "A", "B", empiezaAnfitrion = true)
        val c1 = aplicarCoop(inicial, r4, Jugada.Letra('G'))
        assertEquals(c1, aplicarCoop(c1, r4, Jugada.Letra('G'))) // repetida

        val resuelto = aplicarCoop(c1, r4, Jugada.Completa("gato"))
        assertEquals(Fin.RESUELTO, resuelto.fin)
        assertEquals(resuelto, aplicarCoop(resuelto, r4, Jugada.Letra('A')))
    }

    @Test fun `terminarPorTiempoCoop cierra como SIN_TIEMPO y no pisa un final anterior`() {
        val c = EstadoCoop.nuevo("sol", "A", "B", empiezaAnfitrion = true)
        val sinTiempo = terminarPorTiempoCoop(c)
        assertEquals(Fin.SIN_TIEMPO, sinTiempo.fin)
        assertEquals(Fin.SIN_TIEMPO, sinTiempo.base.fin)

        val resuelto = aplicarCoop(c, r4, Jugada.Completa("sol"))
        assertEquals(Fin.RESUELTO, terminarPorTiempoCoop(resuelto).fin)
    }
}
