package com.renea.arete_social.feature.ahorcado.match

import com.renea.arete_social.feature.ahorcado.content.Bolsa
import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport
import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.Resultado
import com.renea.arete_social.feature.ahorcado.core.aplicar
import com.renea.arete_social.feature.ahorcado.core.resultado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dos máquinas conectadas en memoria. La red mala (pérdida, duplicados, reordenamiento) está en [DueloRedSimuladaTest]. */
class DueloMachineTest {
    private val entrada = ContenidoTestSupport.entrada(id = "p1_001", texto = "gato")
    private val reglas = Reglas()
    private val config = DueloConfig(0x7F3A9C01L, Bolsa.P1, "1a2b3c4d", "Ana")
    private val invitacion = AhEnvelope(1, AHORCADO_GAME_ID, "S1", "A", "i", 0, 0, AhType.INV, config.encode())

    // A (anfitrión) empieza en 1: la invitación (seq 0) ya cuenta.
    private val seq = mutableMapOf("A" to 1L, "B" to 0L)
    private val h = DueloMachine.anfitrion("S1", "A", "B", "Bo", config, entrada, reglas, 0)
    private val g = DueloMachine.invitado(invitacion, config, entrada, reglas, "B", "Bo", 0)

    /** Entrega los efectos de [de] a la otra máquina y, recursivamente, las respuestas de esta. */
    private fun enviar(de: String, efectos: List<EfectoDuelo>, now: Long) {
        val destino = if (de == "A") g else h
        for (e in efectos) if (e is EfectoDuelo.Enviar) {
            val env = AhEnvelope(1, AHORCADO_GAME_ID, "S1", de, "m${seq.getValue(de)}", seq.getValue(de), now, e.tipo, e.payload)
            seq[de] = seq.getValue(de) + 1
            enviar(if (de == "A") "B" else "A", destino.alRecibir(env, now), now)
        }
    }

    private fun sobreDe(de: String, tipo: AhType, payload: String, s: Long, sesion: String = "S1"): AhEnvelope =
        AhEnvelope(1, AHORCADO_GAME_ID, sesion, de, "x$s", s, 0, tipo, payload)

    /** Resultado real de aplicar [jugadas] con el núcleo sobre «gato». */
    private fun partida(vararg jugadas: Jugada): Pair<Resultado, List<Jugada>> {
        var e = Estado.nuevo(entrada.texto)
        for (j in jugadas) e = aplicar(e, reglas, j)
        return e.resultado() to jugadas.toList()
    }

    private val letras get() = arrayOf(Jugada.Letra('G'), Jugada.Letra('A'), Jugada.Letra('T'), Jugada.Letra('O'))

    private fun sala() {
        enviar("B", g.aceptar(10), 10)
        enviar("B", g.listo(20), 20)
        enviar("A", h.listo(30), 30)
        assertEquals(FaseDuelo.CUENTA_ATRAS, h.fase)
        assertEquals(FaseDuelo.CUENTA_ATRAS, g.fase)
        assertTrue(h.tick(3_100).any { it == EfectoDuelo.Empezar })
        assertTrue(g.tick(3_100).any { it == EfectoDuelo.Empezar })
        assertEquals(FaseDuelo.JUGANDO, h.fase)
        assertEquals(FaseDuelo.JUGANDO, g.fase)
    }

    private fun terminar(de: String, p: Pair<Resultado, List<Jugada>>, now: Long) {
        val m = if (de == "A") h else g
        enviar(de, m.yoTermine(p.first, p.second, now), now)
    }

    // ---------------- flujo ----------------

