package com.renea.arete_social.feature.ahorcado.content

import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.contenidoReal
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DificultadCoopTest {
    @Test fun `cada nivel cooperativo usa su bolsa y su tiempo total`() {
        assertEquals(listOf(Bolsa.F1, Bolsa.F2, Bolsa.F3), DificultadCoop.entries.map { it.bolsa })
        assertEquals(300_000L, AhorcadoBalance.reglasCoop(Bolsa.F1).tiempoTotalMs)
        assertEquals(360_000L, AhorcadoBalance.reglasCoop(Bolsa.F2).tiempoTotalMs)
        assertEquals(480_000L, AhorcadoBalance.reglasCoop(Bolsa.F3).tiempoTotalMs)
        for (d in DificultadCoop.entries) {
            val r = AhorcadoBalance.reglasCoop(d.bolsa)
            assertEquals(4, r.erroresPorJugador)
            assertEquals(20_000L, r.tiempoTurnoMs)
        }
    }

    @Test fun `reglasCoop rechaza bolsas que no son de frases`() {
        assertTrue(runCatching { AhorcadoBalance.reglasCoop(Bolsa.P1) }.isFailure)
        assertTrue(runCatching { AhorcadoBalance.reglasCoop(Bolsa.C1) }.isFailure)
    }

    @Test fun `todas las frases cooperativas caben holgadas en su tiempo total`() {
        val c = contenidoReal()
        for (d in DificultadCoop.entries) {
            val r = AhorcadoBalance.reglasCoop(d.bolsa)
            for (e in c.bolsa(d.bolsa)) {
                val distintas = soloLetras(normalizarTexto(e.texto)).toSet().size
                assertTrue(
                    "${e.id} necesita demasiadas letras para ${r.tiempoTotalMs} ms",
                    distintas * AhorcadoBalance.MS_POR_JUGADA_RAZONABLE <= r.tiempoTotalMs
                )
            }
        }
    }
}
