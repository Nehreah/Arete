package com.renea.arete_social.feature.miausnake.match

import com.renea.arete_social.feature.juegos.partida.AdmisionRetosMichi
import com.renea.arete_social.feature.miausnake.core.Challenge
import com.renea.arete_social.feature.miausnake.core.ChallengePacket
import com.renea.arete_social.feature.miausnake.core.ChallengeResult
import com.renea.arete_social.feature.miausnake.core.CompetitiveStatus
import com.renea.arete_social.feature.miausnake.core.RULES_VERSION
import com.renea.arete_social.feature.miausnake.core.ScheduledCompetitiveTurn
import com.renea.arete_social.feature.miausnake.core.TurnInput
import com.renea.arete_social.feature.miausnake.core.Verdict
import com.renea.arete_social.feature.miausnake.core.utcDay
import com.renea.arete_social.feature.miausnake.core.verifyChallengeResult
import com.renea.arete_social.feature.miausnake.data.SocialStore
import com.renea.arete_social.feature.miausnake.social.ChallengeBook
import com.renea.arete_social.feature.miausnake.social.ChallengeImporter
import com.renea.arete_social.feature.miausnake.social.ChallengeRole
import com.renea.arete_social.feature.miausnake.social.Ids
import com.renea.arete_social.feature.miausnake.social.ImportOutcome
import com.renea.arete_social.feature.miausnake.social.LevelResolver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

sealed interface SpikeState {
    data object Idle : SpikeState
    data class Running(val sent: Int, val total: Int) : SpikeState
    data class Done(val report: SpikeReport) : SpikeState
}

/**
 * Pega la máquina de estados con el mundo: transporte, reloj, re-simulación y persistencia.
 * Vive SOLO mientras la pantalla de cercanía está abierta ([start]/[stop]): no escucha ni responde en
 * segundo plano, y nada empieza sin una acción explícita de la persona (invitar, aceptar, listo).
 *
 * Seguridad:
 *  - Solo se procesan sobres de paquetes FIRMADOS cuyo remitente autenticado por la malla coincide con
 *    el `senderPeerId` del sobre. Sin firma o con otro remitente: se descarta.
 *  - El resultado del rival jamás se cree: se re-simula ([ChallengeImporter]) y debe ser de ESTE reto.
 *  - Una invitación vieja (`sentAt`) o de una sesión ya cerrada no se puede «resucitar» con balizas tardías.
 *  - Un duelo no da recompensa a Michi ni toca los récords del mapa: solo escribe su propio historial.
 */
