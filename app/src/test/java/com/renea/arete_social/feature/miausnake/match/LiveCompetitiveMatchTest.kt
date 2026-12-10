package com.renea.arete_social.feature.miausnake.match

import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.Challenge
import com.renea.arete_social.feature.miausnake.core.CompetitiveStatus
import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.core.SnakeCompetitor
import com.renea.arete_social.feature.miausnake.integration.mesh.AreteMatchTransport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
    fun `transporte respeta preferencia de bluetooth wifi o ambos sin mezclar canales`() = runBlocking {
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
            override suspend fun enviarPorTransporte(
                destinatarioId: String,
                paquete: PaqueteMesh,
                canalesPermitidos: Set<String>?
            ): Boolean {
                canalesUsados = canalesPermitidos
                return false // Simula falta de enlace para probar no-fallback en BT/Wi-Fi estricto
            }
        }
        val transport = AreteMatchTransport(router, { "yo" })
        val env = MatchEnvelope(1, MATCH_GAME_ID, "s1", "yo", "m1", 0, 100, MatchType.LIVE_TURN, "U")

        transport.setLinkPreference(MatchLinkPreference.BLUETOOTH)
        assertFalse(transport.send("amigo", env))
        assertEquals(setOf("ble"), canalesUsados)
        assertFalse("En modo Bluetooth estricto no debe hacer broadcast", broadcastUsado)

        transport.setLinkPreference(MatchLinkPreference.WIFI)
        assertFalse(transport.send("amigo", env))
        assertEquals(setOf("wifi"), canalesUsados)
        assertFalse("En modo Wi-Fi estricto no debe hacer broadcast", broadcastUsado)

        transport.setLinkPreference(MatchLinkPreference.AUTO)
        assertTrue(transport.send("amigo", env))
        assertEquals(setOf("wifi", "ble"), canalesUsados)
        assertTrue(broadcastUsado)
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
    fun `prioriza giros sobre snapshots conflacionados con secuencia monotona y despierta countdown del invitado`() = runBlocking {
        val flujoEntrante = MutableSharedFlow<InboundMatch>()
        val enviados = mutableListOf<MatchEnvelope>()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var bloquearPrimerEnvio = false

        val transport = object : MatchTransport {
            override val incoming: Flow<InboundMatch> = flujoEntrante
            override val linkedPeers: StateFlow<Int> = MutableStateFlow(1)
            override suspend fun send(peerId: String, envelope: MatchEnvelope): Boolean {
                if (bloquearPrimerEnvio) {
                    bloquearPrimerEnvio = false
                    gate.await()
                }
                synchronized(enviados) { enviados += envelope }
                return true
            }
            override fun activeChannelsFor(peerId: String): Set<String> = setOf("wifi")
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
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default),
            wallMs = { nowMs }
        )
        hostCoord.start()
        val cfg = LobbyConfig(Challenge(1, 5, 'M', 777L), "Host", liveCompetitive = true, snakeCollision = true)
        hostCoord.invite(NearbyPeer("guest-1", "Guest", isFriend = true, viaBluetooth = false, viaWifi = true), cfg.challenge, liveCompetitive = true, snakeCollision = true)
        kotlinx.coroutines.delay(40L)
        val sessId = hostCoord.session.value!!.sessionId
        flujoEntrante.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sessId, "guest-1", "a1", 0, nowMs, MatchType.LOBBY_ACCEPT, "Guest"), "guest-1", true))
        flujoEntrante.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sessId, "guest-1", "r1", 1, nowMs, MatchType.LOBBY_READY, "Guest"), "guest-1", true))
        kotlinx.coroutines.delay(30L)
        hostCoord.ready()
        // Esperar a que termine el countdown (3s) o probar estado en PLAYING cuando corresponda:
        // Simulamos un invitado en COUNTDOWN que recibe LIVE_STATE temprano del anfitrión
        val guestFlujo = MutableSharedFlow<InboundMatch>()
        val guestCoord = MatchCoordinator(
            transport = object : MatchTransport {
                override val incoming: Flow<InboundMatch> = guestFlujo
                override val linkedPeers: StateFlow<Int> = MutableStateFlow(1)
                override suspend fun send(peerId: String, envelope: MatchEnvelope): Boolean = true
            },
            meProvider = { "guest-1" },
            nameProvider = { "Guest" },
            resolver = resolver,
            store = com.renea.arete_social.feature.miausnake.data.InMemorySocialStore(),
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Unconfined),
            wallMs = { nowMs }
        )
        guestCoord.start()
        guestFlujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, "sess99", "host-1", "i1", 0, nowMs, MatchType.LOBBY_INVITE, cfg.encode()), "host-1", true))
        guestCoord.accept()
        guestCoord.ready()
        guestFlujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, "sess99", "host-1", "g1", 1, nowMs, MatchType.GAME_START, GameStart(777L, 0, 3000).encode()), "host-1", true))
        assertEquals(MatchPhase.COUNTDOWN, guestCoord.session.value?.phase)

        val eng = com.renea.arete_social.feature.miausnake.core.CompetitiveEngine(
            com.renea.arete_social.feature.miausnake.core.TestLevels.open(12, 12), 777L, true
        )
        val snapWire = LiveCompetitiveSnapshot.fromState(eng.state).encode()
        guestFlujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, "sess99", "host-1", "ls1", 2, nowMs, MatchType.LIVE_STATE, snapWire), "host-1", true))
        assertEquals(MatchPhase.PLAYING, guestCoord.session.value?.phase)
        assertNotNull(guestCoord.liveSnapshots.value)

        // Secuencia monotónica tras esperar countdown en hostCoord
        kotlinx.coroutines.delay(3_150L)
        assertEquals(MatchPhase.PLAYING, hostCoord.session.value?.phase)
        synchronized(enviados) { enviados.clear() }
        bloquearPrimerEnvio = true
        hostCoord.broadcastLiveState(LiveCompetitiveSnapshot.fromState(eng.state), important = true)
        kotlinx.coroutines.delay(20L)
        // Mientras el primer envío está retenido, encolar otro snapshot y un giro:
        hostCoord.broadcastLiveState(LiveCompetitiveSnapshot.fromState(eng.state), important = true)
        hostCoord.sendLiveTurn(Direction.UP)
        kotlinx.coroutines.delay(20L)
        gate.complete(Unit)
        kotlinx.coroutines.delay(80L)

        val liveSeqs = synchronized(enviados) { enviados.map { it.type to it.sequence } }
        assertTrue("Debe haberse enviado el giro LIVE_TURN", liveSeqs.any { it.first == MatchType.LIVE_TURN })
        assertEquals("Las secuencias en el cable deben crecer estrictamente sin inversiones",
            liveSeqs.map { it.second }, liveSeqs.map { it.second }.sorted())
        assertTrue(liveSeqs.map { it.second }.distinct().size == liveSeqs.size)

        hostCoord.stop()
        guestCoord.stop()
    }

    @Test
    fun `los giros no se descartan por un snapshot con secuencia mayor y admiten reintentos`() = runBlocking {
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
        val sess = "sess-live-turn"
        flujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sess, "host-1", "i1", 0, 1000L, MatchType.LOBBY_INVITE, cfg.encode()), "host-1", true))
        guest.accept()
        guest.ready()
        flujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sess, "host-1", "g1", 1, 1000L, MatchType.GAME_START, GameStart(777L, 0, 3000).encode()), "host-1", true))
        assertEquals(MatchPhase.COUNTDOWN, guest.session.value?.phase)

        val eng = com.renea.arete_social.feature.miausnake.core.CompetitiveEngine(
            com.renea.arete_social.feature.miausnake.core.TestLevels.open(12, 12), 777L, true
        )
        val snapWire = LiveCompetitiveSnapshot.fromState(eng.state).encode()
        // Snapshot con secuencia 10 (más nueva) que despierta la partida en el invitado.
        flujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sess, "host-1", "ls10", 10, 1000L, MatchType.LIVE_STATE, snapWire), "host-1", true))
        assertEquals(MatchPhase.PLAYING, guest.session.value?.phase)

        val giros = mutableListOf<Direction>()
        val job = launch { guest.liveTurns.collect { giros += it } }
        kotlinx.coroutines.delay(20L) // deja que el colector se suscriba antes de emitir
        // Un giro con secuencia 9 (anterior al snapshot 10) debe aplicarse igualmente.
        val turnWire = LiveTurnCodec.encode(Direction.UP)
        flujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sess, "host-1", "t9", 9, 1000L, MatchType.LIVE_TURN, turnWire), "host-1", true))
        // Reintento idéntico: el motor lo ignora por ser duplicado, pero no debe bloquear el carril.
        flujo.emit(InboundMatch(MatchEnvelope(1, MATCH_GAME_ID, sess, "host-1", "t9b", 9, 1000L, MatchType.LIVE_TURN, turnWire), "host-1", true))
        kotlinx.coroutines.delay(100L)
        job.cancel()
        assertEquals("Ambos giros deben llegar al motor (deduplicado allí)", listOf(Direction.UP, Direction.UP), giros)
        guest.stop()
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
        guest.stop()
    }
}
