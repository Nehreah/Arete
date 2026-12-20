package com.renea.arete_social.feature.ahorcado.match

import com.renea.arete_social.feature.ahorcado.content.Bolsa
import com.renea.arete_social.feature.ahorcado.content.Contenido
import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport
import com.renea.arete_social.feature.ahorcado.content.Dificultad
import com.renea.arete_social.feature.ahorcado.content.DificultadCoop
import com.renea.arete_social.feature.ahorcado.core.Fin
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CoopCoordinatorTest {
    private class RedFalsa {
        val flujos = HashMap<String, MutableSharedFlow<AhInbound>>()
        val enviados = mutableListOf<Pair<String, AhEnvelope>>()

        fun transporte(yo: String): AhorcadoTransport {
            val propio = MutableSharedFlow<AhInbound>(extraBufferCapacity = 64)
            flujos[yo] = propio
            return object : AhorcadoTransport {
                override val incoming: Flow<AhInbound> = propio
                override val linkedPeers: StateFlow<Int> = MutableStateFlow(1)
                override suspend fun send(peerId: String, envelope: AhEnvelope): Boolean {
                    enviados += peerId to envelope
                    flujos[peerId]?.emit(AhInbound(envelope, yo, signed = true))
                    return true
                }
            }
        }
    }

    private val entradasF1 = (1..12).map { i ->
        ContenidoTestSupport.entrada(
            id = "f1_${i.toString().padStart(3, '0')}",
            texto = "Frase de prueba numero $i".replace(Regex("[0-9]"), "x"),
            bolsa = Bolsa.F1
        )
    }
    private val contenido = Contenido(entradasF1 + ContenidoTestSupport.bolsaSintetica(12))
    private val otroContenido = Contenido(
        entradasF1.mapIndexed { i, e -> if (i == 2) e.copy(texto = "Otra frase distinta") else e } +
            ContenidoTestSupport.bolsaSintetica(12)
    )

    private fun coord(red: RedFalsa, yo: String, nombre: String, c: Contenido, scope: TestScope) = CoopCoordinator(
        transport = red.transporte(yo),
        meProvider = { yo },
        nameProvider = { nombre },
        contenidoProvider = { c },
        reglasPorBolsa = AhorcadoBalance::reglasCoop,
        scope = scope,
        wallMs = { 1_000_000L },
        monoMs = { scope.testScheduler.currentTime },
        semillaProvider = { 2L } // par -> empieza anfitrión
    )

    private fun TestScope.avanzar(ms: Long) {
        testScheduler.advanceTimeBy(ms)
        testScheduler.runCurrent()
    }

    @Test fun `una invitacion cooperativa con otra version de frases se rechaza con motivo claro`() {
        val scope = TestScope(UnconfinedTestDispatcher())
        val red = RedFalsa()
        val a = coord(red, "A", "Ana", contenido, scope)
        val b = coord(red, "B", "Beto", otroContenido, scope)
        a.start(); b.start()
        a.invitar(AhorcadoPeer("B", "Beto"), DificultadCoop.FACIL)
        scope.avanzar(50)

        assertNull(b.session.value)
        assertNotNull(b.notice.value)
        assertEquals(FaseCoop.CERRADO, a.session.value!!.fase)
        assertEquals(MotivoCierre.CONTENIDO_DISTINTO, a.session.value!!.motivoCierre)
    }

    @Test fun `partida cooperativa completa por turnos entre dos coordinadores`() {
        val scope = TestScope(UnconfinedTestDispatcher())
        val red = RedFalsa()
        val a = coord(red, "A", "Ana", contenido, scope)
        val b = coord(red, "B", "Beto", contenido, scope)
        a.start(); b.start()

        a.invitar(AhorcadoPeer("B", "Beto"), DificultadCoop.FACIL)
        scope.avanzar(50)
        assertEquals(FaseCoop.INVITADO, b.session.value!!.fase)
        b.aceptar(); scope.avanzar(50)
        b.listo(); scope.avanzar(50)
        assertTrue(a.session.value!!.puedeEmpezar)
        a.listo(); scope.avanzar(50)
        scope.avanzar(CoopTimings.COUNTDOWN_MS + 300L)

        assertEquals(FaseCoop.JUGANDO, a.session.value!!.fase)
        assertEquals(FaseCoop.JUGANDO, b.session.value!!.fase)
        assertTrue(a.session.value!!.soyTurno)

        val letras = soloLetras(normalizarTexto(a.session.value!!.entrada.texto)).toSet().toList()
        for (c in letras) {
            if (a.session.value!!.fase == FaseCoop.TERMINADO) break
            if (a.session.value!!.soyTurno) a.jugarLetra(c) else b.jugarLetra(c)
            scope.avanzar(50)
        }

        assertEquals(FaseCoop.TERMINADO, a.session.value!!.fase)
        assertEquals(FaseCoop.TERMINADO, b.session.value!!.fase)
        assertEquals(Fin.RESUELTO, a.session.value!!.estado.fin)
        assertEquals(a.session.value!!.estado, b.session.value!!.estado)
    }

    @Test fun `duelo y cooperativo ignoran invitaciones del otro modo`() {
        val scope = TestScope(UnconfinedTestDispatcher())
        val red = RedFalsa()
        val coopB = coord(red, "B", "Beto", contenido, scope)
        val dueloA = DueloCoordinator(
            red.transporte("A"), { "A" }, { "Ana" }, { contenido }, Reglas(), scope,
            wallMs = { 1_000_000L }, monoMs = { scope.testScheduler.currentTime }, semillaProvider = { 2L }
        )
        coopB.start(); dueloA.start()
        dueloA.retar(AhorcadoPeer("B", "Beto"), Dificultad.FACIL)
        scope.avanzar(50)
        assertNull("CoopCoordinator no debe abrir una invitación de Duelo", coopB.session.value)

        // Y al revés: sobre sin firma se descarta
        val cfg = CoopConfig(2L, Bolsa.F1, contenido.version(Bolsa.F1), "Ana")
        val inv = AhEnvelope(1, AHORCADO_GAME_ID, "S9", "A", "i9", 0, 1_000_000L, AhType.INV, cfg.encode())
        runBlocking { red.flujos.getValue("B").emit(AhInbound(inv, "A", signed = false)) }
        scope.testScheduler.runCurrent()
        assertNull(coopB.session.value)
    }
}
