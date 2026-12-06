package com.renea.arete_social.feature.ahorcado.match

import com.renea.arete_social.feature.ahorcado.content.Contenido
import com.renea.arete_social.feature.ahorcado.content.Dificultad
import com.renea.arete_social.feature.ahorcado.content.elegir
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.Resultado
import com.renea.arete_social.feature.ahorcado.core.verificar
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
 * Pega la máquina de estados con el mundo: transporte, reloj y contenido. Vive SOLO mientras la pantalla del
 * duelo está abierta ([start]/[stop]): no escucha ni responde en segundo plano, y nada empieza sin una acción
 * explícita de la persona (retar, aceptar, listo).
 *
 * Seguridad:
 *  - Solo se procesan sobres de paquetes FIRMADOS cuyo remitente autenticado por la malla coincide con el
 *    `senderPeerId` del sobre. Sin firma o con otro remitente: se descarta.
 *  - El resultado del rival jamás se cree: lo re-simula la máquina contra la misma entrada.
 *  - Una invitación vieja (`sentAt`) o de una sesión ya cerrada no se puede «resucitar» con balizas tardías.
 *  - Antes de aceptar una invitación se compara la versión del contenido: si difiere, se rechaza con motivo.
 *  - Un duelo no da recompensa a Michi: no toca nada de la mascota (este archivo no sabe que existe).
 *
 * @param reglas las reglas del duelo; las dos partes deben usar las mismas (si no, el resultado del rival no
 *   se podrá reproducir y se rechazará).
 */
