package com.renea.arete_social.feature.ahorcado.integration

import com.renea.arete_social.feature.tamagotchi.model.ResultadoCuidado
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AhorcadoSessionCoordinatorTest {
    private class Puente : AhorcadoPlayBridge {
        val aperturas = ArrayDeque<AperturaAhorcado>()
        var espera: CompletableDeferred<Unit>? = null
        var abrirLlamadas = 0
        val cierres = mutableListOf<Pair<String, ResultadoAhorcado>>()
        var siguienteCierre: CierreAhorcado = CierreAhorcado.Recompensado(0)
        override suspend fun abrir(): AperturaAhorcado {
            abrirLlamadas++
            espera?.await()
            return aperturas.removeFirst()
        }
        override suspend fun cerrar(sesionId: String, resultado: ResultadoAhorcado): CierreAhorcado {
            cierres += sesionId to resultado
            return siguienteCierre
        }
    }

    private val v = AhorcadoTestGames.victoria()
    private fun montar(p: Puente) = AhorcadoSessionCoordinator(p, TestScope(UnconfinedTestDispatcher()))

    @Test fun `cancelar antes de jugar no abre ni cierra nada`() {
        val p = Puente(); val c = montar(p)
        c.volver()
        assertEquals(AhorcadoSesionUi.Inactiva, c.estado.value)
        assertEquals(0, p.abrirLlamadas); assertTrue(p.cierres.isEmpty())
    }

    @Test fun `jugar con Michi abre sesion y juega`() {
        val p = Puente().apply { aperturas += AperturaAhorcado.Lista("s1") }; val c = montar(p)
        c.jugarConMichi()
        assertEquals(AhorcadoSesionUi.Jugando("s1", 1), c.estado.value)
    }

    @Test fun `doble toque mientras se abre solo abre una vez`() {
        val p = Puente().apply { espera = CompletableDeferred(); aperturas += AperturaAhorcado.Lista("s1") }
        val c = montar(p)
        c.jugarConMichi(); c.jugarConMichi(); c.jugarPractica()
        assertEquals(AhorcadoSesionUi.Abriendo, c.estado.value)
        assertEquals(1, p.abrirLlamadas)
        p.espera!!.complete(Unit)
        assertEquals(AhorcadoSesionUi.Jugando("s1", 1), c.estado.value)
    }

    @Test fun `si Michi no puede jugar se explica y la practica no toca a Michi`() {
        val p = Puente().apply { aperturas += AperturaAhorcado.NoDisponible(ResultadoCuidado.EN_ESPERA) }; val c = montar(p)
        c.jugarConMichi()
        assertEquals(AhorcadoSesionUi.NoDisponible(ResultadoCuidado.EN_ESPERA), c.estado.value)
        c.jugarPractica()
        assertEquals(AhorcadoSesionUi.Jugando(null, 1), c.estado.value)
        c.partidaTerminada(v)
        assertEquals(AhorcadoSesionUi.Terminada(null, 1), c.estado.value)
        assertTrue(p.cierres.isEmpty())
    }

    @Test fun `error de carga se muestra y no cierra ni abre otra cosa`() {
        val p = Puente().apply { aperturas += AperturaAhorcado.Error(IllegalStateException("x")) }; val c = montar(p)
        c.jugarConMichi()
        assertTrue(c.estado.value is AhorcadoSesionUi.ErrorCarga)
        c.volver()
        assertEquals(AhorcadoSesionUi.Inactiva, c.estado.value)
        c.errorDeCarga(RuntimeException("contenido"))
        assertTrue(c.estado.value is AhorcadoSesionUi.ErrorCarga)
        assertTrue(p.cierres.isEmpty())
    }

    @Test fun `terminar envia el resultado una sola vez`() {
        val p = Puente().apply { aperturas += AperturaAhorcado.Lista("s1") }; val c = montar(p)
        c.jugarConMichi(); c.partidaTerminada(v); c.partidaTerminada(v)
        assertEquals(1, p.cierres.size)
        assertEquals(AhorcadoSesionUi.Terminada(CierreAhorcado.Recompensado(0), 1), c.estado.value)
    }

    @Test fun `un cierre fallido se reintenta con el mismo resultado`() {
        val p = Puente().apply { aperturas += AperturaAhorcado.Lista("s1") }; val c = montar(p)
        val err = CierreAhorcado.Error(RuntimeException("disco")); p.siguienteCierre = err
        c.jugarConMichi(); c.partidaTerminada(v)
        assertEquals(AhorcadoSesionUi.Terminada(err, 1), c.estado.value)
        p.siguienteCierre = CierreAhorcado.Recompensado(0)
        c.reintentarCierre()
        assertEquals(AhorcadoSesionUi.Terminada(CierreAhorcado.Recompensado(0), 1), c.estado.value)
        assertEquals(2, p.cierres.size)
        assertEquals(p.cierres[0], p.cierres[1])
    }

    @Test fun `abandonar a mitad cierra la sesion sin recompensa`() {
        val p = Puente().apply { aperturas += AperturaAhorcado.Lista("s1") }; val c = montar(p)
        c.jugarConMichi(); c.abandonar()
        assertEquals(AhorcadoSesionUi.Inactiva, c.estado.value)
        assertEquals(listOf("s1" to ResultadoAhorcado.Abandonada), p.cierres)
    }

    @Test fun `irse mientras se abre descarta la sesion que llega tarde`() {
        val p = Puente().apply { espera = CompletableDeferred(); aperturas += AperturaAhorcado.Lista("s1") }; val c = montar(p)
        c.jugarConMichi(); c.volver()
        p.espera!!.complete(Unit)
        assertEquals(AhorcadoSesionUi.Inactiva, c.estado.value)
        assertEquals(listOf("s1" to ResultadoAhorcado.Abandonada), p.cierres)
    }

    @Test fun `reiniciar abandona la partida y abre una nueva`() {
        val p = Puente().apply { aperturas += AperturaAhorcado.Lista("s1"); aperturas += AperturaAhorcado.Lista("s2") }; val c = montar(p)
        c.jugarConMichi(); c.reiniciar(conMichi = true)
        assertEquals(AhorcadoSesionUi.Jugando("s2", 2), c.estado.value)
        assertEquals(listOf("s1" to ResultadoAhorcado.Abandonada), p.cierres)
    }

    @Test fun `tras recibir recompensa jugar otra vez comprueba de nuevo y respeta la espera`() {
        val p = Puente().apply {
            aperturas += AperturaAhorcado.Lista("s1"); aperturas += AperturaAhorcado.NoDisponible(ResultadoCuidado.EN_ESPERA)
        }
        val c = montar(p)
        c.jugarConMichi(); c.partidaTerminada(v); c.reiniciar(conMichi = true)
        assertEquals(AhorcadoSesionUi.NoDisponible(ResultadoCuidado.EN_ESPERA), c.estado.value)
    }

    @Test fun `retomar sigue con la sesion guardada y no abre otra`() {
        val p = Puente(); val c = montar(p)
        c.retomar("s7")
        assertEquals(AhorcadoSesionUi.Jugando("s7", 1), c.estado.value)
        assertEquals(0, p.abrirLlamadas)
        c.partidaTerminada(v)
        assertEquals("s7", p.cierres.single().first)
    }

    @Test fun `retomar una partida de practica no toca a Michi`() {
        val p = Puente(); val c = montar(p)
        c.retomar(null)
        c.partidaTerminada(v)
        assertEquals(AhorcadoSesionUi.Terminada(null, 1), c.estado.value)
        assertTrue(p.cierres.isEmpty())
    }

    @Test fun `no se puede retomar mientras ya se juega`() {
        val p = Puente().apply { aperturas += AperturaAhorcado.Lista("s1") }; val c = montar(p)
        c.jugarConMichi(); c.retomar("otra")
        assertEquals(AhorcadoSesionUi.Jugando("s1", 1), c.estado.value)
    }

    @Test fun `descartar una partida guardada cierra su sesion sin recompensa`() {
        val p = Puente(); val c = montar(p)
        c.descartarGuardada("s9"); c.descartarGuardada(null)
        assertEquals(listOf("s9" to ResultadoAhorcado.Abandonada), p.cierres)
    }
}
