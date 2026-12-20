package com.renea.arete_social.feature.ahorcado.data

import com.renea.arete_social.feature.ahorcado.content.Dificultad
import com.renea.arete_social.feature.ahorcado.core.Jugada
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PartidaGuardadaCampanaTest {
    private fun partida(nivel: String? = "m2n3") = PartidaGuardada(
        semilla = 0L, entradaId = "p2_036", dificultad = Dificultad.FACIL, maxErrores = 6,
        tiempoTotalMs = 90_000, sesionId = "s1", transcurridoMs = 12_000,
        jugadas = listOf(Jugada.Letra('A'), Jugada.Completa("MONTANA")), nivelId = nivel
    )

    @Test fun `el nivel de campana se guarda y se lee`() {
        assertEquals(partida(), PartidaGuardadaCodec.decode(PartidaGuardadaCodec.encode(partida())))
        assertEquals("m2n3", PartidaGuardadaCodec.decode(PartidaGuardadaCodec.encode(partida()))!!.nivelId)
    }

    @Test fun `una partida libre no escribe nivel y se sigue leyendo como antes`() {
        val texto = PartidaGuardadaCodec.encode(partida(nivel = null))
        assertFalse(texto.contains("nivel="))
        assertNull(PartidaGuardadaCodec.decode(texto)!!.nivelId)
    }

    @Test fun `una guardada de la Fase 3 sin la linea de nivel sigue siendo valida`() {
        val vieja = "v=1\nsemilla=42\nentrada=p1_001\ndif=FACIL\nerrores=6\ntiempo=120000\ntranscurrido=0\njugadas="
        assertNull(PartidaGuardadaCodec.decode(vieja)!!.nivelId)
    }

    @Test fun `un nivel con formato invalido descarta la partida`() {
        for (malo in listOf("m9n1", "m1n6", "m0n1", "x", "m1n1x", "")) {
            val texto = PartidaGuardadaCodec.encode(partida()).replace("nivel=m2n3", "nivel=$malo")
            assertNull("nivel «$malo»", PartidaGuardadaCodec.decode(texto))
        }
    }

    @Test fun `el store guarda el nivel en la partida y el progreso aparte`() {
        val s = InMemoryAhorcadoStore()
        s.guardarPartida(partida())
        assertEquals("m2n3", s.cargarPartida()!!.nivelId)
        s.borrarPartida() // abandonar o terminar no toca el progreso
        assertNull(s.cargarPartida())
    }
}
