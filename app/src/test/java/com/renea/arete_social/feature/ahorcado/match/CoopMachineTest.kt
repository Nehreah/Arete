package com.renea.arete_social.feature.ahorcado.match

import com.renea.arete_social.feature.ahorcado.content.Bolsa
import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport
import com.renea.arete_social.feature.ahorcado.core.Fin
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.ReglasCoop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas unitarias de [CoopMachine] con entrega directa en memoria. */
class CoopMachineTest {
    private val entrada = ContenidoTestSupport.entrada(id = "f1_001", texto = "Más vale tarde", bolsa = Bolsa.F1)
    private val reglas = ReglasCoop(erroresPorJugador = 4, tiempoTurnoMs = 20_000, tiempoTotalMs = 300_000)

    // Semilla par (0x7F3A9C00) => empiezaAnfitrion = true; impar (0x7F3A9C01) => empieza invitado.
    private val configPar = CoopConfig(0x7F3A9C00L, Bolsa.F1, "1a2b3c4d", "Ana")
    private val configImpar = CoopConfig(0x7F3A9C01L, Bolsa.F1, "1a2b3c4d", "Ana")

    private fun parDeMaquinas(cfg: CoopConfig = configPar): Pair<CoopMachine, CoopMachine> {
        val h = CoopMachine.anfitrion("S1", "A", "B", "Bo", cfg, entrada, reglas, 0)
        val inv = AhEnvelope(1, AHORCADO_GAME_ID, "S1", "A", "i", 0, 0, AhType.INV, cfg.encode())
        val g = CoopMachine.invitado(inv, cfg, entrada, reglas, "B", "Bo", 0)
        return h to g
    }

    private fun entregar(
        h: CoopMachine,
        g: CoopMachine,
        seq: MutableMap<String, Long>,
        de: String,
        efectos: List<EfectoCoop>,
        now: Long
    ) {
        val destino = if (de == "A") g else h
        for (e in efectos) if (e is EfectoCoop.Enviar) {
            val s = seq.getValue(de)
            seq[de] = s + 1
            val env = AhEnvelope(1, AHORCADO_GAME_ID, "S1", de, "m$s", s, now, e.tipo, e.payload)
            entregar(h, g, seq, if (de == "A") "B" else "A", destino.alRecibir(env, now), now)
        }
    }

    private fun iniciarPartida(cfg: CoopConfig = configPar): Triple<CoopMachine, CoopMachine, MutableMap<String, Long>> {
        val (h, g) = parDeMaquinas(cfg)
        val seq = mutableMapOf("A" to 1L, "B" to 0L)
        entregar(h, g, seq, "B", g.aceptar(10), 10)
        entregar(h, g, seq, "B", g.listo(20), 20)
        entregar(h, g, seq, "A", h.listo(30), 30)
        h.tick(3_100); g.tick(3_100)
        assertEquals(FaseCoop.JUGANDO, h.fase)
        assertEquals(FaseCoop.JUGANDO, g.fase)
        return Triple(h, g, seq)
    }

    private fun sobreDe(de: String, tipo: AhType, payload: String, s: Long): AhEnvelope =
        AhEnvelope(1, AHORCADO_GAME_ID, "S1", de, "x$s", s, 0, tipo, payload)

    @Test fun `flujo completo alternando turnos y ganando en equipo`() {
        val (h, g, seq) = iniciarPartida(configPar)
        assertTrue(h.vista(3_100).soyTurno)
        assertFalse(g.vista(3_100).soyTurno)

        // A juega 'M' -> pasa el turno a B
        entregar(h, g, seq, "A", h.jugar(Jugada.Letra('M'), 4_000), 4_000)
        assertFalse(h.vista(4_000).soyTurno)
        assertTrue(g.vista(4_000).soyTurno)

        // Letra repetida no gasta turno ni sale a la red
        assertTrue(g.jugar(Jugada.Letra('M'), 4_500).isEmpty())
        assertTrue(g.vista(4_500).soyTurno)

        // Jugador sin turno no puede jugar
        assertTrue(h.jugar(Jugada.Letra('A'), 4_500).isEmpty())

        // B resuelve la frase completa
        entregar(h, g, seq, "B", g.jugar(Jugada.Completa("Mas vale tarde"), 5_000), 5_000)
        assertEquals(FaseCoop.TERMINADO, h.fase)
        assertEquals(FaseCoop.TERMINADO, g.fase)
        assertEquals(Fin.RESUELTO, h.estado.fin)
        assertEquals(Fin.RESUELTO, g.estado.fin)
    }

