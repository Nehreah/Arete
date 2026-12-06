package com.renea.arete_social.feature.ahorcado.match

import com.renea.arete_social.feature.ahorcado.content.Bolsa
import com.renea.arete_social.feature.ahorcado.content.Contenido
import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport
import com.renea.arete_social.feature.ahorcado.content.Dificultad
import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.Resultado
import com.renea.arete_social.feature.ahorcado.core.aplicar
import com.renea.arete_social.feature.ahorcado.core.resultado
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dos coordinadores unidos por un transporte falso en memoria: lo que no puede probar la máquina sola. */
@OptIn(ExperimentalCoroutinesApi::class)
class DueloCoordinatorTest {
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

    private val reglas = Reglas()
    private val contenido: Contenido = Contenido(ContenidoTestSupport.bolsaSintetica(12))

    /** Mismo contenido salvo un texto: la versión (CRC) de la bolsa P1 cambia. */
    private val otroContenido: Contenido = Contenido(
        ContenidoTestSupport.bolsaSintetica(12).mapIndexed { i, e -> if (i == 3) e.copy(texto = "zzzz") else e }
    )

    private fun coordinador(red: RedFalsa, yo: String, nombre: String, c: Contenido, scope: TestScope) = DueloCoordinator(
        transport = red.transporte(yo),
        meProvider = { yo },
        nameProvider = { nombre },
        contenidoProvider = { c },
        reglas = reglas,
        scope = scope,
        wallMs = { 1_000_000L },
        monoMs = { scope.testScheduler.currentTime },
        semillaProvider = { 7L }
    )

    private fun TestScope.avanzar(ms: Long) {
        testScheduler.advanceTimeBy(ms)
        testScheduler.runCurrent()
    }

    private fun jugar(texto: String, extra: String = ""): Pair<Resultado, List<Jugada>> {
        val js = (extra + texto.toSet().joinToString("")).map { Jugada.Letra(it) }
        var e = Estado.nuevo(texto)
        for (j in js) e = aplicar(e, reglas, j)
        return e.resultado() to js
    }

    @Test fun `una invitacion con otra version del contenido se rechaza con motivo claro`() {
        val scope = TestScope(UnconfinedTestDispatcher())
        val red = RedFalsa()
        val a = coordinador(red, "A", "Ana", contenido, scope)
        val b = coordinador(red, "B", "Beto", otroContenido, scope)
        a.start(); b.start()
        a.retar(AhorcadoPeer("B", "Beto"), Dificultad.FACIL)
        scope.avanzar(50)

        assertNull("el invitado no debe abrir ninguna partida", b.session.value)
        assertNotNull("el invitado debe explicar por qué", b.notice.value)
        assertTrue(red.enviados.any { (para, env) -> para == "A" && env.type == AhType.LEFT && env.payload == MotivoSalida.CONTENIDO.wire })
        val vistaA = a.session.value!!
        assertEquals(FaseDuelo.CERRADO, vistaA.fase)
        assertEquals(MotivoCierre.CONTENIDO_DISTINTO, vistaA.motivoCierre)
    }

    @Test fun `un duelo completo entre dos coordinadores elige la misma palabra y da el veredicto`() {
        val scope = TestScope(UnconfinedTestDispatcher())
        val red = RedFalsa()
        val a = coordinador(red, "A", "Ana", contenido, scope)
        val b = coordinador(red, "B", "Beto", contenido, scope)
        a.start(); b.start()

        a.retar(AhorcadoPeer("B", "Beto"), Dificultad.FACIL)
        scope.avanzar(50)
        assertEquals(FaseDuelo.INVITADO, b.session.value!!.fase)
        assertEquals(a.session.value!!.entrada, b.session.value!!.entrada)

        b.aceptar(); scope.avanzar(50)
        b.listo(); scope.avanzar(50)
        assertTrue(a.session.value!!.puedeEmpezar)
        a.listo(); scope.avanzar(50)
        scope.avanzar(DueloTimings.COUNTDOWN_MS + 600L)
        assertEquals(FaseDuelo.JUGANDO, a.session.value!!.fase)
        assertEquals(FaseDuelo.JUGANDO, b.session.value!!.fase)

        val texto = a.session.value!!.entrada.texto
        val (rA, jA) = jugar(texto)                // sin errores
        val (rB, jB) = jugar(texto, extra = "zw")  // con dos errores y más turnos
        a.jugadorTermino(rA, jA); scope.avanzar(50)
        b.jugadorTermino(rB, jB); scope.avanzar(50)

        assertEquals(FaseDuelo.TERMINADO, a.session.value!!.fase)
        assertEquals(FaseDuelo.TERMINADO, b.session.value!!.fase)
        assertEquals(VeredictoDuelo.GANO, a.session.value!!.veredicto)
        assertEquals(VeredictoDuelo.PERDIO, b.session.value!!.veredicto)
    }