class DueloCoordinator(
    private val transport: AhorcadoTransport,
    private val meProvider: () -> String?,
    private val nameProvider: () -> String,
    private val contenidoProvider: () -> Contenido?,
    private val reglas: Reglas,
    private val scope: CoroutineScope,
    private val wallMs: () -> Long = { System.currentTimeMillis() },
    private val monoMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val newId: () -> String = { UUID.randomUUID().toString().replace("-", "") },
    private val semillaProvider: () -> Long = { Random.nextLong() },
    private val tickMs: Long = TICK_MS
) {
    private val lock = Mutex()
    private var machine: DueloMachine? = null
    private var seq = 0L
    private val recentSessions = LinkedHashSet<String>()
    private val lastBusyReplyAt = HashMap<String, Long>()
    private var replySeq = 0L
    private val outbox = Channel<Pair<String, AhEnvelope>>(Channel.UNLIMITED)
    private var jobs: List<Job> = emptyList()
    private var stopJob: Job? = null
    private var lifeEpoch = 0L

    private val _session = MutableStateFlow<VistaDuelo?>(null)
    val session: StateFlow<VistaDuelo?> = _session.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)

    /** Aviso corto para la pantalla (p. ej. «no hay teléfonos conectados»). */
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

    /** Cierra la pantalla: cancela lo pendiente y avisa al rival si había un duelo en marcha. */
    fun stop() {
        val epoch = lifeEpoch
        stopJob?.cancel()
        stopJob = scope.launch {
            lock.withLock { machine?.let { m -> if (!m.cerrado) run(m, m.salir(monoMs())) } }
            // Da un instante a que salga el aviso de salida antes de cortar el envío.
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

    /** Reta a [peer]. La palabra sale de la bolsa de [dificultad] con una semilla nueva que viaja en la invitación. */
    fun retar(peer: AhorcadoPeer, dificultad: Dificultad) {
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
                    _notice.value = "No se pudieron cargar las palabras. Actualiza la app e inténtalo de nuevo."
                    return@withLock
                }
                val semilla = semillaProvider() and 0xFFFFFFFFL
                val config = DueloConfig(semilla, dificultad.bolsa, contenido.version(dificultad.bolsa), AhText.cleanName(nameProvider()))
                val entrada = elegir(semilla, lista)
                val m = DueloMachine.anfitrion(newId().take(32), me, peer.userId, peer.displayName, config, entrada, reglas, monoMs())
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

    /** Salir del duelo (en cualquier momento). Después, [cerrarPantalla] quita la pantalla del duelo. */
    fun salir() = actuar { m, now -> m.salir(now) }

    fun cerrarPantalla() {
        scope.launch {
            lock.withLock {
                machine?.let { m -> if (!m.cerrado) run(m, m.salir(monoMs())) }
                machine = null
                _session.value = null
            }
        }
    }

    /**
     * Llamar UNA vez cuando mi partida del duelo termina (viene de la pantalla de juego). Antes de enviar se
     * comprueba con mi propio motor que las jugadas reproducen el resultado: si no (no debería pasar), se sale.
     */
    fun jugadorTermino(resultado: Resultado, jugadas: List<Jugada>) {
        scope.launch {
            lock.withLock {
                val m = machine ?: return@withLock
                if (!verificar(m.entrada.texto, reglas, jugadas, resultado)) {
                    run(m, m.salir(monoMs()))
                } else {
                    run(m, m.yoTermine(resultado, jugadas, monoMs()))
                }
                publish(m)
            }
        }
    }

    private fun actuar(f: (DueloMachine, Long) -> List<EfectoDuelo>) {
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
        val config = DueloConfig.parse(e.payload) ?: return
        val edad = wallMs() - e.sentAt
        if (edad > DueloTimings.INVITE_MAX_AGE_MS || edad < -DueloTimings.INVITE_MAX_AGE_MS) return // quedó en una cola
        lock.withLock {
            val actual = machine
            if (actual != null && !actual.cerrado) {
                if (actual.sessionId == e.sessionId) return@withLock // baliza repetida de la invitación que ya tengo
                respuestaOcupado(e, me)
                return@withLock
            }
            if (e.sessionId in recentSessions) return@withLock // sesión ya cerrada: no se reabre

            val contenido = contenidoProvider()
            val lista = contenido?.bolsa(config.bolsa).orEmpty()
            if (contenido == null || lista.isEmpty()) {
                outbox.trySend(e.senderPeerId to responder(e.sessionId, me, AhType.LEFT, MotivoSalida.ERROR.wire))
                recordar(e.sessionId)
                return@withLock
            }
            if (contenido.version(config.bolsa) != config.version) {
                // Las palabras no son las mismas: la partida no empieza.
                outbox.trySend(e.senderPeerId to responder(e.sessionId, me, AhType.LEFT, MotivoSalida.CONTENIDO.wire))
                recordar(e.sessionId)
                _notice.value = "El otro teléfono tiene otra versión de las palabras. Actualiza la app en los dos e inténtalo de nuevo."
                return@withLock
            }
            val entrada = elegir(config.seed, lista)
            val g = DueloMachine.invitado(e, config, entrada, reglas, me, AhText.cleanName(nameProvider()), monoMs())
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

    private fun run(m: DueloMachine, efectos: List<EfectoDuelo>) {
        val me = meProvider() ?: return
        for (f in efectos) when (f) {
            is EfectoDuelo.Enviar -> {
                val env = AhEnvelope(
                    AH_PROTOCOL_VERSION, AHORCADO_GAME_ID, m.sessionId, me, "m" + newId().take(30), seq++, wallMs(), f.tipo, f.payload
                )
                if (AhCodec.validEnvelope(env) && AhCodec.validPayload(env.type, env.payload)) outbox.trySend(m.peer to env)
            }
            EfectoDuelo.Empezar -> Unit // la pantalla arranca la partida al ver fase == JUGANDO
            is EfectoDuelo.Cerrado -> recordar(m.sessionId)
        }
    }

    private fun publish(m: DueloMachine) {
        _session.value = m.vista(monoMs())
    }

    private fun recordar(sessionId: String) {
        recentSessions.add(sessionId)
        while (recentSessions.size > 20) recentSessions.remove(recentSessions.first())
    }

    companion object {
        const val TICK_MS = 500L
        private const val SALIDA_MS = 300L
        private const val OCUPADO_MIN_GAP_MS = 10_000L
    }
}
