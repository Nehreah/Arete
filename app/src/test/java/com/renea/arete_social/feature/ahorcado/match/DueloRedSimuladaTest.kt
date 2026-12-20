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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.PriorityQueue
import java.util.Random

/**
 * Dos máquinas del duelo sobre una red que PIERDE, DUPLICA y REORDENA mensajes (retardos aleatorios de hasta
 * 2,5 s). Es determinista: cada semilla repite exactamente la misma red. Comprueba que, aun así, los dos
 * teléfonos terminan y coinciden en el veredicto.
 */
class DueloRedSimuladaTest {
    private val entrada = ContenidoTestSupport.entrada(id = "p1_001", texto = "gato")
    private val reglas = Reglas()
    private val config = DueloConfig(0x7F3A9C01L, Bolsa.P1, "1a2b3c4d", "Ana")

    private class EnVuelo(val llegaEn: Long, val orden: Long, val aA: Boolean, val env: AhEnvelope)

    private fun partida(vararg js: Jugada): Pair<Resultado, List<Jugada>> {
        var e = Estado.nuevo(entrada.texto)
        for (j in js) e = aplicar(e, reglas, j)
        return e.resultado() to js.toList()
    }

    private class Resumen(val terminaron: Boolean, val a: DueloMachine, val b: DueloMachine, val t: Long)

    /** A es el anfitrión (resuelve con 1 turno) y B el invitado (resuelve con 4). */
    private fun jugar(semilla: Int, perdida: Double, duplicado: Double): Resumen {
        val azar = Random(semilla.toLong())
        val a = DueloMachine.anfitrion("S1", "A", "B", "Bo", config, entrada, reglas, 0)
        val inv = AhEnvelope(1, AHORCADO_GAME_ID, "S1", "A", "i", 0, 0, AhType.INV, config.encode())
        val b = DueloMachine.invitado(inv, config, entrada, reglas, "B", "Bo", 0)
        val seq = longArrayOf(1L, 0L) // A empieza en 1: la invitación (seq 0) ya contó
        val cola = PriorityQueue<EnVuelo>(compareBy<EnVuelo>({ it.llegaEn }, { it.orden }))
        var orden = 0L
        val termina = longArrayOf(-1L, -1L)

        fun enviar(deA: Boolean, efectos: List<EfectoDuelo>, ahora: Long) {
            for (e in efectos) if (e is EfectoDuelo.Enviar) {
                val idx = if (deA) 0 else 1
                val env = AhEnvelope(
                    1, AHORCADO_GAME_ID, "S1", if (deA) "A" else "B", "m${seq[idx]}", seq[idx], ahora, e.tipo, e.payload
                )
                seq[idx] = seq[idx] + 1
                val copias = if (azar.nextDouble() < duplicado) 2 else 1
                repeat(copias) {
                    if (azar.nextDouble() >= perdida) cola.add(EnVuelo(ahora + azar.nextInt(2_501), orden++, !deA, env))
                }
            }
        }

        enviar(false, b.aceptar(100), 100)
        var t = 100L
        val limite = 20L * 60 * 1000
        while (t < limite) {
            t += 100
            while (true) {
                val siguiente = cola.peek() ?: break
                if (siguiente.llegaEn > t) break
                val m = cola.poll() ?: break
                val destino = if (m.aA) a else b
                enviar(m.aA, destino.alRecibir(m.env, t), t)
            }
            if (b.fase == FaseDuelo.SALA && !b.vista(t).yoListo && t > 1_000) enviar(false, b.listo(t), t)
            if (a.vista(t).puedeEmpezar) enviar(true, a.listo(t), t)
            enviar(true, a.tick(t), t)
            enviar(false, b.tick(t), t)
            for ((i, m) in listOf(a, b).withIndex()) {
                if (m.fase == FaseDuelo.JUGANDO && m.vista(t).mio == null) {
                    if (termina[i] < 0) termina[i] = t + azar.nextInt(100_000) + 500
                    if (t >= termina[i]) {
                        val p = if (i == 0) partida(Jugada.Completa("gato"))
                        else partida(Jugada.Letra('G'), Jugada.Letra('A'), Jugada.Letra('T'), Jugada.Letra('O'))
                        enviar(i == 0, m.yoTermine(p.first, p.second, t), t)
                    }
                }
            }
            if (a.fase == FaseDuelo.TERMINADO && b.fase == FaseDuelo.TERMINADO) return Resumen(true, a, b, t)
            if (a.cerrado || b.cerrado) return Resumen(false, a, b, t)
        }
        return Resumen(false, a, b, t)
    }

    private fun comprobar(perdida: Double, duplicado: Double, semillas: Int) {
        for (s in 0 until semillas) {
            val r = jugar(s, perdida, duplicado)
            assertTrue(
                "semilla $s perdida $perdida: A=${r.a.fase}/${r.a.motivoCierre} B=${r.b.fase}/${r.b.motivoCierre} en ${r.t} ms",
                r.terminaron
            )
            assertEquals("semilla $s", VeredictoDuelo.GANO, r.a.veredicto())
            assertEquals("semilla $s", VeredictoDuelo.PERDIO, r.b.veredicto())
            assertEquals(true, r.a.vista(r.t).rivalAceptoMio ?: true)
        }
    }

    @Test fun `con red perfecta los dos terminan y coinciden`() = comprobar(0.0, 0.0, 30)

    @Test fun `con duplicados y reordenamiento los dos terminan y coinciden`() = comprobar(0.0, 0.4, 60)

    @Test fun `con un 10 por ciento de perdida los dos terminan y coinciden`() = comprobar(0.1, 0.1, 80)

    @Test fun `con un 30 por ciento de perdida los dos terminan y coinciden`() = comprobar(0.3, 0.2, 80)

    @Test fun `con un 50 por ciento de perdida los dos terminan y coinciden`() = comprobar(0.5, 0.3, 60)
}