    @Test fun `un resultado que no reproduce las jugadas no se envia y el jugador sale`() {
        val scope = TestScope(UnconfinedTestDispatcher())
        val red = RedFalsa()
        val a = coordinador(red, "A", "Ana", contenido, scope)
        val b = coordinador(red, "B", "Beto", contenido, scope)
        a.start(); b.start()
        a.retar(AhorcadoPeer("B", "Beto"), Dificultad.FACIL); scope.avanzar(50)
        b.aceptar(); scope.avanzar(50)
        b.listo(); scope.avanzar(50)
        a.listo(); scope.avanzar(50)
        scope.avanzar(DueloTimings.COUNTDOWN_MS + 600L)

        a.jugadorTermino(Resultado(true, 1, 0), listOf(Jugada.Letra('Z'))) // miente: ni resuelve ni tiene 0 errores
        scope.avanzar(50)
        assertTrue(red.enviados.none { (_, env) -> env.type == AhType.RES })
        assertEquals(FaseDuelo.CERRADO, a.session.value!!.fase)
    }

    @Test fun `sin enlace con ningun telefono no se puede retar`() {
        val scope = TestScope(UnconfinedTestDispatcher())
        val sinEnlace = object : AhorcadoTransport {
            override val incoming: Flow<AhInbound> = MutableSharedFlow()
            override val linkedPeers: StateFlow<Int> = MutableStateFlow(0)
            override suspend fun send(peerId: String, envelope: AhEnvelope) = false
        }
        val c = DueloCoordinator(sinEnlace, { "A" }, { "Ana" }, { contenido }, reglas, scope, semillaProvider = { 1L })
        c.retar(AhorcadoPeer("B", "Beto"), Dificultad.FACIL)
        scope.avanzar(10)
        assertNull(c.session.value)
        assertNotNull(c.notice.value)
    }

    @Test fun `los sobres sin firma o con remitente distinto al autenticado se descartan`() {
        val scope = TestScope(UnconfinedTestDispatcher())
        val red = RedFalsa()
        val b = coordinador(red, "B", "Beto", contenido, scope)
        b.start()
        val config = DueloConfig(5L, Bolsa.P1, contenido.version(Bolsa.P1), "Ana")
        val inv = AhEnvelope(1, AHORCADO_GAME_ID, "S1", "A", "i1", 0, 1_000_000L, AhType.INV, config.encode())
        runBlockingEmit(scope) { red.flujos.getValue("B").emit(AhInbound(inv, "A", signed = false)) }
        runBlockingEmit(scope) { red.flujos.getValue("B").emit(AhInbound(inv, "OTRO", signed = true)) }
        scope.avanzar(10)
        assertNull(b.session.value)
        runBlockingEmit(scope) { red.flujos.getValue("B").emit(AhInbound(inv, "A", signed = true)) }
        scope.avanzar(10)
        assertEquals(FaseDuelo.INVITADO, b.session.value!!.fase)
    }

    private fun runBlockingEmit(scope: TestScope, bloque: suspend () -> Unit) {
        runBlocking { bloque() }
        scope.testScheduler.runCurrent()
    }
}