class MatchCoordinator(
    private val transport: MatchTransport,
    private val meProvider: () -> String?,
    private val nameProvider: () -> String,
    private val resolver: LevelResolver,
    private val store: SocialStore,
    private val scope: CoroutineScope,
    private val wallMs: () -> Long = { System.currentTimeMillis() },
    private val monoMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val newId: () -> String = { UUID.randomUUID().toString().replace("-", "") },
    private val workDispatcher: CoroutineDispatcher = Dispatchers.Default
) {
    private val lock = Mutex()
    private var machine: MatchMachine? = null
    private var finalized = false
    private val admisionRetos = AdmisionRetosMichi(monoMs)
    private val lastPongAt = HashMap<String, Long>()
    private var pongSeq = 0L
    private val outbox = Channel<Pair<String, MatchEnvelope>>(Channel.UNLIMITED)
    private val liveTurnOutbox = Channel<Pair<String, MatchEnvelope>>(capacity = 64)
    private val latestLiveState = AtomicReference<Pair<String, MatchEnvelope>?>(null)
    private val txWakeup = Channel<Unit>(Channel.CONFLATED)
    private var jobs: List<Job> = emptyList()
    private var stopJob: Job? = null
    private var lifeEpoch = 0L
    @Volatile private var realtimeBoostPeer: String? = null

    private val _session = MutableStateFlow<MatchView?>(null)
    val session: StateFlow<MatchView?> = _session.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    /** Aviso corto para la pantalla (p. ej. «no hay teléfonos conectados»). */
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private val _spike = MutableStateFlow<SpikeState>(SpikeState.Idle)
    val spike: StateFlow<SpikeState> = _spike.asStateFlow()

    private val _ledger = MutableStateFlow(runCatching { store.loadMatches() }.getOrDefault(MatchLedger.EMPTY))
    val ledger: StateFlow<MatchLedger> = _ledger.asStateFlow()

    private val _linkPreference = MutableStateFlow(MatchLinkPreference.AUTO)
    val linkPreference: StateFlow<MatchLinkPreference> = _linkPreference.asStateFlow()

    private val _liveTurns = MutableSharedFlow<ScheduledCompetitiveTurn>(extraBufferCapacity = 64)
    val liveTurns: SharedFlow<ScheduledCompetitiveTurn> = _liveTurns.asSharedFlow()

    private val _liveSnapshots = MutableStateFlow<LiveCompetitiveSnapshot?>(null)
    val liveSnapshots: StateFlow<LiveCompetitiveSnapshot?> = _liveSnapshots.asStateFlow()

    @Volatile private var lastLiveStateSentAt = 0L
    @Volatile private var lastImportantLiveStateSentAt = 0L
    @Volatile private var lastLiveSnapshot: LiveCompetitiveSnapshot? = null
    @Volatile private var lastFinalLiveResendAt = 0L

    val linkedPeers: StateFlow<Int> get() = transport.linkedPeers

    fun setLinkPreference(preference: MatchLinkPreference) {
        _linkPreference.value = preference
        transport.setLinkPreference(preference)
    }

    fun ensurePeerLink(peerId: String) {
        transport.ensurePeerLink(peerId)
    }

    fun liveTiming(peerId: String): LiveMatchTiming = when (_linkPreference.value) {
        MatchLinkPreference.WIFI -> LiveMatchTiming.WIFI
        MatchLinkPreference.BLUETOOTH -> LiveMatchTiming.BLUETOOTH
        MatchLinkPreference.AUTO ->
            if ("wifi" in transport.activeChannelsFor(peerId)) LiveMatchTiming.WIFI else LiveMatchTiming.BLUETOOTH
    }

    fun hasLiveBluetoothFallback(peerId: String): Boolean {
        if (_linkPreference.value != MatchLinkPreference.AUTO) return false
        val channels = transport.activeChannelsFor(peerId)
        return "ble" in channels && "wifi" !in channels
    }

    /** ¿La última medición real del transporte fue APTA y reciente? Útil como diagnóstico opcional. */
    fun gateOpen(): Boolean = NearbyGate.isOpen(SpikeReport.fromText(store.loadSpike()), wallMs())
    fun lastSpike(): SpikeReport? = SpikeReport.fromText(store.loadSpike())

    fun clearNotice() { _notice.value = null }

    // ---------------- ciclo de vida ----------------

    private fun enqueueControl(peer: String, env: MatchEnvelope) {
        outbox.trySend(peer to env)
        txWakeup.trySend(Unit)
    }

    private fun enqueueLiveTurn(peer: String, env: MatchEnvelope) {
        liveTurnOutbox.trySend(peer to env)
        txWakeup.trySend(Unit)
    }

    private fun enqueueLiveState(peer: String, env: MatchEnvelope) {
        latestLiveState.set(peer to env)
        txWakeup.trySend(Unit)
    }

    fun start() {
        stopJob?.cancel()
        stopJob = null
        if (jobs.any { it.isActive }) return
        lifeEpoch++
        while (outbox.tryReceive().isSuccess) { /* descartar sobres de sesión anterior */ }
        while (liveTurnOutbox.tryReceive().isSuccess) { /* descartar giros previos */ }
        latestLiveState.set(null)
        while (txWakeup.tryReceive().isSuccess) { /* limpiar señal previa */ }
        jobs = listOf(
            scope.launch { transport.incoming.collect { m -> runCatching { onInbound(m) } } },
            scope.launch {
                val seqBySession = HashMap<String, Long>(4)
                // La secuencia se asigna aquí, en el único punto de salida y en orden de envío real;
                // así el receptor ve una numeración estrictamente creciente por sesión. Los PING/PONG
                // conservan su propio contador porque los consume el diagnóstico de latencia.
                suspend fun transmit(pair: Pair<String, MatchEnvelope>) {
                    val (peer, rawEnv) = pair
                    val envToSend = if (rawEnv.type == MatchType.PING || rawEnv.type == MatchType.PONG) {
                        rawEnv
                    } else {
                        if (seqBySession.size > 16) seqBySession.clear()
                        val nextSeq = seqBySession[rawEnv.sessionId] ?: 0L
                        seqBySession[rawEnv.sessionId] = nextSeq + 1L
                        rawEnv.copy(sequence = nextSeq)
                    }
                    runCatching { transport.send(peer, envToSend) }
                }
                while (isActive) {
                    var sentAny = false
                    while (true) {
                        val turn = liveTurnOutbox.tryReceive().getOrNull() ?: break
                        transmit(turn)
                        sentAny = true
                    }
                    val ctrl = outbox.tryReceive().getOrNull()
                    if (ctrl != null) {
                        transmit(ctrl)
                        sentAny = true
                        continue
                    }
                    val stateSnap = latestLiveState.getAndSet(null)
                    if (stateSnap != null) {
                        transmit(stateSnap)
                        sentAny = true
                        continue
                    }
                    if (!sentAny) {
                        txWakeup.receive()
                    }
                }
            },
            scope.launch {
                while (isActive) {
                    val stepDelay = lock.withLock {
                        if (machine?.phase == MatchPhase.COUNTDOWN) COUNTDOWN_TICK_MS else TICK_MS
                    }
                    delay(stepDelay)
                    lock.withLock {
                        machine?.let { run(it, it.tick(monoMs())); publish(it) }
                        resendFinalLiveStateLocked()
                    }
                }
            }
        )
    }

    /** Cierra la pantalla: cancela lo pendiente y avisa al rival si había un duelo en marcha. */
    fun stop() {
        val epoch = lifeEpoch
        setRealtimeBoost(null)
        stopJob?.cancel()
        stopJob = scope.launch {
            lock.withLock { machine?.let { m -> if (!m.isClosed) run(m, m.leave(monoMs())); finalizeIfNeeded(m) } }
            // Da un instante a que salga el aviso de salida antes de cortar el envío.
            delay(300)
            if (epoch != lifeEpoch) return@launch
            jobs.forEach { it.cancel() }
            jobs = emptyList()
            while (outbox.tryReceive().isSuccess) {}
            while (liveTurnOutbox.tryReceive().isSuccess) {}
            latestLiveState.set(null)
            while (txWakeup.tryReceive().isSuccess) {}
            lock.withLock {
                if (epoch == lifeEpoch) {
                    machine = null
                    _session.value = null
                }
            }
        }
    }

    private fun setRealtimeBoost(peerId: String?) {
        if (peerId == realtimeBoostPeer) return
        if (peerId == null) {
            realtimeBoostPeer = null
            transport.setRealtimeMode(null, false)
        } else {
            realtimeBoostPeer = peerId
            transport.setRealtimeMode(peerId, true)
        }
    }

    // ---------------- acciones del jugador ----------------

    fun invite(
        peer: NearbyPeer,
        challenge: Challenge,
        liveCompetitive: Boolean = false,
        snakeCollision: Boolean = true
    ) {
        scope.launch {
            val me = meProvider() ?: return@launch
            transport.ensurePeerLink(peer.userId)
            lock.withLock {
                if (machine?.let { !it.isClosed } == true) return@withLock
                val tieneCanal = peer.viaBluetooth || peer.viaWifi ||
                    transport.activeChannelsFor(peer.userId).isNotEmpty() ||
                    transport.linkedPeers.value > 0
                if (!tieneCanal) {
                    _notice.value = "Aún no hay enlace con ${peer.displayName} por Bluetooth o Wi‑Fi."
                    return@withLock
                }
                _liveSnapshots.value = null
                lastLiveStateSentAt = 0L
                lastImportantLiveStateSentAt = 0L
                lastLiveSnapshot = null
                lastFinalLiveResendAt = 0L
                val m = MatchMachine.host(
                    sessionId = newId().take(32),
                    me = me,
                    peer = peer.userId,
                    peerName = peer.displayName,
                    challenge = challenge,
                    myName = MatchText.cleanName(nameProvider()),
                    now = monoMs(),
                    liveCompetitive = liveCompetitive,
                    snakeCollision = snakeCollision
                )
                machine = m; finalized = false
                run(m, m.beginEffects()); publish(m)
            }
        }
    }

    /** El invitado envía el mismo paso al reintentar; un giro vencido nunca pasa a otra casilla. */
    fun sendLiveTurn(sessionId: String, turn: ScheduledCompetitiveTurn) {
        scope.launch {
            val me = meProvider() ?: return@launch
            lock.withLock {
                val m = machine ?: return@withLock
                if (m.sessionId != sessionId || !m.liveCompetitive ||
                    m.role != MatchRole.GUEST || m.phase != MatchPhase.PLAYING
                ) return@withLock
                val env = MatchEnvelope(
                    MATCH_PROTOCOL_VERSION, MATCH_GAME_ID, m.sessionId, me,
                    "t" + newId().take(30), 0L, wallMs(),
                    MatchType.LIVE_TURN, LiveTurnCodec.encode(turn)
                )
                enqueueLiveTurn(m.peer, env)
            }
        }
    }

    /** Difunde la instantánea autoritativa con cadencia adaptada al transporte activo (Wi-Fi vs BLE). */
    fun broadcastLiveState(sessionId: String, snapshot: LiveCompetitiveSnapshot, important: Boolean = false) {
        scope.launch {
            val me = meProvider() ?: return@launch
            lock.withLock {
                val m = machine ?: return@withLock
                if (m.sessionId != sessionId || !m.liveCompetitive || m.role != MatchRole.HOST) return@withLock
                if (m.phase != MatchPhase.PLAYING && m.phase != MatchPhase.COUNTDOWN && m.phase != MatchPhase.WAITING_PEER) return@withLock
                val now = monoMs()
                val normalGap = if (liveTiming(m.peer) == LiveMatchTiming.WIFI) {
                    LIVE_STATE_WIFI_MIN_GAP_MS
                } else {
                    LIVE_STATE_BLE_MIN_GAP_MS
                }
                val previous = lastLiveSnapshot
                if (previous != null && (snapshot.elapsedMs < previous.elapsedMs ||
                        previous.timing == LiveMatchTiming.BLUETOOTH && snapshot.timing != previous.timing ||
                        previous.status != CompetitiveStatus.Running && snapshot.status == CompetitiveStatus.Running)
                ) return@withLock
                val isFinal = snapshot.status != CompetitiveStatus.Running
                val timingChanged = previous != null && previous.timing != snapshot.timing
                // Un final nunca se descarta por el acelerador: es el único paquete que detiene la
                // partida del invitado y ya no habrá otro intento desde el bucle de captura.
                if (isFinal || timingChanged) {
                    lastImportantLiveStateSentAt = now
                } else if (important) {
                    if (now - lastImportantLiveStateSentAt < LIVE_IMPORTANT_MIN_GAP_MS) {
                        return@withLock
                    }
                    lastImportantLiveStateSentAt = now
                } else {
                    if (now - lastLiveStateSentAt < normalGap) return@withLock
                }
                lastLiveStateSentAt = now
                val payload = snapshot.encode()
                if (payload.length > MatchLimits.MAX_RESULT_PAYLOAD) return@withLock
                lastLiveSnapshot = snapshot
                if (isFinal) lastFinalLiveResendAt = now
                val env = MatchEnvelope(
                    MATCH_PROTOCOL_VERSION, MATCH_GAME_ID, m.sessionId, me,
                    "s" + newId().take(30), 0L, wallMs(),
                    MatchType.LIVE_STATE, payload
                )
                enqueueLiveState(m.peer, env)
            }
        }
    }

    /**
     * El anfitrión repite la instantánea final mientras espera el resultado del invitado. Un único
     * paquete final podía perderse en el enlace y dejar al invitado «jugando» para siempre.
     */
    private fun resendFinalLiveStateLocked() {
        val m = machine ?: return
        if (!m.liveCompetitive || m.role != MatchRole.HOST) return
        if (m.phase != MatchPhase.WAITING_PEER && m.phase != MatchPhase.FINISHED) return
        val snap = lastLiveSnapshot ?: return
        if (snap.status == CompetitiveStatus.Running) return
        val now = monoMs()
        if (now - lastFinalLiveResendAt < FINAL_LIVE_RESEND_GAP_MS) return
        val me = meProvider() ?: return
        lastFinalLiveResendAt = now
        val env = MatchEnvelope(
            MATCH_PROTOCOL_VERSION, MATCH_GAME_ID, m.sessionId, me,
            "s" + newId().take(30), 0L, wallMs(),
            MatchType.LIVE_STATE, snap.encode()
        )
        enqueueLiveState(m.peer, env)
    }

    /** Finaliza una partida competitiva en vivo (Host o Guest). */
    fun liveMatchFinished(sessionId: String, wonByMe: Boolean, myBites: Int, peerBites: Int, elapsedMs: Long) {
        scope.launch {
            lock.withLock {
                val m = machine ?: return@withLock
                if (m.sessionId != sessionId) return@withLock
                run(m, m.liveFinished(wonByMe, myBites, peerBites, elapsedMs, monoMs()))
                publish(m)
            }
        }
    }

    fun accept() = act { m, now -> m.accept(now) }
    fun decline() = act { m, now -> m.decline(now) }
    fun ready() = act { m, now -> m.ready(now) }

    /** Salir del duelo (en cualquier momento). Después, [dismiss] quita la pantalla del duelo. */
    fun leave() = act { m, now -> m.leave(now) }

    fun dismiss() {
        scope.launch {
            lock.withLock {
                machine?.let { m -> if (!m.isClosed) run(m, m.leave(monoMs())); finalizeIfNeeded(m) }
                machine = null; _session.value = null
            }
        }
    }

    /** Llamar UNA vez cuando la partida del duelo termina (viene de la pantalla de juego). */
    fun playerFinished(score: Int, inputs: List<TurnInput>) {
        scope.launch {
            val m = lock.withLock { machine } ?: return@launch
            val level = runCatching { resolver.resolve(m.challenge.mapNo, m.challenge.mode) }.getOrNull() ?: return@launch
            val res = ChallengeResult(m.challenge, level.version, MatchText.cleanName(nameProvider()).ifBlank { "Jugador" }, score, inputs)
            val verdict = withContext(workDispatcher) { verifyChallengeResult(res, level) } as? Verdict.Valid ?: return@launch
            val packet = runCatching { ChallengePacket.encode(res) }.getOrNull() ?: return@launch
            lock.withLock {
                if (machine !== m) return@withLock
                run(m, m.iFinished(verdict.outcome, packet, Ids.of(packet), monoMs())); publish(m)
            }
        }
    }

    private fun act(f: (MatchMachine, Long) -> List<MatchEffect>) {
        scope.launch { lock.withLock { machine?.let { m -> run(m, f(m, monoMs())); publish(m) } } }
    }

    // ---------------- spike de transporte ----------------

    /** Mide el transporte real contra [peer] (que debe tener abierta esta pantalla). */
    fun runSpike(peer: NearbyPeer) {
        scope.launch {
            val me = meProvider() ?: return@launch
            if (_spike.value is SpikeState.Running || machine?.let { !it.isClosed } == true) return@launch
            if (transport.linkedPeers.value <= 0) {
                _notice.value = "No hay teléfonos conectados por Bluetooth o Wi‑Fi ahora mismo."
                return@launch
            }
            _spike.value = SpikeState.Running(0, SpikeThresholds().pings)
            val report = TransportSpike(transport, me, newId = newId, nowMs = monoMs, wallMs = wallMs)
                .run(peer.userId) { s, t -> _spike.value = SpikeState.Running(s, t) }
            runCatching { store.saveSpike(report.toText()) }
            _spike.value = SpikeState.Done(report)
        }
    }

    fun closeSpike() { _spike.value = SpikeState.Idle }

    // ---------------- entrada de la malla ----------------

    private suspend fun onInbound(m: InboundMatch) {
        val me = meProvider() ?: return
        val e = m.envelope
        if (!m.signed || !mismoId(e.senderPeerId, m.authenticatedPeerId) || mismoId(m.authenticatedPeerId, me)) return
        when (e.type) {
            MatchType.PING -> answerPing(e, me)
            MatchType.PONG -> Unit // los consume TransportSpike
            MatchType.LOBBY_INVITE -> onInvite(e, me)
            MatchType.LIVE_TURN -> {
                val turn = LiveTurnCodec.parseTurn(e.payload) ?: return
                lock.withLock {
                    if (machine?.acceptsLiveTurnEnvelope(e) == true) _liveTurns.tryEmit(turn)
                }
            }
            MatchType.LIVE_STATE -> {
                val snap = LiveCompetitiveSnapshot.parse(e.payload) ?: return
                lock.withLock {
                    val mach = machine
                    if (mach != null && mach.acceptsLiveEnvelope(e)) {
                        val prevPhase = mach.phase
                        run(mach, mach.onEnvelope(e, monoMs()))
                        // Nunca retroceder a un tablero más viejo ni volver de un final a
                        // «jugando»: un paquete duplicado o reordenado (relay/BLE) no debe
                        // devolver las serpientes al pasado.
                        val prev = _liveSnapshots.value
                        val prevFinal = prev != null && (
                            prev.status == CompetitiveStatus.WonPlayer || prev.status == CompetitiveStatus.WonRival
                            )
                        val snapFinal = snap.status == CompetitiveStatus.WonPlayer || snap.status == CompetitiveStatus.WonRival
                        val stale = prev != null && (
                            (prevFinal && !snapFinal) ||
                                snap.elapsedMs < prev.elapsedMs ||
                                prev.timing == LiveMatchTiming.BLUETOOTH && snap.timing != prev.timing
                            )
                        if (!stale) _liveSnapshots.value = snap
                        if (mach.phase != prevPhase) publish(mach)
                    }
                }
            }
            else -> lock.withLock { machine?.let { run(it, it.onEnvelope(e, monoMs())); publish(it) } }
        }
    }

    private fun mismoId(a: String, b: String): Boolean {
        if (a == b) return true
        fun n(s: String) = s.trim().lowercase().replace("-", "").removePrefix("invitadolocal")
        return n(a).isNotEmpty() && n(a) == n(b)
    }

    private fun MatchMachine.senderMatchesPeer(senderPeerId: String): Boolean = mismoId(senderPeerId, peer)

    private fun answerPing(e: MatchEnvelope, me: String) {
        val now = monoMs()
        val prev = lastPongAt[e.senderPeerId]
        if (prev != null && now - prev < PONG_MIN_GAP_MS) return // freno anti-abuso
        lastPongAt[e.senderPeerId] = now
        if (lastPongAt.size > 32) lastPongAt.keys.take(16).forEach { lastPongAt.remove(it) }
        val pong = MatchEnvelope(MATCH_PROTOCOL_VERSION, MATCH_GAME_ID, e.sessionId, me, "q" + newId().take(30), pongSeq++, wallMs(), MatchType.PONG, e.payload)
        enqueueControl(e.senderPeerId, pong)
    }

    private suspend fun onInvite(e: MatchEnvelope, me: String) {
        val cfg = LobbyConfig.parse(e.payload) ?: return
        // No se compara `sentAt` con el reloj local: en dos teléfonos con minutos de desfase una
        // invitación legítima se descartaba como vieja o «del futuro». La caducidad real la marca
        // quien invita (deja de repetir la baliza) y aquí se deduplica por sesión.
        lock.withLock {
            val activa = machine?.takeUnless { it.isClosed }?.sessionId
            when (admisionRetos.evaluar(e.sessionId, e.senderPeerId, activa)) {
                AdmisionRetosMichi.Decision.IGNORAR -> return@withLock
                AdmisionRetosMichi.Decision.RESPONDER_OCUPADO -> {
                    enqueueControl(e.senderPeerId, reply(e.sessionId, me, MatchType.PLAYER_LEFT, LeftReason.BUSY.wire))
                    return@withLock
                }
                AdmisionRetosMichi.Decision.PREPARAR_INVITACION -> Unit
            }
            if (cfg.liveCompetitive && !cfg.scheduledTurns) {
                _notice.value = "Tu amigo necesita actualizar Aréte para jugar en vivo."
                enqueueControl(e.senderPeerId, reply(e.sessionId, me, MatchType.PLAYER_LEFT, LeftReason.ERROR.wire))
                admisionRetos.registrarCierre(e.sessionId)
                return@withLock
            }
            val known = cfg.challenge.rules == RULES_VERSION &&
                runCatching { resolver.resolve(cfg.challenge.mapNo, cfg.challenge.mode) }.getOrNull() != null
            if (!known) {
                enqueueControl(e.senderPeerId, reply(e.sessionId, me, MatchType.PLAYER_LEFT, LeftReason.ERROR.wire))
                admisionRetos.registrarCierre(e.sessionId)
                return@withLock
            }
            _liveSnapshots.value = null
            lastLiveStateSentAt = 0L
            lastImportantLiveStateSentAt = 0L
            lastLiveSnapshot = null
            lastFinalLiveResendAt = 0L
            val g = MatchMachine.guest(e, cfg, me, MatchText.cleanName(nameProvider()), monoMs())
            machine = g; finalized = false
            publish(g)
        }
    }

    private fun reply(session: String, me: String, type: MatchType, payload: String) =
        MatchEnvelope(MATCH_PROTOCOL_VERSION, MATCH_GAME_ID, session, me, "r" + newId().take(30), 0L, wallMs(), type, payload)

    // ---------------- efectos ----------------

    private fun run(m: MatchMachine, effects: List<MatchEffect>) {
        val me = meProvider() ?: return
        for (f in effects) when (f) {
            is MatchEffect.Send -> {
                val env = MatchEnvelope(MATCH_PROTOCOL_VERSION, MATCH_GAME_ID, m.sessionId, me, "m" + newId().take(30), 0L, wallMs(), f.type, f.payload)
                if (MatchCodec.validEnvelope(env) && MatchCodec.validPayload(env.type, env.payload)) enqueueControl(m.peer, env)
            }
            is MatchEffect.VerifyPeerResult -> verifyPeer(m, f.packet)
            is MatchEffect.StartPlay -> Unit // la pantalla arranca la partida al ver phase == PLAYING
            is MatchEffect.Closed -> admisionRetos.registrarCierre(m.sessionId)
        }
    }

    /** Re-simula el resultado del rival fuera del hilo principal. Nunca se acepta lo declarado. */
    private fun verifyPeer(m: MatchMachine, packet: String) {
        scope.launch {
            val id = Ids.of(packet)
            val verdict = withContext(workDispatcher) {
                when (val o = ChallengeImporter.import(packet, resolver)) {
                    is ImportOutcome.Verified -> PeerVerdict.Ok(o.result, o.outcome, packet, id)
                    is ImportOutcome.Invalid -> PeerVerdict.Rejected("invalid:" + o.reason.name, id)
                    else -> PeerVerdict.Rejected("unreadable", id)
                }
            }
            lock.withLock {
                if (machine !== m) return@withLock
                run(m, m.peerResultVerified(verdict, monoMs())); publish(m)
            }
        }
    }

    private fun publish(m: MatchMachine) {
        _session.value = m.view(monoMs())
        if (m.liveCompetitive && (m.phase == MatchPhase.COUNTDOWN || m.phase == MatchPhase.PLAYING)) {
            setRealtimeBoost(m.peer)
        } else if (m.phase == MatchPhase.FINISHED || m.phase == MatchPhase.CLOSED) {
            setRealtimeBoost(null)
        }
        if (m.phase == MatchPhase.FINISHED || m.phase == MatchPhase.CLOSED) finalizeIfNeeded(m)
    }

    /** Guarda UNA vez el historial y los resultados (idempotente por sesión). Solo si yo jugué hasta el final. */
    private fun finalizeIfNeeded(m: MatchMachine) {
        if (finalized) return
        val v = m.view(monoMs())
        val mine = v.myRun ?: return
        if (v.phase != MatchPhase.FINISHED && v.phase != MatchPhase.CLOSED) return
        finalized = true
        val outcome = when (v.verdict) {
            MatchVerdict.WON -> MatchOutcome.WON
            MatchVerdict.LOST -> MatchOutcome.LOST
            MatchVerdict.TIE -> MatchOutcome.TIE
            MatchVerdict.PEER_INVALID -> MatchOutcome.PEER_INVALID
            MatchVerdict.PENDING -> MatchOutcome.NO_RESULT
        }
        val day = utcDay(wallMs())
        runCatching {
            val rec = MatchRecord(
                id = v.sessionId, atDay = day, peerId = v.peerId, peerName = MatchText.cleanName(v.peerName),
                mapNo = v.challenge.mapNo, mode = if (v.liveCompetitive) 'C' else v.challenge.mode,
                myScore = mine.outcome.score, peerScore = v.peerRun?.outcome?.score, outcome = outcome
            )
            val next = _ledger.value.add(rec)
            _ledger.value = next
            store.saveMatches(next)
        }
        if (!v.liveCompetitive) {
            runCatching {
                // Mi resultado queda como reto enviado (se puede compartir por texto/QR aunque el rival no llegara)
                // y, si el rival terminó, el suyo como recibido para jugar contra su sombra.
                var libro = store.loadChallenges()
                if (ChallengeBook.canStore(mine.packet)) libro = libro.add(ChallengeRole.SENT, mine.packet, mine.outcome.score, day)
                v.peerRun?.let { if (ChallengeBook.canStore(it.packet)) libro = libro.add(ChallengeRole.RECEIVED, it.packet, mine.outcome.score, day) }
                store.saveChallenges(libro)
            }
        }
    }

    private companion object {
        const val TICK_MS = 500L
        const val COUNTDOWN_TICK_MS = 50L
        const val PONG_MIN_GAP_MS = 100L
        const val LIVE_STATE_WIFI_MIN_GAP_MS = 45L
        const val LIVE_STATE_BLE_MIN_GAP_MS = 130L
        const val LIVE_IMPORTANT_MIN_GAP_MS = 35L
        const val FINAL_LIVE_RESEND_GAP_MS = 500L
    }
}
