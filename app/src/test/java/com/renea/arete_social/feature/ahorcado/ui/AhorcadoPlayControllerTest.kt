package com.renea.arete_social.feature.ahorcado.ui

import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.entrada
import com.renea.arete_social.feature.ahorcado.content.Dificultad
import com.renea.arete_social.feature.ahorcado.core.Fin
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.RelojFalso
import com.renea.arete_social.feature.ahorcado.data.PartidaGuardada
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AhorcadoPlayControllerTest {
    private val reloj = RelojFalso()
    private val gato = entrada(id = "p1_001", texto = "gato")
    private val arana = entrada(id = "p1_009", texto = "araña")
    private val reglas = AhorcadoBalance.reglasLibre()

    private fun nueva(e: com.renea.arete_social.feature.ahorcado.content.Entrada = gato, sesion: String? = "s1") =
        AhorcadoPlayController.nueva(e, Dificultad.FACIL, 42L, reglas, sesion, reloj)

    private fun AhorcadoPlayController.letras(s: String) = s.forEach { letra(it) }

    @Test fun `empieza jugando con todo el tiempo`() {
        val c = nueva()
        assertEquals(FasePartida.Jugando, c.fase)
        assertEquals(120_000L, c.restanteMs)
        assertEquals(0, c.estado.turnos)
    }

    @Test fun `acertar y fallar`() {
        val c = nueva()
        assertTrue(c.letra('G')); assertEquals(0, c.estado.errores)
        assertTrue(c.letra('Z')); assertEquals(1, c.estado.errores)
        assertEquals(2, c.estado.turnos)
        assertTrue(c.aviso.contains("Errores: 1 de 6"))
    }

    @Test fun `una letra repetida no gasta turno`() {
        val c = nueva()
        c.letra('G')
        assertFalse(c.letra('G')); assertFalse(c.letra('g'))
        assertEquals(1, c.estado.turnos); assertEquals(1, c.jugadas.size)
    }

    @Test fun `la Ñ y las tildes se aceptan`() {
        val c = nueva(arana)
        assertTrue(c.letra('ñ'))
        assertTrue('Ñ' in c.estado.acertadas)
        assertFalse(c.letra('Ñ'))
    }

    @Test fun `resolver termina la partida y no admite mas jugadas`() {
        val c = nueva()
        c.letras("GATO")
        assertEquals(FasePartida.Terminada, c.fase)
        assertEquals(Fin.RESUELTO, c.estado.fin)
        assertTrue(c.resultado.resuelto)
        assertFalse(c.letra('Z'))
        assertEquals(4, c.estado.turnos)
    }

    @Test fun `palabra completa acierta con tildes y signos y falla con un error`() {
        val ok = nueva(); assertTrue(ok.completa("  ¡Gato! "))
        assertEquals(Fin.RESUELTO, ok.estado.fin)
        val mal = nueva(); assertTrue(mal.completa("perro"))
        assertEquals(1, mal.estado.errores); assertEquals(FasePartida.Jugando, mal.fase)
        assertFalse(mal.completa("¿?")) // sin letras: no es jugada
    }

    @Test fun `seis errores terminan sin intentos`() {
        val c = nueva()
        c.letras("BCDEFH")
        assertEquals(FasePartida.Terminada, c.fase)
        assertEquals(Fin.SIN_INTENTOS, c.estado.fin)
        assertFalse(c.resultado.resuelto)
    }

    @Test fun `al vencer el tiempo termina como no resuelta`() {
        val c = nueva(); c.letra('G')
        reloj.avanzar(119_000); c.tick()
        assertEquals(FasePartida.Jugando, c.fase)
        reloj.avanzar(1_000); c.tick()
        assertEquals(FasePartida.Terminada, c.fase)
        assertEquals(Fin.SIN_TIEMPO, c.estado.fin)
        assertEquals(0L, c.restanteMs)
        assertFalse(c.resultado.resuelto)
    }

    @Test fun `nada se juega fuera de tiempo aunque no llegara el tick`() {
        val c = nueva()
        reloj.avanzar(130_000)
        assertFalse(c.letra('G'))
        assertEquals(Fin.SIN_TIEMPO, c.estado.fin)
        assertTrue(c.jugadas.isEmpty())
    }

    @Test fun `la pausa congela el tiempo y no se juega en pausa`() {
        val c = nueva()
        reloj.avanzar(10_000); c.pausar()
        assertEquals(FasePartida.Pausada, c.fase)
        reloj.avanzar(50_000)
        assertFalse(c.letra('G'))
        c.reanudar(); reloj.avanzar(10_000); c.tick()
        assertEquals(20_000L, c.transcurridoMs())
        assertEquals(100_000L, c.restanteMs)
    }

    @Test fun `pausar con el tiempo ya vencido termina la partida`() {
        val c = nueva()
        reloj.avanzar(121_000); c.pausar()
        assertEquals(FasePartida.Terminada, c.fase)
        assertEquals(Fin.SIN_TIEMPO, c.estado.fin)
    }

    @Test fun `reanudar solo sirve desde la pausa`() {
        val c = nueva(); c.reanudar()
        assertEquals(FasePartida.Jugando, c.fase)
        c.letras("GATO"); c.reanudar(); c.pausar()
        assertEquals(FasePartida.Terminada, c.fase)
    }

    @Test fun `onCambio avisa tras jugada pausa y fin`() {
        val c = nueva(); var n = 0
        c.onCambio = { n++ }
        c.letra('G'); assertEquals(1, n)
        c.letra('G'); assertEquals(1, n) // rechazada: no avisa
        c.pausar(); assertEquals(2, n)
        c.pausar(); assertEquals(2, n)
        c.reanudar(); c.letras("ATO"); assertEquals(5, n) // 3 jugadas más; la última también termina
    }

    @Test fun `guardar y restaurar reproduce la partida y queda en pausa`() {
        val c = nueva(arana)
        c.letra('A'); c.letra('Z'); reloj.avanzar(33_000)
        val g = c.aGuardada()
        assertEquals(PartidaGuardada(42L, "p1_009", Dificultad.FACIL, 6, 120_000, "s1", 33_000, listOf(Jugada.Letra('A'), Jugada.Letra('Z'))), g)
        val r = AhorcadoPlayController.restaurar(g, arana, reloj)!!
        assertEquals(c.estado, r.estado)
        assertEquals(FasePartida.Pausada, r.fase)
        assertEquals(33_000L, r.transcurridoMs())
        assertEquals("s1", r.sesionId)
        r.reanudar(); reloj.avanzar(7_000)
        assertEquals(40_000L, r.transcurridoMs())
        assertTrue(r.letra('R'))
    }

    @Test fun `restaurar una partida sin sesion sigue siendo practica`() {
        val g = nueva(sesion = null).also { it.letra('G') }.aGuardada()
        assertNull(AhorcadoPlayController.restaurar(g, gato, reloj)!!.sesionId)
    }

    private fun guardada(vararg j: Jugada, entradaId: String = "p1_001", errores: Int = 6, transcurrido: Long = 1_000) =
        PartidaGuardada(1L, entradaId, Dificultad.FACIL, errores, 120_000, null, transcurrido, j.toList())

    @Test fun `restaurar rechaza lo que no se puede reproducir`() {
        assertNull(AhorcadoPlayController.restaurar(guardada(entradaId = "p1_002"), gato, reloj))
        assertNull(AhorcadoPlayController.restaurar(guardada(Jugada.Letra('G'), Jugada.Letra('G')), gato, reloj))
        assertNull(AhorcadoPlayController.restaurar(guardada(Jugada.TiempoAgotado), gato, reloj))
        assertNull(AhorcadoPlayController.restaurar(guardada(Jugada.Letra('?')), gato, reloj))
        assertNull(AhorcadoPlayController.restaurar(guardada(errores = 0), gato, reloj))
        val tras = arrayOf<Jugada>(Jugada.Letra('G'), Jugada.Letra('A'), Jugada.Letra('T'), Jugada.Letra('O'), Jugada.Letra('Z'))
        assertNull(AhorcadoPlayController.restaurar(guardada(*tras), gato, reloj)) // jugada después del final
    }

    @Test fun `restaurar una partida ya terminada la deja terminada`() {
        val r = AhorcadoPlayController.restaurar(
            guardada(Jugada.Letra('G'), Jugada.Letra('A'), Jugada.Letra('T'), Jugada.Letra('O')), gato, reloj
        )!!
        assertEquals(FasePartida.Terminada, r.fase)
        assertTrue(r.resultado.resuelto)
    }

    @Test fun `restaurar con el tiempo agotado la termina sin resolver`() {
        val r = AhorcadoPlayController.restaurar(guardada(Jugada.Letra('G'), transcurrido = 120_000), gato, reloj)!!
        assertEquals(FasePartida.Terminada, r.fase)
        assertEquals(Fin.SIN_TIEMPO, r.estado.fin)
    }

    @Test fun `restaurar es determinista`() {
        val g = guardada(Jugada.Letra('G'), Jugada.Letra('Z'), Jugada.Completa("pato"))
        assertEquals(
            AhorcadoPlayController.restaurar(g, gato, reloj)!!.estado,
            AhorcadoPlayController.restaurar(g, gato, reloj)!!.estado
        )
        assertNotNull(AhorcadoPlayController.restaurar(g, gato, reloj))
    }

    @Test fun `el resultado y las reglas salen para el puente`() {
        val c = nueva(); c.letras("GATO")
        assertEquals(Reglas(6, 120_000), c.reglas)
        assertEquals(c.jugadas, "GATO".map { Jugada.Letra(it) })
        assertEquals(4, c.resultado.turnos)
    }
}