    @Test fun `el flujo completo termina y gana quien resuelve con menos turnos`() {
        assertEquals(FaseDuelo.INVITADO, g.fase)
        assertEquals(FaseDuelo.INVITANDO, h.fase)
        enviar("B", g.aceptar(10), 10)
        assertEquals(FaseDuelo.SALA, h.fase)
        assertFalse(h.vista(10).puedeEmpezar)
        enviar("B", g.listo(20), 20)
        assertTrue(h.vista(20).puedeEmpezar)
        enviar("A", h.listo(30), 30)
        sala2()
        terminar("A", partida(Jugada.Completa("gato")), 40_000)
        assertEquals(FaseDuelo.ESPERANDO_RIVAL, h.fase)
        terminar("B", partida(*letras), 55_000)
        assertEquals(FaseDuelo.TERMINADO, h.fase)
        assertEquals(FaseDuelo.TERMINADO, g.fase)
        assertEquals(VeredictoDuelo.GANO, h.veredicto())
        assertEquals(VeredictoDuelo.PERDIO, g.veredicto())
        assertEquals(true, h.vista(55_000).rivalAceptoMio)
        assertEquals(true, g.vista(55_000).rivalAceptoMio)
    }

    private fun sala2() {
        h.tick(3_100); g.tick(3_100)
        assertEquals(FaseDuelo.JUGANDO, h.fase)
        assertEquals(FaseDuelo.JUGANDO, g.fase)
    }

    @Test fun `con los mismos turnos gana quien tiene menos errores`() {
        sala()
        terminar("A", partida(Jugada.Letra('Z'), Jugada.Completa("gato")), 1_000) // 2 turnos, 1 error
        terminar("B", partida(Jugada.Letra('G'), Jugada.Completa("gato")), 2_000) // 2 turnos, 0 errores
        assertEquals(VeredictoDuelo.PERDIO, h.veredicto())
        assertEquals(VeredictoDuelo.GANO, g.veredicto())
    }

    @Test fun `todo igual es empate`() {
        sala()
        terminar("A", partida(Jugada.Completa("gato")), 1_000)
        terminar("B", partida(Jugada.Completa("gato")), 2_000)
        assertEquals(VeredictoDuelo.EMPATE, h.veredicto())
        assertEquals(VeredictoDuelo.EMPATE, g.veredicto())
    }

    @Test fun `quien no resuelve pierde y si ninguno resuelve es empate`() {
        sala()
        terminar("A", partida(Jugada.Completa("gato")), 1_000)
        terminar("B", partida(Jugada.Letra('Z')), 2_000)              // se acabó el tiempo sin resolver
        assertEquals(VeredictoDuelo.GANO, h.veredicto())
        assertEquals(VeredictoDuelo.PERDIO, g.veredicto())
    }

    @Test fun `si ninguno resuelve es empate aunque uno haya jugado mas`() {
        sala()
        terminar("A", partida(Jugada.Letra('Z'), Jugada.Letra('W')), 1_000)
        terminar("B", Resultado(false, 0, 0) to emptyList(), 2_000)    // tiempo agotado sin jugar
        assertEquals(VeredictoDuelo.EMPATE, h.veredicto())
        assertEquals(VeredictoDuelo.EMPATE, g.veredicto())
    }

    @Test fun `terminar dos veces o fuera de partida no cambia nada`() {
        assertTrue(h.yoTermine(Resultado(false, 0, 0), emptyList(), 1).isEmpty()) // aún invitando
        sala()
        terminar("A", partida(Jugada.Completa("gato")), 1_000)
        assertTrue(h.yoTermine(Resultado(false, 0, 0), emptyList(), 2_000).isEmpty())
        assertEquals(VeredictoDuelo.PENDIENTE, h.veredicto())
    }

    @Test fun `la vista no adelanta el veredicto mientras falta mi resultado`() {
        sala()
        terminar("B", partida(Jugada.Completa("gato")), 1_000)
        assertEquals(VeredictoDuelo.PENDIENTE, h.veredicto())   // el rival ya terminó pero yo no
        assertNotNull(h.vista(1_000).rival)
        assertNull(h.vista(1_000).mio)
    }

    // ---------------- arranque y caducidad ----------------

