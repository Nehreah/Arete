package com.renea.arete_social.feature.ahorcado.match

import com.renea.arete_social.feature.ahorcado.content.Contenido
import com.renea.arete_social.feature.ahorcado.content.DificultadCoop
import com.renea.arete_social.feature.ahorcado.content.elegir
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.ReglasCoop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import kotlin.random.Random

/**
 * Une [CoopMachine] con el transporte, el reloj y el contenido. Solo escucha mientras [CoopHub] está
 * abierto ([start]/[stop]). Comprueba firma, remitente autenticado y versión de contenido igual que
 * [DueloCoordinator], y nunca abre ni recompensa sesiones de Michi.
 */
class CoopCoordinator(
    private val transport: AhorcadoTransport,
    private val meProvider: () -> String?,
    private val nameProvider: () -> String,
    private val contenidoProvider: () -> Contenido?,
    private val reglasPorBolsa: (com.renea.arete_social.feature.ahorcado.content.Bolsa) -> ReglasCoop,
    private val scope: CoroutineScope,
    private val wallMs: () -> Long = { System.currentTimeMillis() },
    private val monoMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val newId: () -> String = { UUID.randomUUID().toString().replace("-", "") },
    private val semillaProvider: () -> Long = { Random.nextLong() },
    private val tickMs: Long = TICK_MS
) {
    private val lock = Mutex()
    private var machine: CoopMachine? = null
    private var seq = 0L
    private val recentSessions = LinkedHashSet<String>()
    private val lastBusyReplyAt = HashMap<String, Long>()
    private var replySeq = 0L
    private val outbox = Channel<Pair<String, AhEnvelope>>(Channel.UNLIMITED)
    private var jobs: List<Job> = emptyList()
    private var stopJob: Job? = null
    private var lifeEpoch = 0L

    private val _session = MutableStateFlow<VistaCoop?>(null)
    val session: StateFlow<VistaCoop?> = _session.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    val linkedPeers: StateFlow<Int> get() = transport.linkedPeers

    fun clearNotice() {
        _notice.value = null
    }

    // ---------------- ciclo de vida ----------------

    fun start() {
        stopJob?.cancel()
        stopJob = null
        if (jobs.any { it.isActive }) return
        lifeEpoch++
        while (outbox.tryReceive().isSuccess) { /* descartar sobres de sesión anterior */ }
        jobs = listOf(
            scope.launch { transport.incoming.collect { m -> runCatching { alEntrar(m) } } },
            scope.launch { for ((peer, env) in outbox) runCatching { transport.send(peer, env) } },
            scope.launch {
                while (isActive) {
                    delay(tickMs)
                    lock.withLock { machine?.let { run(it, it.tick(monoMs())); publish(it) } }
                }
            }
        )
    }

    fun stop() {
        val epoch = lifeEpoch
        stopJob?.cancel()
        stopJob = scope.launch {
            lock.withLock { machine?.let { m -> if (!m.cerrado) run(m, m.salir(monoMs())) } }
            delay(SALIDA_MS)
            if (epoch != lifeEpoch) return@launch
            jobs.forEach { it.cancel() }
            jobs = emptyList()
            while (outbox.tryReceive().isSuccess) {}
            lock.withLock {
                if (epoch == lifeEpoch) {
                    machine = null
                    _session.value = null
                }
            }
        }
    }

    // ---------------- acciones del jugador ----------------

    fun invitar(peer: AhorcadoPeer, dificultad: DificultadCoop) {
        scope.launch {
            val me = meProvider() ?: return@launch
            lock.withLock {
                if (machine?.let { !it.cerrado } == true) return@withLock
                if (transport.linkedPeers.value <= 0) {
                    _notice.value = "No hay teléfonos conectados por Bluetooth o Wi‑Fi ahora mismo."
                    return@withLock
                }
                val contenido = contenidoProvider()
                val lista = contenido?.bolsa(dificultad.bolsa).orEmpty()
                if (contenido == null || lista.isEmpty()) {
                    _notice.value = "No se pudieron cargar las frases. Actualiza la app e inténtalo de nuevo."
                    return@withLock
                }
                val reglas = runCatching { reglasPorBolsa(dificultad.bolsa) }.getOrNull() ?: return@withLock
                val semilla = semillaProvider() and 0xFFFFFFFFL
                val config = CoopConfig(semilla, dificultad.bolsa, contenido.version(dificultad.bolsa), AhText.cleanName(nameProvider()))
                val entrada = elegir(semilla, lista)
                val m = CoopMachine.anfitrion(newId().take(32), me, peer.userId, peer.displayName, config, entrada, reglas, monoMs())
                machine = m
                seq = 0
                run(m, m.efectosIniciales())
                publish(m)
            }
        }
    }

    fun aceptar() = actuar { m, now -> m.aceptar(now) }
    fun rechazar() = actuar { m, now -> m.rechazar(now) }
    fun listo() = actuar { m, now -> m.listo(now) }
    fun salir() = actuar { m, now -> m.salir(now) }

    fun jugarLetra(c: Char) = actuar { m, now -> m.jugar(Jugada.Letra(c), now) }
    fun jugarCompleta(texto: String) = actuar { m, now -> m.jugar(Jugada.Completa(texto), now) }

    fun cerrarPantalla() {
        scope.launch {
            lock.withLock {
                machine?.let { m -> if (!m.cerrado) run(m, m.salir(monoMs())) }
                machine = null
                _session.value = null
            }
        }
    }

    private fun actuar(f: (CoopMachine, Long) -> List<EfectoCoop>) {
        scope.launch { lock.withLock { machine?.let { m -> run(m, f(m, monoMs())); publish(m) } } }
    }

    // ---------------- entrada de la malla ----------------

    private fun mismoId(a: String, b: String): Boolean {
        if (a == b) return true
        fun n(s: String) = s.trim().lowercase().replace("-", "").removePrefix("invitadolocal")
        return n(a).isNotEmpty() && n(a) == n(b)
    }

    private suspend fun alEntrar(m: AhInbound) {
        val me = meProvider() ?: return
        val e = m.envelope
        if (!m.signed || e.senderPeerId != m.authenticatedPeerId || mismoId(m.authenticatedPeerId, me)) return
        when (e.type) {
            AhType.INV -> alInvitar(e, me)
            else -> lock.withLock { machine?.let { run(it, it.alRecibir(e, monoMs())); publish(it) } }
        }
    }

    private suspend fun alInvitar(e: AhEnvelope, me: String) {
        val config = CoopConfig.parse(e.payload) ?: return
        val edad = wallMs() - e.sentAt
        if (edad > CoopTimings.INVITE_MAX_AGE_MS || edad < -CoopTimings.INVITE_MAX_AGE_MS) return
        lock.withLock {
            val actual = machine
            if (actual != null && !actual.cerrado) {
                if (actual.sessionId == e.sessionId) return@withLock
                respuestaOcupado(e, me)
                return@withLock
            }
            if (e.sessionId in recentSessions) return@withLock

            val contenido = contenidoProvider()
            val lista = contenido?.bolsa(config.bolsa).orEmpty()
            val reglas = runCatching { reglasPorBolsa(config.bolsa) }.getOrNull()
            if (contenido == null || lista.isEmpty() || reglas == null) {
                outbox.trySend(e.senderPeerId to responder(e.sessionId, me, AhType.LEFT, MotivoSalida.ERROR.wire))
                recordar(e.sessionId)
                return@withLock
            }
            if (contenido.version(config.bolsa) != config.version) {
                outbox.trySend(e.senderPeerId to responder(e.sessionId, me, AhType.LEFT, MotivoSalida.CONTENIDO.wire))
                recordar(e.sessionId)
                _notice.value = "El otro teléfono tiene otra versión de las frases. Actualiza la app en los dos e inténtalo de nuevo."
                return@withLock
            }
            val entrada = elegir(config.seed, lista)
            val g = CoopMachine.invitado(e, config, entrada, reglas, me, AhText.cleanName(nameProvider()), monoMs())
            machine = g
            seq = 0
            publish(g)
        }
    }

    private fun respuestaOcupado(e: AhEnvelope, me: String) {
        val ahora = monoMs()
        val previo = lastBusyReplyAt[e.senderPeerId]
        if (previo != null && ahora - previo < OCUPADO_MIN_GAP_MS) return
        lastBusyReplyAt[e.senderPeerId] = ahora
        if (lastBusyReplyAt.size > 32) lastBusyReplyAt.keys.take(16).forEach { lastBusyReplyAt.remove(it) }
        outbox.trySend(e.senderPeerId to responder(e.sessionId, me, AhType.LEFT, MotivoSalida.OCUPADO.wire))
    }

    private fun responder(session: String, me: String, tipo: AhType, payload: String) =
        AhEnvelope(AH_PROTOCOL_VERSION, AHORCADO_GAME_ID, session, me, "r" + newId().take(30), replySeq++, wallMs(), tipo, payload)

    // ---------------- efectos ----------------

    private fun run(m: CoopMachine, efectos: List<EfectoCoop>) {
        val me = meProvider() ?: return
        for (f in efectos) when (f) {
            is EfectoCoop.Enviar -> {
                val env = AhEnvelope(
                    AH_PROTOCOL_VERSION, AHORCADO_GAME_ID, m.sessionId, me, "m" + newId().take(30), seq++, wallMs(), f.tipo, f.payload
                )
                if (AhCodec.validEnvelope(env) && AhCodec.validPayload(env.type, env.payload)) outbox.trySend(m.peer to env)
            }
            EfectoCoop.Empezar -> Unit
            is EfectoCoop.Cerrado -> recordar(m.sessionId)
        }
    }

    private fun publish(m: CoopMachine) {
        _session.value = m.vista(monoMs())
    }

    private fun recordar(sessionId: String) {
        recentSessions.add(sessionId)
        while (recentSessions.size > 20) recentSessions.remove(recentSessions.first())
    }

    companion object {
        const val TICK_MS = 250L
        private const val SALIDA_MS = 300L
        private const val OCUPADO_MIN_GAP_MS = 10_000L
    }
}
