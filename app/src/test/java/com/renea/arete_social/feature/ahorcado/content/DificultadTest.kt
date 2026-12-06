package com.renea.arete_social.feature.ahorcado.content

import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.contenidoReal
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras
import com.renea.arete_social.feature.ahorcado.data.PartidaGuardada
import com.renea.arete_social.feature.ahorcado.data.PartidaGuardadaCodec
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dificultades del modo libre, incluidas las tres de cultura pop (anime, personajes, películas y series). */
class DificultadTest {
    @Test fun `cada dificultad usa su bolsa`() {
        assertEquals(
            listOf("P1", "P2", "C1", "C2", "C3"),
            Dificultad.entries.map { it.bolsa.name }
        )
    }

    @Test fun `las de cultura no hablan de letras y las de palabras si`() {
        assertEquals("Palabras de 4 a 6 letras", Dificultad.FACIL.detalle)
        assertTrue(Dificultad.CULTURA_FACIL.detalle.isNotBlank() && !Dificultad.CULTURA_FACIL.detalle.startsWith("Palabras"))
    }

    @Test fun `los nombres guardados se reconocen`() {
        for (d in Dificultad.entries) assertEquals(d, Dificultad.desdeNombre(d.name))
        assertNull(Dificultad.desdeNombre("CULTURA"))
    }

    @Test fun `una partida de cultura se guarda y se lee`() {
        val p = PartidaGuardada(1L, "c3_005", Dificultad.CULTURA_DIFICIL, 6, 120_000, null, 0, emptyList())
        assertEquals(p, PartidaGuardadaCodec.decode(PartidaGuardadaCodec.encode(p)))
    }

    @Test fun `todo texto de cultura se puede jugar y cuenta como jugar con Michi`() {
        val c = contenidoReal()
        val libre = AhorcadoBalance.reglasLibre()
        for (b in listOf(Bolsa.C1, Bolsa.C2, Bolsa.C3)) {
            assertEquals(b.meta, c.bolsa(b).size)
            for (e in c.bolsa(b)) {
                val distintas = soloLetras(normalizarTexto(e.texto)).toSet().size
                assertTrue("${e.id} cabe en el tiempo libre", distintas * AhorcadoBalance.MS_POR_JUGADA_RAZONABLE <= libre.tiempoTotalMs)
                assertEquals(
                    e.id,
                    AhorcadoBalance.MIN_TURNOS_RECOMPENSA.coerceAtMost(distintas).coerceAtLeast(1),
                    AhorcadoBalance.minimoTurnos(e.texto)
                )
            }
        }
    }

    @Test fun `las bolsas de cultura dicen su origen y usan pistas conocidas`() {
        val permitidas = setOf(
            "Anime", "Personaje de anime", "Película", "Serie",
            "Personaje de película", "Personaje de serie", "Personaje de dibujos animados"
        )
        val c = contenidoReal()
        for (b in listOf(Bolsa.C1, Bolsa.C2, Bolsa.C3)) for (e in c.bolsa(b)) {
            assertTrue("${e.id}: pista ${e.categoria}", e.categoria in permitidas)
            assertTrue("${e.id}: fuente", e.fuente.length > 10)
            assertTrue("${e.id}: ${e.texto} sin dígitos", e.texto.none { it.isDigit() })
        }
        // Mezcla real de los cuatro tipos que se pidieron en cada nivel de fama.
        for (b in listOf(Bolsa.C1, Bolsa.C2, Bolsa.C3)) {
            val cats = c.bolsa(b).map { it.categoria }.toSet()
            assertTrue("$b trae anime, personajes, películas y series", cats.containsAll(setOf("Anime", "Personaje de anime", "Película", "Serie")))
        }
    }
}