    @Test fun `un GO con otra semilla cierra con protocolo`() {
        g.aceptar(1)
        val ef = g.alRecibir(sobreDe("A", AhType.GO, AhGameStart(1, 3_000).encode(), 1), 2)
        assertEquals(MotivoCierre.PROTOCOLO, g.motivoCierre)
        assertTrue(ef.any { it is EfectoDuelo.Enviar && it.tipo == AhType.LEFT })
    }

    @Test fun `un GO antes de aceptar se ignora`() {
        g.alRecibir(sobreDe("A", AhType.GO, AhGameStart(config.seed, 3_000).encode(), 1), 2)
        assertEquals(FaseDuelo.INVITADO, g.fase)
    }

    @Test fun `la invitacion sin respuesta caduca y avisa`() {
        val ef = h.tick(DueloTimings.INVITE_TTL_MS + 1)
        assertEquals(MotivoCierre.SIN_RESPUESTA, h.motivoCierre)
        assertTrue(ef.any { it is EfectoDuelo.Enviar && it.tipo == AhType.LEFT })
        g.tick(DueloTimings.INVITE_TTL_MS + 1)
        assertEquals(MotivoCierre.SIN_RESPUESTA, g.motivoCierre)
    }

    @Test fun `la sala sin empezar caduca`() {
        enviar("B", g.aceptar(10), 10)
        h.tick(10 + DueloTimings.LOBBY_TTL_MS + 1)
        assertEquals(MotivoCierre.SIN_RESPUESTA, h.motivoCierre)
    }

    @Test fun `la invitacion se repite como baliza hasta que contestan`() {
        assertTrue(h.tick(1_000).isEmpty())
        val ef = h.tick(DueloTimings.BEACON_MS)
        assertTrue(ef.any { it is EfectoDuelo.Enviar && it.tipo == AhType.INV })
        enviar("A", ef, DueloTimings.BEACON_MS)                   // una invitación repetida no cambia al invitado
        assertEquals(FaseDuelo.INVITADO, g.fase)
    }

    @Test fun `el invitado repite ACC y luego RDY mientras espera`() {
        g.aceptar(0)
        val a = g.tick(DueloTimings.BEACON_MS)
        assertEquals(AhType.ACC, (a.single() as EfectoDuelo.Enviar).tipo)
        g.listo(DueloTimings.BEACON_MS)
        val r = g.tick(2 * DueloTimings.BEACON_MS)
        assertEquals(AhType.RDY, (r.single() as EfectoDuelo.Enviar).tipo)
    }

    @Test fun `el anfitrion no puede empezar si el invitado no esta listo`() {
        enviar("B", g.aceptar(10), 10)
        assertTrue(h.listo(20).isEmpty())
        assertEquals(FaseDuelo.SALA, h.fase)
    }

    @Test fun `un RDY perdido se recupera con la baliza porque RDY implica aceptar`() {
        // La ACC y el primer RDY se perdieron: llega solo la baliza siguiente.
        g.aceptar(0); g.listo(1)
        enviar("B", g.tick(DueloTimings.BEACON_MS + 1), DueloTimings.BEACON_MS + 1)
        assertEquals(FaseDuelo.SALA, h.fase)
        assertTrue(h.vista(0).puedeEmpezar)
    }

    @Test fun `si se pierden todos los GO el anfitrion repite uno al ver el RDY tardio`() {
        g.aceptar(0); g.listo(1)
        // El anfitrión empieza pero el invitado no recibe ningún GO (no se entregan).
        h.alRecibir(sobreDe("B", AhType.RDY, "Bo", 0), 2)
        h.listo(3)
        h.tick(3_100)
        assertEquals(FaseDuelo.JUGANDO, h.fase)
        assertEquals(FaseDuelo.SALA, g.fase)
        // Llega la baliza RDY del invitado: se le vuelve a mandar el GO (como mucho uno por segundo).
        val ef = h.alRecibir(sobreDe("B", AhType.RDY, "Bo", 1), 10_000)
        val go = ef.single() as EfectoDuelo.Enviar
        assertEquals(AhType.GO, go.tipo)
        assertTrue(h.alRecibir(sobreDe("B", AhType.RDY, "Bo", 2), 10_100).isEmpty())
        g.alRecibir(sobreDe("A", AhType.GO, go.payload, 5), 10_050)
        assertEquals(FaseDuelo.CUENTA_ATRAS, g.fase)
    }

