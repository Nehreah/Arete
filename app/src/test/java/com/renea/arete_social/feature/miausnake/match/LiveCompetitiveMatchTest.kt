package com.renea.arete_social.feature.miausnake.match

import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.Challenge
import com.renea.arete_social.feature.miausnake.core.CompetitiveStatus
import com.renea.arete_social.feature.miausnake.core.CompetitorId
import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.core.ScheduledCompetitiveTurn
import com.renea.arete_social.feature.miausnake.core.SnakeCompetitor
import com.renea.arete_social.feature.miausnake.core.TestLevels
import com.renea.arete_social.feature.miausnake.integration.mesh.AreteMatchTransport
import com.renea.arete_social.feature.miausnake.ui.play.CompetitivePlayController
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveCompetitiveMatchTest {

    @Test
    fun `lobby config codifica duelo paralelo y competitivo en vivo con regla de choque`() {
        val ch = Challenge(1, 5, 'M', 0xABCDEF)
        val paralelo = LobbyConfig(ch, "Ana")
        assertEquals("MIAU1-5-M-ABCDEF;Ana", paralelo.encode())
        assertEquals(paralelo, LobbyConfig.parse(paralelo.encode()))

        val choqueSi = LobbyConfig(ch, "Ana", liveCompetitive = true, snakeCollision = true)
        assertTrue(choqueSi.encode().endsWith(";T1"))
        assertFalse(requireNotNull(LobbyConfig.parse("${ch.toCode()};Ana;C1")).scheduledTurns)
        assertEquals(choqueSi, LobbyConfig.parse(choqueSi.encode()))
        assertTrue(LobbyConfig.parse(choqueSi.encode())!!.liveCompetitive)
        assertTrue(LobbyConfig.parse(choqueSi.encode())!!.snakeCollision)

        val atravesar = LobbyConfig(ch, "Ana", liveCompetitive = true, snakeCollision = false)
        assertEquals(atravesar, LobbyConfig.parse(atravesar.encode()))
        assertTrue(LobbyConfig.parse(atravesar.encode())!!.liveCompetitive)
        assertFalse(LobbyConfig.parse(atravesar.encode())!!.snakeCollision)
    }

    @Test
    fun `live snapshot ida y vuelta conserva bocados choques y serpientes`() {
        val snap = LiveCompetitiveSnapshot(
            status = CompetitiveStatus.Running,
            elapsedMs = 14_350L,
            food = Cell(9, 4),
            host = SnakeCompetitor(
                snake = listOf(Cell(3, 6), Cell(2, 6), Cell(1, 6)),
                direction = Direction.RIGHT,
                foodEaten = 4,
                pendingGrowth = 1,
                score = 40,
                invulnerableTicks = 2,
                crashFlashTicks = 0,
                crashes = 1,
                ticksMoved = 37L
            ),
            guest = SnakeCompetitor(
                snake = listOf(Cell(10, 8), Cell(10, 9), Cell(10, 10)),
                direction = Direction.UP,
                foodEaten = 6,
                pendingGrowth = 0,
                score = 60,
                invulnerableTicks = 0,
                crashFlashTicks = 3,
                crashes = 0,
                ticksMoved = 52L
            )
        )
        val wire = snap.encode()
        val decoded = LiveCompetitiveSnapshot.parse(wire)
        assertNotNull(decoded)
        assertEquals(CompetitiveStatus.Running, decoded!!.status)
        assertEquals(14_350L, decoded.elapsedMs)
        assertEquals(Cell(9, 4), decoded.food)
        assertEquals(snap.host.snake, decoded.host.snake)
        assertEquals(4, decoded.host.foodEaten)
        assertEquals(1, decoded.host.crashes)
        assertEquals(snap.guest.snake, decoded.guest.snake)
        assertEquals(6, decoded.guest.foodEaten)
        assertEquals(Direction.UP, decoded.guest.direction)
        assertEquals(37L, decoded.host.ticksMoved)
        assertEquals(52L, decoded.guest.ticksMoved)

        // Cabe dentro de MatchCodec sin errores
        val env = MatchEnvelope(1, MATCH_GAME_ID, "s1", "peerA", "m1", 10, 1000, MatchType.LIVE_STATE, wire)
        assertTrue(MatchCodec.decode(MatchCodec.encode(env)) is EnvelopeDecode.Ok)

        // También conserva fase sub-tick y colas de giro pendientes
        val conFaseYCola = snap.copy(
            host = snap.host.copy(queue = listOf(Direction.UP)),
            guest = snap.guest.copy(queue = listOf(Direction.LEFT, Direction.DOWN)),
            hostAccMs = 115L,
            guestAccMs = 205L
        )
        val decoded6 = LiveCompetitiveSnapshot.parse(conFaseYCola.encode())
        assertNotNull(decoded6)
        assertEquals(115L, decoded6!!.hostAccMs)
        assertEquals(205L, decoded6.guestAccMs)
        assertEquals(listOf(Direction.UP), decoded6.host.queue)
        assertEquals(listOf(Direction.LEFT, Direction.DOWN), decoded6.guest.queue)
        assertEquals(37L, decoded6.host.ticksMoved)
        assertEquals(52L, decoded6.guest.ticksMoved)
        val bluetooth = conFaseYCola.copy(timing = LiveMatchTiming.BLUETOOTH)
        assertEquals(bluetooth, LiveCompetitiveSnapshot.parse(bluetooth.encode()))

        // Un snapshot del formato anterior (4 campos de metadatos, sin ticksMoved) sigue siendo
        // legible: los ticks quedan a 0 y el resto se conserva.
        val legado = conFaseYCola.encode().substringBeforeLast(',').substringBeforeLast(',')
        val decodedLegado = LiveCompetitiveSnapshot.parse(legado)
        assertNotNull(decodedLegado)
        assertEquals(0L, decodedLegado!!.host.ticksMoved)
        assertEquals(0L, decodedLegado.guest.ticksMoved)
        assertEquals(listOf(Direction.UP), decodedLegado.host.queue)
    }

    @Test
    fun `maquina competitiva en vivo sincroniza resultado final entre anfitrion e invitado`() {
        val ch = Challenge(1, 3, 'M', 0x123456)
        val host = MatchMachine.host(
            sessionId = "abcdef123456",
            me = "peerA",
            peer = "peerB",
            peerName = "Luis",
            challenge = ch,
            myName = "Ana",
            now = 0L,
            liveCompetitive = true,
            snakeCollision = true
        )
        val inviteEnv = MatchEnvelope(
            1, MATCH_GAME_ID, "abcdef123456", "peerA", "inv1", 0L, 0L,
            MatchType.LOBBY_INVITE, LobbyConfig(ch, "Ana", liveCompetitive = true, snakeCollision = true).encode()
        )
        val guest = MatchMachine.guest(
            inviteEnv, LobbyConfig(ch, "Ana", liveCompetitive = true, snakeCollision = true),
            "peerB", "Luis", 5L
        )

        var seqA = 1L
        var seqB = 0L
        fun deliver(from: String, to: MatchMachine, effs: List<MatchEffect>, now: Long) {
            for (e in effs) if (e is MatchEffect.Send) {
                val s = if (from == "peerA") seqA++ else seqB++
                val env = MatchEnvelope(1, MATCH_GAME_ID, to.sessionId, from, "id$from$s", s, now, e.type, e.payload)
                val back = to.onEnvelope(env, now)
                if (back.isNotEmpty()) {
                    val other = if (to === host) guest else host
                    deliver(if (from == "peerA") "peerB" else "peerA", other, back, now)
                }
            }
        }

        deliver("peerB", host, guest.accept(10L), 10L)
        deliver("peerB", host, guest.ready(20L), 20L)
        deliver("peerA", guest, host.ready(30L), 30L)
        host.tick(3_100L)
        guest.tick(3_100L)
        assertEquals(MatchPhase.PLAYING, host.phase)
        assertEquals(MatchPhase.PLAYING, guest.phase)
        assertTrue(guest.view(3_100L).liveCompetitive)
        assertTrue(guest.view(3_100L).snakeCollision)

        // Anfitrión gana 12 a 9; Guest recibe LIVE_RESULT y responde GAME_END
        val finHost = host.liveFinished(wonByMe = true, myBites = 12, peerBites = 9, elapsedMs = 28_500L, now = 32_000L)
        deliver("peerA", guest, finHost, 32_000L)

        assertEquals(MatchPhase.FINISHED, guest.phase)
        assertEquals(MatchVerdict.LOST, guest.verdict())
        assertEquals(MatchPhase.FINISHED, host.phase)
        assertEquals(MatchVerdict.WON, host.verdict())
        assertEquals(12, host.view(32_000L).myRun?.outcome?.bites)
        assertEquals(9, guest.view(32_000L).myRun?.outcome?.bites)
    }

    @Test
    fun `transporte respeta preferencia de bluetooth wifi o ambos sin difundir`() = runBlocking {
        var canalesUsados: Set<String>? = null
        var broadcastUsado = false
        val router = object : MessageRouter {
            override val peersConectados: StateFlow<Int> = MutableStateFlow(1)
            override suspend fun enrutar(paquete: PaqueteMesh, origenMac: String?) {}
            override suspend fun reenviar(paquete: PaqueteMesh) { broadcastUsado = true }
            override fun paquetesEntrantes(chatId: String): Flow<PaqueteMesh> = emptyFlow()
            override fun todosLosPaquetesEntrantes(): Flow<PaqueteMesh> = MutableSharedFlow()
            override fun paquetesParaMi(miId: String): Flow<PaqueteMesh> = emptyFlow()
            override fun registrarPeer(peer: PeerConnection) {}
            override fun removerPeer(dispositivoId: String) {}
            override fun canalesDePeer(peerId: String): Set<String> = setOf("wifi", "ble", "internet")
            override suspend fun enviarPorTransporte(
                destinatarioId: String,
                paquete: PaqueteMesh,
                canalesPermitidos: Set<String>?
            ): Boolean {
                canalesUsados = canalesPermitidos
                return false // Sin enlace dirigido, ningún modo debe difundir la jugada.
            }
        }
        val transport = AreteMatchTransport(router, { "yo" })
        val payload = LiveTurnCodec.encode(ScheduledCompetitiveTurn(1, 0, Direction.UP))
        val env = MatchEnvelope(1, MATCH_GAME_ID, "s1", "yo", "m1", 0, 100, MatchType.LIVE_TURN, payload)

        transport.setLinkPreference(MatchLinkPreference.BLUETOOTH)
        assertFalse(transport.send("amigo", env))
        assertEquals(setOf("ble"), canalesUsados)
        assertEquals(setOf("ble"), transport.activeChannelsFor("amigo"))
        assertFalse("En modo Bluetooth estricto no debe hacer broadcast", broadcastUsado)

        transport.setLinkPreference(MatchLinkPreference.WIFI)
        assertFalse(transport.send("amigo", env))
        assertEquals(setOf("wifi"), canalesUsados)
        assertEquals(setOf("wifi"), transport.activeChannelsFor("amigo"))
        assertFalse("En modo Wi-Fi estricto no debe hacer broadcast", broadcastUsado)

        transport.setLinkPreference(MatchLinkPreference.AUTO)
        assertFalse(transport.send("amigo", env))
        assertEquals(setOf("wifi", "ble"), canalesUsados)
        assertEquals(setOf("wifi", "ble"), transport.activeChannelsFor("amigo"))
        assertFalse(broadcastUsado)
    }

    @Test
    fun `realtimeMode se activa al entrar a partida en vivo y se desactiva al salir`() = runBlocking {
        val cambios = mutableListOf<Pair<String?, Boolean>>()
        val flujoEntrante = MutableSharedFlow<InboundMatch>()
        val transport = object : MatchTransport {
            override val incoming: Flow<InboundMatch> = flujoEntrante
            override val linkedPeers: StateFlow<Int> = MutableStateFlow(1)
            override suspend fun send(peerId: String, envelope: MatchEnvelope): Boolean = true
            override fun setRealtimeMode(peerId: String?, enabled: Boolean) {
                cambios += (peerId to enabled)
            }
        }
        val resolver = com.renea.arete_social.feature.miausnake.social.LevelResolver { _, _ ->
            com.renea.arete_social.feature.miausnake.core.TestLevels.open(12, 12)
        }
        val nowMs = System.currentTimeMillis()
        val coord = MatchCoordinator(
            transport = transport,
            meProvider = { "guest-1" },
            nameProvider = { "Guest" },
            resolver = resolver,
            store = com.renea.arete_social.feature.miausnake.data.InMemorySocialStore(),
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined),
            wallMs = { nowMs }
        )
        coord.start()
        val cfg = LobbyConfig(Challenge(1, 5, 'M', 777L), "Host", liveCompetitive = true, snakeCollision = true)
        flujoEntrante.emit(
            InboundMatch(
                MatchEnvelope(1, MATCH_GAME_ID, "sesslive1", "host-1", "inv1", 0, nowMs, MatchType.LOBBY_INVITE, cfg.encode()),
                "host-1",
                signed = true
            )
        )
        coord.accept()
        coord.ready()
        flujoEntrante.emit(
            InboundMatch(
                MatchEnvelope(1, MATCH_GAME_ID, "sesslive1", "host-1", "go1", 1, nowMs, MatchType.GAME_START, GameStart(777L, 0, 1500).encode()),
                "host-1",
                signed = true
            )
        )
        kotlinx.coroutines.delay(50L)
        coord.stop()
        kotlinx.coroutines.delay(350L)
        assertTrue("Debe activar realtimeMode para host-1 al iniciar cuenta atrás", cambios.contains("host-1" to true))
        assertTrue("Debe desactivar realtimeMode al detener coordinador", cambios.contains(null to false))
    }

    @Test
    fun `recupera el arranque sin GO ni primer tablero y recibe reintentos con el mismo paso`() = runBlocking {
        val flujoEntrante = MutableSharedFlow<InboundMatch>()
        val guestFlujo = MutableSharedFlow<InboundMatch>()
        val enviados = mutableListOf<MatchEnvelope>()
        val firstSent = kotlinx.coroutines.CompletableDeferred<Unit>()
        val relojHost = java.util.concurrent.atomic.AtomicLong(1_000L)
        val canales = java.util.concurrent.atomic.AtomicReference(setOf("wifi"))

        val transport = object : MatchTransport {
            override val incoming: Flow<InboundMatch> = flujoEntrante
            override val linkedPeers: StateFlow<Int> = MutableStateFlow(1)
            override suspend fun send(peerId: String, envelope: MatchEnvelope): Boolean {
                if (envelope.type == MatchType.LIVE_STATE) {
                    enviados += envelope
                    if (enviados.size == 1) firstSent.complete(Unit)
                    else guestFlujo.emit(InboundMatch(envelope, "host-1", true))
                }
                return true
            }
            override fun activeChannelsFor(peerId: String): Set<String> = canales.get()
        }
        val resolver = com.renea.arete_social.feature.miausnake.social.LevelResolver { _, _ ->
            com.renea.arete_social.feature.miausnake.core.TestLevels.open(12, 12)
        }
        val nowMs = System.currentTimeMillis()
        val hostCoord = MatchCoordinator(
            transport = transport,
            meProvider = { "host-1" },
            nameProvider = { "Host" },
            resolver = resolver,
            store = com.renea.arete_social.feature.miausnake.data.InMemorySocialStore(),
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined),
            wallMs = { nowMs },
            monoMs = relojHost::get
        )
        hostCoord.start()
        val cfg = LobbyConfig(Challenge(1, 5, 'M', 777L), "Host", liveCompetitive = true, snakeCollision = true)
        hostCoord.invite(NearbyPeer("guest-1", "Guest", isFriend = true, viaBluetooth = false, viaWifi = true), cfg.challenge, liveCompetitive = true, snakeCollision = true)
        val sessId = hostCoord.session.value!!.sessionId
        flujoEntrante.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sessId, "guest-1", "a1", 0, nowMs, MatchType.LOBBY_ACCEPT, "Guest"), "guest-1", true))
        flujoEntrante.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sessId, "guest-1", "r1", 1, nowMs, MatchType.LOBBY_READY, "Guest"), "guest-1", true))
        withTimeout(1_000L) { hostCoord.session.first { it?.canStart == true } }
        hostCoord.ready()
        withTimeout(1_000L) { hostCoord.session.first { it?.phase == MatchPhase.COUNTDOWN } }
        val guestCoord = MatchCoordinator(
            transport = object : MatchTransport {
                override val incoming: Flow<InboundMatch> = guestFlujo
                override val linkedPeers: StateFlow<Int> = MutableStateFlow(1)
                override suspend fun send(peerId: String, envelope: MatchEnvelope): Boolean {
                    if (envelope.type == MatchType.LIVE_TURN) {
                        flujoEntrante.emit(InboundMatch(envelope, "guest-1", true))
                    }
                    return true
                }
            },
            meProvider = { "guest-1" },
            nameProvider = { "Guest" },
            resolver = resolver,
            store = com.renea.arete_social.feature.miausnake.data.InMemorySocialStore(),
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined),
            wallMs = { nowMs }
        )
        guestCoord.start()
        guestFlujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sessId, "host-1", "i1", 0, nowMs, MatchType.LOBBY_INVITE, cfg.encode()), "host-1", true))
        guestCoord.accept()
        guestCoord.ready()
        withTimeout(1_000L) { guestCoord.session.first { it?.phase == MatchPhase.LOBBY && it.myReady } }

        val eng = com.renea.arete_social.feature.miausnake.core.CompetitiveEngine(
            com.renea.arete_social.feature.miausnake.core.TestLevels.open(12, 12), 777L, true
        )
        relojHost.addAndGet(3_100)
        withTimeout(1_500L) { hostCoord.session.first { it?.phase == MatchPhase.PLAYING } }
        val initial = LiveCompetitiveSnapshot.fromState(eng.state, timing = LiveMatchTiming.WIFI)
        hostCoord.broadcastLiveState(sessId, initial)
        withTimeout(1_000L) { firstSent.await() }
        relojHost.addAndGet(160L)
        hostCoord.broadcastLiveState(sessId, initial.copy(elapsedMs = 160L))
        assertEquals(160L, withTimeout(1_000L) { guestCoord.liveSnapshots.filterNotNull().first() }.elapsedMs)
        withTimeout(1_000L) { guestCoord.session.first { it?.phase == MatchPhase.PLAYING } }
        assertTrue(enviados[0].sequence < enviados[1].sequence)

        val startDirection = eng.state.rival.direction
        val turn = if (startDirection == Direction.UP || startDirection == Direction.DOWN) Direction.RIGHT else Direction.UP
        val first = ScheduledCompetitiveTurn(1L, 0, turn)
        val second = ScheduledCompetitiveTurn(2L, 0, startDirection.opposite)
        val received = async(start = CoroutineStart.UNDISPATCHED) { hostCoord.liveTurns.take(3).toList() }
        guestCoord.sendLiveTurn(sessId, second)
        guestCoord.sendLiveTurn(sessId, first)
        guestCoord.sendLiveTurn(sessId, first)
        val turns = withTimeout(1_000L) { received.await() }
        assertEquals(listOf(second, first, first), turns)
        turns.forEach { eng.scheduleTurn(CompetitorId.RIVAL, it) }
        repeat(2) { eng.stepCompetitor(CompetitorId.RIVAL) }
        relojHost.addAndGet(160L)
        val confirmed = LiveCompetitiveSnapshot.fromState(eng.state, timing = LiveMatchTiming.WIFI).copy(elapsedMs = 320L)
        hostCoord.broadcastLiveState(sessId, confirmed)
        val guestBoard = withTimeout(1_000L) { guestCoord.liveSnapshots.filterNotNull().first { it.elapsedMs == 320L } }
        assertEquals(confirmed, guestBoard)
        canales.set(emptySet())
        assertFalse(hostCoord.hasLiveBluetoothFallback("guest-1"))
        canales.set(setOf("wifi", "ble"))
        assertFalse(hostCoord.hasLiveBluetoothFallback("guest-1"))
        canales.set(setOf("ble"))
        assertTrue(hostCoord.hasLiveBluetoothFallback("guest-1"))
        val transition = confirmed.copy(timing = LiveMatchTiming.BLUETOOTH)
        hostCoord.broadcastLiveState(sessId, transition, important = true)
        assertEquals(transition, withTimeout(1_000L) {
            guestCoord.liveSnapshots.filterNotNull().first { it.timing == LiveMatchTiming.BLUETOOTH }
        })
        val lateWifi = enviados.last().copy(messageId = "wifi-atrasado", payload = confirmed.encode())
        guestFlujo.emit(InboundMatch(lateWifi, "host-1", true))
        assertEquals(transition, guestCoord.liveSnapshots.value)
        hostCoord.stop()
        guestCoord.stop()
    }

    @Test
    fun `el anfitrion cambia el paso sin reiniciar el reloj ni perder giros`() {
        val level = com.renea.arete_social.feature.miausnake.core.TestLevels.open(12, 12)
        val controller = CompetitivePlayController(level, 777L, true, liveTiming = LiveMatchTiming.WIFI)
        val rival = controller.engine.state.rival
        val dir = if (rival.direction == Direction.UP || rival.direction == Direction.DOWN) Direction.RIGHT else Direction.UP
        val turn = ScheduledCompetitiveTurn(1L, rival.crashes, dir)
        controller.remoteRivalTurn(turn)
        controller.onFrame(100_000_000L, 100_000_000L)
        val state = controller.engine.state
        val snapshots = mutableListOf<Pair<LiveCompetitiveSnapshot, Boolean>>()
        controller.onSnapshotStep = { snap, important -> snapshots += snap to important }

        controller.useBluetoothTiming()
        controller.useBluetoothTiming()

        assertEquals(state, controller.engine.state)
        assertEquals(100L, controller.engine.currentRivalAccMs)
        assertEquals(300, controller.engine.rivalTickMs())
        val (snapshot, important) = snapshots.single()
        assertTrue(important)
        assertEquals(LiveMatchTiming.BLUETOOTH, snapshot.timing)
        assertEquals(state.elapsedMs, snapshot.elapsedMs)
        controller.onFrame(200_000_000L, 100_000_000L)
        assertEquals(0L, controller.engine.state.rival.ticksMoved)
        controller.onFrame(300_000_000L, 100_000_000L)
        assertEquals(1L, controller.engine.state.rival.ticksMoved)
        assertEquals(dir, controller.engine.state.rival.direction)
    }

    @Test
    fun `el anfitrion dibuja durante todo el paso y no retrocede al alargarlo`() {
        val controller = CompetitivePlayController(TestLevels.open(), 777L, false, liveTiming = LiveMatchTiming.WIFI)
        controller.turn(Direction.UP)
        controller.onFrame(100_000_000L, 100_000_000L)
        controller.onFrame(200_000_000L, 100_000_000L)
        assertEquals(Direction.UP, controller.engine.state.player.direction)
        controller.onFrame(300_000_000L, 100_000_000L)

        val playerBefore = controller.playerRenderAlpha
        val rivalBefore = controller.rivalRenderAlpha
        assertTrue(playerBefore in 0.4f..0.6f)
        assertTrue(rivalBefore in 0.4f..0.6f)
        controller.useBluetoothTiming()
        assertEquals(playerBefore, controller.playerRenderAlpha, 0.001f)
        assertEquals(rivalBefore, controller.rivalRenderAlpha, 0.001f)

        controller.onFrame(400_000_000L, 100_000_000L)
        assertEquals((1f + playerBefore) / 2, controller.playerRenderAlpha, 0.001f)
        assertEquals((1f + rivalBefore) / 2, controller.rivalRenderAlpha, 0.001f)
        controller.onFrame(500_000_000L, 100_000_000L)
        assertEquals(2L, controller.engine.state.player.ticksMoved)
        assertEquals(2L, controller.engine.state.rival.ticksMoved)
        assertEquals(0f, controller.playerRenderAlpha, 0.001f)
        assertEquals(0f, controller.rivalRenderAlpha, 0.001f)
    }

    @Test
    fun `el anfitrion dibuja la pose completa al reaparecer tras un choque`() {
        val level = TestLevels.open(walls = setOf(Cell(11, 14)))
        val controller = CompetitivePlayController(level, 777L, false, liveTiming = LiveMatchTiming.WIFI)

        controller.onFrame(100_000_000L, 100_000_000L)
        controller.onFrame(200_000_000L, 100_000_000L)
        controller.onFrame(250_000_000L, 50_000_000L)

        assertEquals(1, controller.engine.state.player.crashes)
        assertEquals(level.spawn, controller.engine.state.player.snake.first())
        assertEquals(0.25f, controller.engine.playerAlpha, 0.001f)
        assertEquals(1f, controller.playerRenderAlpha, 0.001f)
    }

    @Test
    fun `Bluetooth deja mas margen sin mover los giros ya programados`() {
        val snake = SnakeCompetitor(listOf(Cell(2, 2)), Direction.RIGHT, crashes = 1, ticksMoved = 10)
        val wifi = LiveMatchTiming.WIFI.planTurn(snake, Direction.UP, emptyList(), 260, 120, 25)
        val bluetooth = LiveMatchTiming.BLUETOOTH.planTurn(snake, Direction.UP, emptyList(), 300, 120, 25)
        assertEquals(ScheduledCompetitiveTurn(11, 1, Direction.UP), wifi)
        assertEquals(ScheduledCompetitiveTurn(12, 1, Direction.UP), bluetooth)
        val next = LiveMatchTiming.BLUETOOTH.planTurn(snake, Direction.LEFT, listOf(requireNotNull(bluetooth)), 300, 120, 25)
        assertEquals(ScheduledCompetitiveTurn(13, 1, Direction.LEFT), next)
        assertEquals(next, LiveTurnCodec.parseTurn(LiveTurnCodec.encode(requireNotNull(next))))
        assertEquals(null, LiveTurnCodec.parseTurn("L"))
        assertEquals(null, LiveTurnCodec.parseTurn("0,1,L"))
    }

    @Test
    fun `un snapshot con secuencia reiniciada sigue actualizando la pantalla del invitado`() = runBlocking {
        val flujo = MutableSharedFlow<InboundMatch>()
        val guest = MatchCoordinator(
            transport = object : MatchTransport {
                override val incoming: Flow<InboundMatch> = flujo
                override val linkedPeers: StateFlow<Int> = MutableStateFlow(1)
                override suspend fun send(peerId: String, envelope: MatchEnvelope): Boolean = true
            },
            meProvider = { "guest-1" },
            nameProvider = { "Guest" },
            resolver = com.renea.arete_social.feature.miausnake.social.LevelResolver { _, _ ->
                com.renea.arete_social.feature.miausnake.core.TestLevels.open(12, 12)
            },
            store = com.renea.arete_social.feature.miausnake.data.InMemorySocialStore(),
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined),
            wallMs = { 1000L }
        )
        guest.start()
        val cfg = LobbyConfig(Challenge(1, 5, 'M', 777L), "Host", liveCompetitive = true, snakeCollision = true)
        val sess = "sess-seq-reset"
        flujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sess, "host-1", "i1", 0, 1000L, MatchType.LOBBY_INVITE, cfg.encode()), "host-1", true))
        guest.accept()
        guest.ready()
        flujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sess, "host-1", "g1", 1, 1000L, MatchType.GAME_START, GameStart(777L, 0, 3000).encode()), "host-1", true))

        val eng = com.renea.arete_social.feature.miausnake.core.CompetitiveEngine(
            com.renea.arete_social.feature.miausnake.core.TestLevels.open(12, 12), 777L, true
        )
        val early = LiveCompetitiveSnapshot.fromState(eng.state).copy(elapsedMs = 1_000L).encode()
        flujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sess, "host-1", "ls100", 100, 1000L, MatchType.LIVE_STATE, early), "host-1", true))
        assertEquals(MatchPhase.PLAYING, guest.session.value?.phase)
        // El anfitrión reabrió su coordinador y el contador volvió a 0: el snapshot es más nuevo
        // por `elapsedMs` aunque su secuencia sea menor. Debe aplicarse igual.
        val newer = LiveCompetitiveSnapshot.fromState(eng.state).copy(elapsedMs = 5_000L).encode()
        flujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sess, "host-1", "ls2", 2, 1000L, MatchType.LIVE_STATE, newer), "host-1", true))
        kotlinx.coroutines.delay(30L)
        assertEquals(5_000L, guest.liveSnapshots.value?.elapsedMs)
        flujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sess, "host-1", "ls101", 101, 1000L, MatchType.LIVE_STATE, early), "host-1", true))
        assertEquals(5_000L, guest.liveSnapshots.value?.elapsedMs)
        guest.stop()
    }
}