    @Test fun `la semilla impar hace empezar al invitado`() {
        val (h, g, _) = iniciarPartida(configImpar)
        assertFalse(h.vista(3_100).soyTurno)
        assertTrue(g.vista(3_100).soyTurno)
    }

    @Test fun `un jugador eliminado a mitad pierde sus turnos y el companero juega todos`() {
        val (h, g, seq) = iniciarPartida(configPar)
        var t = 4_000L
        // A falla 4 veces (Z, X, Q, K) mientras B acierta 4 letras (M, A, S, V)
        val malasA = listOf('Z', 'X', 'Q', 'K')
        val buenasB = listOf('M', 'A', 'S', 'V')
        for (i in 0..3) {
            entregar(h, g, seq, "A", h.jugar(Jugada.Letra(malasA[i]), t), t); t += 500
            entregar(h, g, seq, "B", g.jugar(Jugada.Letra(buenasB[i]), t), t); t += 500
        }
        assertTrue(h.vista(t).yoEliminado)
        assertTrue(g.vista(t).rivalEliminado)
        assertFalse(h.vista(t).soyTurno)
        assertTrue(g.vista(t).soyTurno)

        // Ahora B sigue teniendo el turno aunque vuelva a jugar
        entregar(h, g, seq, "B", g.jugar(Jugada.Letra('L'), t), t); t += 500
        assertEquals(FaseCoop.JUGANDO, g.fase)
        assertTrue(g.vista(t).soyTurno)
        assertFalse(h.vista(t).soyTurno)

        entregar(h, g, seq, "B", g.jugar(Jugada.Completa("mas vale tarde"), t), t)
        assertEquals(Fin.RESUELTO, h.estado.fin)
        assertEquals(Fin.RESUELTO, g.estado.fin)
    }

    @Test fun `ambos eliminados termina la partida en SIN_INTENTOS`() {
        val (h, g, seq) = iniciarPartida(configPar)
        var t = 4_000L
        val malasA = listOf('Z', 'X', 'Q', 'K')
        val malasB = listOf('B', 'C', 'F', 'G')
        for (i in 0..3) {
            entregar(h, g, seq, "A", h.jugar(Jugada.Letra(malasA[i]), t), t); t += 500
            entregar(h, g, seq, "B", g.jugar(Jugada.Letra(malasB[i]), t), t); t += 500
        }
        assertEquals(FaseCoop.TERMINADO, h.fase)
        assertEquals(FaseCoop.TERMINADO, g.fase)
        assertEquals(Fin.SIN_INTENTOS, h.estado.fin)
        assertEquals(Fin.SIN_INTENTOS, g.estado.fin)
    }

    @Test fun `el tiempo por turno lo controla quien tiene el turno y suma un error`() {
        val (h, g, seq) = iniciarPartida(configPar)
        // El reloj del invitado nunca genera TiempoAgotado por su cuenta aunque pase tiempoTurnoMs
        assertTrue(g.tick(3_100 + reglas.tiempoTurnoMs + 100).isEmpty())
        assertEquals(0, g.estado.base.turnos)

        // El anfitrión (que tiene el turno) vence a los 20 s y envía T
        val ef = h.tick(3_100 + reglas.tiempoTurnoMs)
        assertEquals(AhType.JUG, (ef.single() as EfectoCoop.Enviar).tipo)
        entregar(h, g, seq, "A", ef, 3_100 + reglas.tiempoTurnoMs)
        assertEquals(1, h.vista(25_000).erroresMios)
        assertEquals(1, g.vista(25_000).erroresRival)
        assertTrue(g.vista(25_000).soyTurno)
    }