    // ---------------- sobres que no valen ----------------

    @Test fun `sobre de otra sesion o remitente ajeno se ignora`() {
        h.alRecibir(sobreDe("B", AhType.LEFT, "C", 1, sesion = "OTRA"), 1)
        h.alRecibir(sobreDe("Z", AhType.LEFT, "C", 2), 1)
        assertEquals(FaseDuelo.INVITANDO, h.fase)
    }

    @Test fun `secuencia repetida o vieja no se procesa`() {
        h.alRecibir(sobreDe("B", AhType.ACC, "Bo", 5), 1)
        h.alRecibir(sobreDe("B", AhType.LEFT, "C", 4), 2)
        h.alRecibir(sobreDe("B", AhType.LEFT, "C", 5), 2)
        assertEquals(FaseDuelo.SALA, h.fase)
    }

    @Test fun `cerrada la sesion ya no responde a nada`() {
        h.salir(1)
        assertTrue(h.alRecibir(sobreDe("B", AhType.ACC, "Bo", 9), 2).isEmpty())
        assertTrue(h.tick(1_000_000).isEmpty())
        assertTrue(h.salir(3).isEmpty())
    }

    // ---------------- salir ----------------

    @Test fun `salir en la sala avisa y el otro cierra`() {
        enviar("B", g.aceptar(10), 10)
        enviar("A", h.salir(20), 20)
        assertEquals(MotivoCierre.CANCELADO_POR_MI, h.motivoCierre)
        assertEquals(MotivoCierre.CANCELADO_POR_RIVAL, g.motivoCierre)
    }

    @Test fun `rechazar la invitacion avisa al anfitrion`() {
        enviar("B", g.rechazar(5), 5)
        assertEquals(MotivoCierre.RECHAZADO_POR_MI, g.motivoCierre)
        assertEquals(MotivoCierre.RECHAZADO_POR_RIVAL, h.motivoCierre)
    }

    @Test fun `ocupado y contenido distinto se explican`() {
        h.alRecibir(sobreDe("B", AhType.LEFT, MotivoSalida.OCUPADO.wire, 0), 1)
        assertEquals(MotivoCierre.OCUPADO, h.motivoCierre)
        val h2 = DueloMachine.anfitrion("S2", "A", "B", "Bo", config, entrada, reglas, 0)
        h2.alRecibir(sobreDe("B", AhType.LEFT, MotivoSalida.CONTENIDO.wire, 0, sesion = "S2"), 1)
        assertEquals(MotivoCierre.CONTENIDO_DISTINTO, h2.motivoCierre)
    }

    @Test fun `abandonar a mitad de partida avisa y el rival ve que salio`() {
        sala()
        enviar("B", g.salir(1_000), 1_000)
        assertEquals(MotivoCierre.CANCELADO_POR_MI, g.motivoCierre)
        assertTrue(h.vista(1_000).rivalSalio)
        assertEquals(FaseDuelo.JUGANDO, h.fase)                 // mi partida sigue
    }

    @Test fun `si el rival salio y termino mi partida el duelo se cierra conservando mi resultado`() {
        sala()
        enviar("B", g.salir(1_000), 1_000)
        terminar("A", partida(Jugada.Completa("gato")), 2_000)
        h.tick(2_001)
        assertEquals(MotivoCierre.CANCELADO_POR_RIVAL, h.motivoCierre)
        assertNotNull(h.vista(2_001).mio)
        assertEquals(VeredictoDuelo.PENDIENTE, h.veredicto())
    }

    @Test fun `terminada la partida salir no avisa porque el rival solo necesita mi resultado`() {
        sala()
        terminar("A", partida(Jugada.Completa("gato")), 1_000)
        terminar("B", partida(*letras), 2_000)
        val ef = h.salir(3_000)
        assertTrue(ef.none { it is EfectoDuelo.Enviar })
    }

