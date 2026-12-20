package com.renea.arete_social.feature.ahorcado.integration

import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.contenidoReal
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras
import com.renea.arete_social.feature.tamagotchi.model.RecompensaJuego
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AhorcadoRewardPolicyTest {
    private val min = AhorcadoBalance.MIN_TURNOS_RECOMPENSA

    @Test fun `sin resolver no hay recompensa aunque se jugaran muchos turnos`() {
        assertEquals(RecompensaJuego.Ninguna, AhorcadoRewardPolicy.decidir(resuelto = false, turnos = 30, estrellas = 3))
    }

    @Test fun `resolver con menos del minimo de turnos no cuenta`() {
        assertEquals(RecompensaJuego.Ninguna, AhorcadoRewardPolicy.decidir(true, min - 1, 3))
    }

    @Test fun `resolver con el minimo cuenta como jugar sin XP extra en modo libre`() {
        assertEquals(RecompensaJuego(aplicarJugar = true, xpExtra = 0), AhorcadoRewardPolicy.decidir(true, min, estrellas = 0))
    }

    @Test fun `en campana las estrellas dan XP extra con tope`() {
        assertEquals(2, AhorcadoRewardPolicy.decidir(true, min, 2).xpExtra)
        assertEquals(AhorcadoBalance.MAX_ESTRELLAS, AhorcadoRewardPolicy.decidir(true, min, 99).xpExtra)
        assertEquals(0, AhorcadoRewardPolicy.decidir(true, min, -4).xpExtra)
    }

    @Test fun `el minimo nunca supera las letras distintas del texto`() {
        assertEquals(min, AhorcadoBalance.minimoTurnos("gato"))
        assertEquals(2, AhorcadoBalance.minimoTurnos("papa"))
        assertEquals(2, AhorcadoBalance.minimoTurnos("¡Papá!"))
        assertEquals(1, AhorcadoBalance.minimoTurnos("aaa"))
    }

    @Test fun `toda palabra real se puede resolver letra a letra y cuenta como jugar`() {
        val c = contenidoReal()
        for (e in c.bolsa(com.renea.arete_social.feature.ahorcado.content.Bolsa.P1) +
            c.bolsa(com.renea.arete_social.feature.ahorcado.content.Bolsa.P2)) {
            val turnos = soloLetras(normalizarTexto(e.texto)).toSet().size
            val r = AhorcadoRewardPolicy.decidir(true, turnos, 0, AhorcadoBalance.minimoTurnos(e.texto))
            assertTrue("${e.id} no podría recompensarse", r.aplicarJugar)
        }
    }

    @Test fun `las reglas libres son las del plan`() {
        val r = AhorcadoBalance.reglasLibre()
        assertEquals(6, r.maxErrores)
        assertEquals(120_000L, r.tiempoTotalMs)
    }
}
