package com.renea.arete_social.feature.ahorcado.match

import com.renea.arete_social.feature.ahorcado.content.Bolsa
import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport
import com.renea.arete_social.feature.ahorcado.core.Fin
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.ReglasCoop
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.PriorityQueue
import java.util.Random

/**
 * Dos máquinas cooperativas sobre una red que PIERDE, DUPLICA y REORDENA mensajes (retardos hasta 2,5 s).
 * Comprueba también el caso de un jugador eliminado a mitad de la partida.
 */
class CoopRedSimuladaTest {
    private val entrada = ContenidoTestSupport.entrada(id = "f1_001", texto = "Más vale tarde que nunca", bolsa = Bolsa.F1)
    private val reglas = ReglasCoop(erroresPorJugador = 4, tiempoTurnoMs = 20_000, tiempoTotalMs = 300_000)
    private val config = CoopConfig(0x7F3A9C00L, Bolsa.F1, "1a2b3c4d", "Ana")

    private class EnVuelo(val llegaEn: Long, val orden: Long, val aA: Boolean, val env: AhEnvelope)

    private class Resumen(val terminaron: Boolean, val a: CoopMachine, val b: CoopMachine, val t: Long)

    private fun simular(semilla: Int, perdida: Double, duplicado: Double, eliminarUno: Boolean): Resumen {
        val azar = Random(semilla.toLong())
        val a = CoopMachine.anfitrion("S1", "A", "B", "Bo", config, entrada, reglas, 0)
        val inv = AhEnvelope(1, AHORCADO_GAME_ID, "S1", "A", "i", 0, 0, AhType.INV, config.encode())
        val b = CoopMachine.invitado(inv, config, entrada, reglas, "B", "Bo", 0)
        val seq = longArrayOf(1L, 0L)
        val cola = PriorityQueue<EnVuelo>(compareBy<EnVuelo>({ it.llegaEn }, { it.orden }))
        var orden = 0L

        // Letras malas para eliminar a A si eliminarUno=true, seguidas de las letras de la frase.
        val malas = listOf('Z', 'X', 'Q', 'K').iterator()
        val buenas = soloLetras(normalizarTexto(entrada.texto)).toSet().toList().iterator()

        fun enviar(deA: Boolean, efectos: List<EfectoCoop>, ahora: Long) {
            for (e in efectos) if (e is EfectoCoop.Enviar) {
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
        var proxJugada = 5_000L
        val limite = 10L * 60 * 1000
        while (t < limite) {
            t += 100
            while (true) {
                val sig = cola.peek() ?: break
                if (sig.llegaEn > t) break
                val m = cola.poll() ?: break
                val destino = if (m.aA) a else b
                enviar(m.aA, destino.alRecibir(m.env, t), t)
            }
            if (b.fase == FaseCoop.SALA && !b.vista(t).yoListo && t > 1_000) enviar(false, b.listo(t), t)
            if (a.vista(t).puedeEmpezar) enviar(true, a.listo(t), t)
            enviar(true, a.tick(t), t)
            enviar(false, b.tick(t), t)

            if (a.fase == FaseCoop.JUGANDO && b.fase == FaseCoop.JUGANDO && t >= proxJugada) {
                val turnoA = a.vista(t).soyTurno
                val turnoB = b.vista(t).soyTurno
                if (turnoA) {
                    val c = if (eliminarUno && malas.hasNext()) malas.next() else if (buenas.hasNext()) buenas.next() else null
                    if (c != null) enviar(true, a.jugar(Jugada.Letra(c), t), t)
                    proxJugada = t + 2_000L + azar.nextInt(1_500)
                } else if (turnoB) {
                    val c = if (buenas.hasNext()) buenas.next() else null
                    if (c != null) enviar(false, b.jugar(Jugada.Letra(c), t), t)
                    proxJugada = t + 2_000L + azar.nextInt(1_500)
                }
            }

            if (a.fase == FaseCoop.TERMINADO && b.fase == FaseCoop.TERMINADO) return Resumen(true, a, b, t)
            if (a.cerrado || b.cerrado) return Resumen(false, a, b, t)
        }
        return Resumen(false, a, b, t)
    }

    private fun comprobar(perdida: Double, duplicado: Double, semillas: Int, eliminarUno: Boolean) {
        for (s in 0 until semillas) {
            val r = simular(s, perdida, duplicado, eliminarUno)
            assertTrue(
                "semilla $s perdida $perdida elim=$eliminarUno: A=${r.a.fase}/${r.a.motivoCierre} B=${r.b.fase}/${r.b.motivoCierre} en ${r.t}",
                r.terminaron
            )
            assertEquals("semilla $s", Fin.RESUELTO, r.a.estado.fin)
            assertEquals("semilla $s", r.a.estado, r.b.estado)
        }
    }

    @Test fun `con red perfecta terminan con el mismo estado`() = comprobar(0.0, 0.0, 20, eliminarUno = false)

    @Test fun `con duplicados y reordenamiento terminan con el mismo estado`() = comprobar(0.0, 0.4, 40, eliminarUno = false)

    @Test fun `con 30 por ciento de perdida terminan con el mismo estado`() = comprobar(0.3, 0.2, 40, eliminarUno = false)

    @Test fun `con perdida y un jugador eliminado a mitad el otro completa la frase`() = comprobar(0.25, 0.25, 40, eliminarUno = true)
}