    @Test fun `el companero sin respuesta durante turno mas margen cierra la partida`() {
        val (h, g, _) = iniciarPartida(configPar)
        // Turno es de A; B espera 20 s + 15 s + 1 ms sin recibir nada de A
        val cierreAt = 3_100 + reglas.tiempoTurnoMs + CoopTimings.PEER_TURN_GRACE_MS + 1
        val ef = g.tick(cierreAt)
        assertEquals(FaseCoop.CERRADO, g.fase)
        assertEquals(MotivoCierre.SIN_RESPUESTA, g.motivoCierre)
        assertTrue(ef.any { it is EfectoCoop.Enviar && it.tipo == AhType.LEFT })
        assertEquals(FaseCoop.JUGANDO, h.fase)
    }

    @Test fun `una jugada sin ACK durante el tiempo limite cierra la partida`() {
        val (h, _, _) = iniciarPartida(configPar)
        h.jugar(Jugada.Letra('M'), 4_000)
        // No se entrega el JUG ni vuelve el ACK
        val ef = h.tick(4_000 + CoopTimings.ACK_TIMEOUT_MS + 1)
        assertEquals(FaseCoop.CERRADO, h.fase)
        assertEquals(MotivoCierre.SIN_RESPUESTA, h.motivoCierre)
        assertTrue(ef.any { it is EfectoCoop.Enviar && it.tipo == AhType.LEFT })
    }

    @Test fun `el tiempo total lo decide el anfitrion y cierra ambos telefonos con SIN_TIEMPO`() {
        val (h, g, seq) = iniciarPartida(configPar)
        val finAt = 3_100 + reglas.tiempoTotalMs
        // El invitado no termina por tiempo total por su cuenta
        assertEquals(FaseCoop.JUGANDO, g.fase)
        val ef = h.tick(finAt)
        assertEquals(FaseCoop.TERMINADO, h.fase)
        assertEquals(Fin.SIN_TIEMPO, h.estado.fin)
        entregar(h, g, seq, "A", ef, finAt)
        assertEquals(FaseCoop.TERMINADO, g.fase)
        assertEquals(Fin.SIN_TIEMPO, g.estado.fin)
    }

    @Test fun `una jugada invalida o fuera de turno cierra la partida con JUGADA_INVALIDA`() {
        val (h, g, seq) = iniciarPartida(configPar)
        entregar(h, g, seq, "A", h.jugar(Jugada.Letra('M'), 4_000), 4_000)
        // Ahora es turno de B; A recibe otra jugada repetida ('M') en el turno 1 de B -> inválida
        val ef = h.alRecibir(sobreDe("B", AhType.JUG, "1;L;M", 10), 5_000)
        assertEquals(FaseCoop.CERRADO, h.fase)
        assertEquals(MotivoCierre.JUGADA_INVALIDA, h.motivoCierre)
        assertTrue(ef.any { it is EfectoCoop.Enviar && it.tipo == AhType.LEFT && it.payload == MotivoSalida.JUGADA_INVALIDA.wire })

        // Y si B manda una jugada cuando el turno es de A (turno 0) -> JUGADA_INVALIDA
        val (h2, _, _) = iniciarPartida(configPar)
        h2.alRecibir(sobreDe("B", AhType.JUG, "0;L;M", 10), 5_000)
        assertEquals(MotivoCierre.JUGADA_INVALIDA, h2.motivoCierre)
    }

    @Test fun `duplicados se reconfirman y adelantados se ignoran hasta que llegue el esperado`() {
        val (h, g, seq) = iniciarPartida(configPar)
        // A juega turno 0 ('M'); B la aplica y pasa a turnoEsperado = 1
        entregar(h, g, seq, "A", h.jugar(Jugada.Letra('M'), 4_000), 4_000)
        // Llega un duplicado del turno 0 (con seq nueva porque es una baliza): se reconfirma ACK(0) sin re-aplicar
        val ackDup = g.alRecibir(sobreDe("A", AhType.JUG, "0;L;M", 50), 4_200)
        val envAck = ackDup.single() as EfectoCoop.Enviar
        assertEquals(AhType.ACK, envAck.tipo)
        assertEquals("0", envAck.payload)
        assertEquals(1, g.turnoEsperado)

        // Llega adelantado turno 2 sin haber recibido el 1 -> se ignora sin cerrar
        assertTrue(g.alRecibir(sobreDe("A", AhType.JUG, "2;L;A", 51), 4_300).isEmpty())
        assertEquals(FaseCoop.JUGANDO, g.fase)
        assertEquals(1, g.turnoEsperado)
    }
}
