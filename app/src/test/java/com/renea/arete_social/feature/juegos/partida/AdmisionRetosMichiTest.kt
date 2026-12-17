package com.renea.arete_social.feature.juegos.partida

import com.renea.arete_social.feature.juegos.partida.AdmisionRetosMichi.Decision
import org.junit.Assert.assertEquals
import org.junit.Test

class AdmisionRetosMichiTest {
    @Test
    fun `solo prepara invitaciones nuevas cuando no hay partida activa`() {
        val admision = AdmisionRetosMichi { 0L }
        admision.registrarCierre("cerrada")

        assertEquals(Decision.PREPARAR_INVITACION, admision.evaluar("nueva", "ana", null))
        assertEquals(Decision.IGNORAR, admision.evaluar("cerrada", "ana", null))
        assertEquals(Decision.IGNORAR, admision.evaluar("activa", "ana", "activa"))
        // Con una partida en curso, se responde «ocupado» incluso a un reto cerrado antes.
        assertEquals(Decision.RESPONDER_OCUPADO, admision.evaluar("cerrada", "ana", "activa"))
    }

    @Test
    fun `limita las respuestas de ocupado por remitente con el reloj monotono`() {
        var ahora = 0L
        val admision = AdmisionRetosMichi { ahora }

        assertEquals(Decision.RESPONDER_OCUPADO, admision.evaluar("nueva", "ana", "activa"))
        ahora = 9_999L
        assertEquals(Decision.IGNORAR, admision.evaluar("otra", "ana", "activa"))
        assertEquals(Decision.RESPONDER_OCUPADO, admision.evaluar("otra", "beto", "activa"))
        ahora = 10_000L
        assertEquals(Decision.RESPONDER_OCUPADO, admision.evaluar("otra", "ana", "activa"))
    }
}