    @Test fun `sin respuesta del rival tras el tiempo de espera se cierra`() {
        sala()
        terminar("A", partida(Jugada.Completa("gato")), 1_000)
        h.tick(1_000 + DueloTimings.RESULT_WAIT_MS + 1)
        assertEquals(MotivoCierre.SIN_RESPUESTA, h.motivoCierre)
        assertNotNull(h.vista(0).mio)
    }

    // ---------------- resultados manipulados ----------------

    private fun paqueteConId(r: Resultado, js: List<Jugada>, sesion: String = "S1"): String =
        listOf("AH1", ResultadoCodec.idDe(sesion, r, js), if (r.resuelto) "1" else "0", r.turnos, r.errores,
            js.joinToString(",") { j ->
                when (j) {
                    is Jugada.Letra -> "L${j.c.uppercaseChar()}"
                    is Jugada.Completa -> "W${j.texto.uppercase()}"
                    Jugada.TiempoAgotado -> "T"
                }
            }).joinToString("-")

    private fun rechazaCuando(paquete: String) {
        sala()
        val ef = h.alRecibir(sobreDe("B", AhType.RES, paquete, 10), 100)
        val end = ef.filterIsInstance<EfectoDuelo.Enviar>().single { it.tipo == AhType.END }
        assertTrue("debía acusar BAD: ${end.payload}", end.payload.endsWith(";BAD"))
        terminar("A", partida(Jugada.Completa("gato")), 200)
        assertEquals(VeredictoDuelo.RIVAL_INVALIDO, h.veredicto())
        assertEquals(FaseDuelo.TERMINADO, h.fase)
    }

    @Test fun `una letra repetida invalida el resultado`() {
        rechazaCuando(paqueteConId(Resultado(false, 2, 1), listOf(Jugada.Letra('Z'), Jugada.Letra('Z'))))
    }

    @Test fun `declarar resuelto sin haberlo resuelto invalida el resultado`() {
        rechazaCuando(paqueteConId(Resultado(true, 1, 0), listOf(Jugada.Letra('Z'))))
    }

    @Test fun `declarar menos errores de los reales invalida el resultado`() {
        rechazaCuando(paqueteConId(Resultado(false, 2, 0), listOf(Jugada.Letra('Z'), Jugada.Letra('W'))))
    }

    @Test fun `jugadas posteriores al final invalidan el resultado`() {
        val js = listOf(Jugada.Letra('G'), Jugada.Letra('A'), Jugada.Letra('T'), Jugada.Letra('O'), Jugada.Letra('Z'))
        rechazaCuando(paqueteConId(Resultado(true, 5, 0), js))
    }

    @Test fun `un resultado de otra sesion invalida el id y se rechaza`() {
        val (r, js) = partida(Jugada.Completa("gato"))
        rechazaCuando(paqueteConId(r, js, sesion = "OTRA"))
    }

    @Test fun `un id alterado se rechaza`() {
        val (r, js) = partida(Jugada.Completa("gato"))
        rechazaCuando(paqueteConId(r, js).replace(ResultadoCodec.idDe("S1", r, js), "b".repeat(32)))
    }

    @Test fun `un resultado ilegible se ignora sin acusar ni cerrar`() {
        sala()
        assertTrue(h.alRecibir(sobreDe("B", AhType.RES, "basura", 10), 100).isEmpty())
        assertEquals(FaseDuelo.JUGANDO, h.fase)
        assertNull(h.vista(0).rival)
    }

    @Test fun `un resultado valido recibido antes de la sala o la cuenta atras se ignora`() {
        val (r, js) = partida(Jugada.Completa("gato"))
        assertTrue(h.alRecibir(sobreDe("B", AhType.RES, ResultadoCodec.encode("S1", r, js), 3), 5).isEmpty())
        assertNull(h.vista(0).rival)
    }

    // ---------------- idempotencia y balizas ----------------

    @Test fun `el resultado repetido repite el acuse como mucho cada dos segundos`() {
        sala()
        val (r, js) = partida(Jugada.Completa("gato"))
        val p = ResultadoCodec.encode("S1", r, js)
        assertEquals(1, h.alRecibir(sobreDe("B", AhType.RES, p, 10), 1_000).size)
        assertTrue(h.alRecibir(sobreDe("B", AhType.RES, p, 11), 1_500).isEmpty())
        assertEquals(1, h.alRecibir(sobreDe("B", AhType.RES, p, 12), 3_100).size)
        assertNotNull(h.vista(0).rival)
    }

    @Test fun `mi resultado se repite con espera creciente hasta que el rival lo confirma`() {
        sala()
        val ef0 = h.yoTermine(partida(Jugada.Completa("gato")).first, listOf(Jugada.Completa("gato")), 0)
        assertEquals(AhType.RES, (ef0.single() as EfectoDuelo.Enviar).tipo)
        assertTrue(h.tick(4_999).isEmpty())
        assertEquals(1, h.tick(5_000).size)                       // 1.ª baliza a los 5 s
        assertTrue(h.tick(14_999).isEmpty())
        assertEquals(1, h.tick(15_000).size)                      // 2.ª a los 10 s de la anterior
        assertTrue(h.tick(34_999).isEmpty())
        assertEquals(1, h.tick(35_000).size)                      // 3.ª a los 20 s
        assertEquals(1, h.tick(65_000).size)                      // 4.ª a los 30 s
        assertEquals(1, h.tick(95_000).size)                      // el tope de espera es 30 s
        // El rival acusa recibo: se acaban las balizas.
        val id = ResultadoCodec.idDe("S1", Resultado(true, 1, 0), listOf(Jugada.Completa("gato")))
        h.alRecibir(sobreDe("B", AhType.END, AhGameEnd(id, true).encode(), 20), 96_000)
        assertTrue(h.tick(200_000).isEmpty())
        assertEquals(true, h.vista(0).rivalAceptoMio)
    }

    @Test fun `un acuse de otro resultado o repetido no cambia lo ya anotado`() {
        sala()
        // Sin entregar mi RES al invitado (si no, él mismo acusaría recibo al instante).
        h.yoTermine(partida(Jugada.Completa("gato")).first, listOf(Jugada.Completa("gato")), 1_000)
        h.alRecibir(sobreDe("B", AhType.END, AhGameEnd("c".repeat(32), false).encode(), 20), 1_100)
        assertNull(h.vista(0).rivalAceptoMio)
        val id = ResultadoCodec.idDe("S1", Resultado(true, 1, 0), listOf(Jugada.Completa("gato")))
        h.alRecibir(sobreDe("B", AhType.END, AhGameEnd(id, false).encode(), 21), 1_200)
        h.alRecibir(sobreDe("B", AhType.END, AhGameEnd(id, true).encode(), 22), 1_300)
        assertEquals(false, h.vista(0).rivalAceptoMio)
    }

    @Test fun `la cuenta atras se ve bajar y no puede ser negativa`() {
        enviar("B", g.aceptar(10), 10)
        enviar("B", g.listo(20), 20)
        enviar("A", h.listo(30), 30)
        assertEquals(3_000L, h.vista(30).cuentaAtrasMs)
        assertEquals(1_000L, h.vista(2_030).cuentaAtrasMs)
        assertEquals(0L, h.vista(9_999).cuentaAtrasMs)
        assertEquals(0L, DueloMachine.anfitrion("S9", "A", "B", "Bo", config, entrada, reglas, 0).vista(5).cuentaAtrasMs)
    }

    @Test fun `el nombre del rival nunca queda vacio en pantalla`() {
        val m = DueloMachine.anfitrion("S9", "A", "B", "", config, entrada, reglas, 0)
        assertEquals("Rival", m.vista(0).peerName)
    }
}
