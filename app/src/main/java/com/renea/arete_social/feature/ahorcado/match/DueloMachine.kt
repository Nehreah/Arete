package com.renea.arete_social.feature.ahorcado.match

import com.renea.arete_social.feature.ahorcado.content.Entrada
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.Resultado
import com.renea.arete_social.feature.ahorcado.core.Veredicto
import com.renea.arete_social.feature.ahorcado.core.comparar
import com.renea.arete_social.feature.ahorcado.core.verificar

/** Tiempos de espera y reintentos del duelo (misma referencia que `MatchTimings` de Miau Snake). */
object DueloTimings {
    const val INVITE_TTL_MS = 60_000L
    const val LOBBY_TTL_MS = 180_000L
    const val BEACON_MS = 3_000L
    const val GO_BEACON_MS = 1_000L
    const val COUNTDOWN_MS = 3_000
    const val RESULT_WAIT_MS = 600_000L
    const val END_RESEND_MIN_MS = 2_000L

    /** Una invitación más vieja que esto (según el `sentAt` del anfitrión) se ignora: pudo quedar en una cola. */
    const val INVITE_MAX_AGE_MS = 120_000L
    val RESULT_BACKOFF_MS = longArrayOf(5_000L, 10_000L, 20_000L, 30_000L)
}

enum class RolDuelo { ANFITRION, INVITADO }

enum class FaseDuelo { INVITANDO, INVITADO, SALA, CUENTA_ATRAS, JUGANDO, ESPERANDO_RIVAL, TERMINADO, CERRADO }

enum class MotivoCierre {
    RECHAZADO_POR_MI, RECHAZADO_POR_RIVAL, CANCELADO_POR_MI, CANCELADO_POR_RIVAL, OCUPADO, SIN_RESPUESTA, PROTOCOLO,

    /** Los dos teléfonos tienen versiones distintas de las palabras. */
    CONTENIDO_DISTINTO,

    /** Se recibió una jugada inválida o fuera de turno en cooperativo. */
    JUGADA_INVALIDA
}

enum class VeredictoDuelo { PENDIENTE, GANO, PERDIO, EMPATE, RIVAL_INVALIDO }

/** Lo que la máquina pide al coordinador. La máquina no hace E/S ni conoce el reloj de pared. */
sealed interface EfectoDuelo {
    data class Enviar(val tipo: AhType, val payload: String) : EfectoDuelo

    /** Terminó la cuenta atrás: la pantalla arranca la partida al ver `fase == JUGANDO`. */
    data object Empezar : EfectoDuelo

    data class Cerrado(val motivo: MotivoCierre) : EfectoDuelo
}

class DueloMio(val resultado: Resultado, val jugadas: List<Jugada>, val resultId: String, val paquete: String)

class DueloRival(val resultado: Resultado, val jugadas: List<Jugada>, val resultId: String)

/** Foto inmutable para pintar la pantalla. */
data class VistaDuelo(
    val sessionId: String,
    val rol: RolDuelo,
    val fase: FaseDuelo,
    val peerId: String,
    val peerName: String,
    val config: DueloConfig,
    val entrada: Entrada,
    val reglas: Reglas,
    val yoListo: Boolean,
    val rivalListo: Boolean,
    val puedeEmpezar: Boolean,
    val cuentaAtrasMs: Long,
    val mio: DueloMio?,
    val rival: DueloRival?,
    val veredicto: VeredictoDuelo,
    val rivalSalio: Boolean,
    /** null = el rival aún no confirmó haber recibido mi resultado. */
    val rivalAceptoMio: Boolean?,
    val resultadoDemasiadoLargo: Boolean,
    val motivoCierre: MotivoCierre?
)

/**
 * Máquina de estados del duelo cercano del Ahorcado. Determinista y sin E/S: se prueba en JVM con un reloj
 * falso y una red simulada que pierde, duplica y reordena (mismo patrón que `MatchMachine` de Miau Snake).
 *
 * Reglas de diseño:
 *  - Todo mensaje es IDEMPOTENTE: repetirlo no cambia nada. La fiabilidad es por «balizas»: cada lado repite
 *    lo que el otro todavía necesita ([tick]), con un sobre NUEVO cada vez (la malla descarta ids repetidos).
 *    Las secuencias del emisor solo suben: un sobre viejo se ignora.
 *  - El anfitrión fija semilla, bolsa y versión en la invitación; el `GO` debe traer la MISMA semilla.
 *  - Cada uno juega la misma palabra por su cuenta. El resultado del rival NUNCA se cree: se comprueba su id y
 *    se re-simulan sus jugadas contra la misma entrada ([verificar]). Cualquier jugada inválida lo anula.
 *  - El ganador sale de [comparar] (resolver, menos turnos, menos errores). El reloj de pared, la latencia y
 *    el tiempo que cada uno tardó no influyen: el tiempo solo corta la partida en el propio teléfono.
 *  - No se usa en ningún sitio la hora del par para decidir nada de la partida.
 */
class DueloMachine private constructor(
    val sessionId: String,
    val rol: RolDuelo,
    val me: String,
    val peer: String,
    private var peerName: String,
    val config: DueloConfig,
    val entrada: Entrada,
    val reglas: Reglas,
    private val myName: String,
    startPhase: FaseDuelo,
    now: Long
) {
    var fase: FaseDuelo = startPhase
        private set
    var motivoCierre: MotivoCierre? = null
        private set
    private var phaseSince = now
    private var lastPeerSeq = -1L
    private var yoListo = false
    private var rivalListo = false
    private var rivalSalio = false
    private var cuentaAtrasMs = 0
    private var cuentaAtrasDesde = 0L
    private var lastBeaconAt = now
    private var ultimoGoAt = -1L
    private var mio: DueloMio? = null
    private var rival: DueloRival? = null
    private var rivalRechazado = false
    private var rivalAceptoMio: Boolean? = null
    private var demasiadoLargo = false
    private var finishedAt = 0L
    private var resBeacons = 0
    private var lastResSentAt = 0L
    private var lastEndSentAt = -1L
    private var lastEndAccepted = true
    private var lastEndResultId = ""

    val cerrado: Boolean get() = fase == FaseDuelo.CERRADO

    /** Lo que hay que enviar al empezar (solo el anfitrión: la invitación). */
    fun efectosIniciales(): List<EfectoDuelo> =
        if (rol == RolDuelo.ANFITRION) listOf(EfectoDuelo.Enviar(AhType.INV, config.encode())) else emptyList()

    // ---------------- acciones del jugador ----------------

    fun aceptar(now: Long): List<EfectoDuelo> {
        if (rol != RolDuelo.INVITADO || fase != FaseDuelo.INVITADO) return emptyList()
        entrar(FaseDuelo.SALA, now)
        return listOf(EfectoDuelo.Enviar(AhType.ACC, AhText.cleanName(myName)))
    }

    fun rechazar(now: Long): List<EfectoDuelo> {
        if (rol != RolDuelo.INVITADO || fase != FaseDuelo.INVITADO) return emptyList()
        return cerrar(MotivoCierre.RECHAZADO_POR_MI, now, EfectoDuelo.Enviar(AhType.LEFT, MotivoSalida.RECHAZO.wire))
    }

    /** Invitado: «estoy listo». Anfitrión: «empezar» (solo cuenta si el invitado ya está listo). */
    fun listo(now: Long): List<EfectoDuelo> {
        if (fase != FaseDuelo.SALA || yoListo) return emptyList()
        return when (rol) {
            RolDuelo.INVITADO -> {
                yoListo = true
                lastBeaconAt = now
                listOf(EfectoDuelo.Enviar(AhType.RDY, AhText.cleanName(myName)))
            }
            RolDuelo.ANFITRION -> if (rivalListo) empezarCuentaAtras(now) else emptyList()
        }
    }

    fun salir(now: Long): List<EfectoDuelo> {
        if (fase == FaseDuelo.CERRADO) return emptyList()
        // Terminada la partida no hay nada que cancelar: el rival solo necesita mi resultado (lo repite la baliza).
        val avisar = fase != FaseDuelo.TERMINADO
        val extra = if (avisar) arrayOf<EfectoDuelo>(EfectoDuelo.Enviar(AhType.LEFT, MotivoSalida.CANCELADO.wire)) else emptyArray()
        return cerrar(MotivoCierre.CANCELADO_POR_MI, now, *extra)
    }

    /** Mi partida terminó (ya comprobada por mi propio motor: lo hace quien aloja antes de llamar aquí). */
    fun yoTermine(resultado: Resultado, jugadas: List<Jugada>, now: Long): List<EfectoDuelo> {
        if (fase != FaseDuelo.JUGANDO && fase != FaseDuelo.CUENTA_ATRAS) return emptyList()
        if (mio != null) return emptyList()
        val out = ArrayList<EfectoDuelo>()
        if (jugadas.size > AhLimits.MAX_JUGADAS) {
            demasiadoLargo = true
            mio = DueloMio(resultado, jugadas, ResultadoCodec.idDe(sessionId, resultado, emptyList()), "")
        } else {
            val paquete = ResultadoCodec.encode(sessionId, resultado, jugadas)
            mio = DueloMio(resultado, jugadas, ResultadoCodec.idDe(sessionId, resultado, jugadas), paquete)
            lastResSentAt = now
            out += EfectoDuelo.Enviar(AhType.RES, paquete)
        }
        finishedAt = now
        fase = FaseDuelo.ESPERANDO_RIVAL
        phaseSince = now
        terminarSiListos(now)
        return out
    }

    // ---------------- mensajes del par ----------------

    private fun mismoId(a: String, b: String): Boolean {
        if (a == b) return true
        fun n(s: String) = s.trim().lowercase().replace("-", "").removePrefix("invitadolocal")
        return n(a).isNotEmpty() && n(a) == n(b)
    }

    fun alRecibir(env: AhEnvelope, now: Long): List<EfectoDuelo> {
        if (fase == FaseDuelo.CERRADO) return emptyList()
        if (env.sessionId != sessionId || !mismoId(env.senderPeerId, peer)) return emptyList()
        if (env.sequence <= lastPeerSeq) return emptyList()
        lastPeerSeq = env.sequence
        return when (env.type) {
            AhType.LEFT -> alSalirRival(MotivoSalida.fromWire(env.payload) ?: MotivoSalida.ERROR, now)
            AhType.ACC -> alAceptar(env.payload, now)
            AhType.RDY -> alEstarListo(env.payload, now)
            AhType.GO -> alEmpezar(env.payload, now)
            AhType.RES -> alResultado(env.payload, now)
            AhType.END -> alAcuse(env.payload)
            AhType.INV, AhType.JUG, AhType.ACK, AhType.FIN -> emptyList() // invitación repetida o mensajes de otro modo
        }
    }

    private fun alSalirRival(motivo: MotivoSalida, now: Long): List<EfectoDuelo> {
        val empezo = fase == FaseDuelo.JUGANDO || fase == FaseDuelo.ESPERANDO_RIVAL ||
            fase == FaseDuelo.TERMINADO || fase == FaseDuelo.CUENTA_ATRAS
        if (empezo) {
            rivalSalio = true
            return emptyList() // mi partida sigue: se resuelve cuando termine
        }
        val porque = when (motivo) {
            MotivoSalida.RECHAZO -> MotivoCierre.RECHAZADO_POR_RIVAL
            MotivoSalida.OCUPADO -> MotivoCierre.OCUPADO
            MotivoSalida.TIEMPO -> MotivoCierre.SIN_RESPUESTA
            MotivoSalida.ERROR -> MotivoCierre.PROTOCOLO
            MotivoSalida.CANCELADO -> MotivoCierre.CANCELADO_POR_RIVAL
            MotivoSalida.CONTENIDO -> MotivoCierre.CONTENIDO_DISTINTO
            MotivoSalida.JUGADA_INVALIDA -> MotivoCierre.JUGADA_INVALIDA
        }
        return cerrar(porque, now)
    }

    private fun alAceptar(nombre: String, now: Long): List<EfectoDuelo> {
        if (rol != RolDuelo.ANFITRION) return emptyList()
        if (nombre.isNotBlank()) peerName = nombre
        if (fase == FaseDuelo.INVITANDO) entrar(FaseDuelo.SALA, now)
        return repetirGoSiHaceFalta(now)
    }

    private fun alEstarListo(nombre: String, now: Long): List<EfectoDuelo> {
        if (rol != RolDuelo.ANFITRION) return emptyList()
        if (nombre.isNotBlank()) peerName = nombre
        if (fase == FaseDuelo.INVITANDO) entrar(FaseDuelo.SALA, now) // la baliza RDY implica aceptar
        if (fase == FaseDuelo.SALA) rivalListo = true // el anfitrión empieza con su botón (puedeEmpezar)
        return repetirGoSiHaceFalta(now)
    }

    /**
     * Si el invitado sigue en la sala (manda ACC o RDY) cuando yo ya empecé, es que perdió todos mis `GO`:
     * se le repite (como mucho uno por segundo). Sin esto, si se pierden los `GO` de la cuenta atrás el invitado
     * esperaría en la sala hasta caducar mientras yo juego solo. El `GO` es idempotente: quien ya empezó lo ignora.
     */
    private fun repetirGoSiHaceFalta(now: Long): List<EfectoDuelo> {
        val empezo = fase == FaseDuelo.CUENTA_ATRAS || fase == FaseDuelo.JUGANDO ||
            fase == FaseDuelo.ESPERANDO_RIVAL || fase == FaseDuelo.TERMINADO
        if (rol != RolDuelo.ANFITRION || !empezo || now - ultimoGoAt < DueloTimings.GO_BEACON_MS) return emptyList()
        ultimoGoAt = now
        return listOf(EfectoDuelo.Enviar(AhType.GO, AhGameStart(config.seed, cuentaAtrasMs).encode()))
    }

    private fun alEmpezar(payload: String, now: Long): List<EfectoDuelo> {
        if (rol != RolDuelo.INVITADO || fase != FaseDuelo.SALA) return emptyList()
        val go = AhGameStart.parse(payload) ?: return emptyList()
        // La semilla no puede cambiar después de aceptar: un GO con otra es un anfitrión roto o tramposo.
        if (go.seed != config.seed) {
            return cerrar(MotivoCierre.PROTOCOLO, now, EfectoDuelo.Enviar(AhType.LEFT, MotivoSalida.ERROR.wire))
        }
        cuentaAtrasMs = go.countdownMs
        cuentaAtrasDesde = now
        entrar(FaseDuelo.CUENTA_ATRAS, now)
        return emptyList()
    }

    private fun alResultado(payload: String, now: Long): List<EfectoDuelo> {
        val vale = fase == FaseDuelo.CUENTA_ATRAS || fase == FaseDuelo.JUGANDO ||
            fase == FaseDuelo.ESPERANDO_RIVAL || fase == FaseDuelo.TERMINADO
        if (!vale) return emptyList()
        if (rival != null || rivalRechazado) {
            // Repetición de algo ya resuelto: mi acuse se pudo perder. Se repite, como mucho cada 2 s.
            return if (lastEndSentAt >= 0 && now - lastEndSentAt >= DueloTimings.END_RESEND_MIN_MS) {
                lastEndSentAt = now
                listOf(EfectoDuelo.Enviar(AhType.END, acuse()))
            } else emptyList()
        }
        val wire = ResultadoCodec.parse(payload) ?: return emptyList()
        // Nunca se acepta lo declarado: el id debe corresponder a ESTA sesión y las jugadas deben reproducir el resultado.
        val valido = ResultadoCodec.idDe(sessionId, wire.resultado, wire.jugadas) == wire.id &&
            verificar(entrada.texto, reglas, wire.jugadas, wire.resultado)
        lastEndResultId = wire.id
        if (valido) {
            rival = DueloRival(wire.resultado, wire.jugadas, wire.id)
            lastEndAccepted = true
        } else {
            rivalRechazado = true
            lastEndAccepted = false
        }
        lastEndSentAt = now
        val out = listOf<EfectoDuelo>(EfectoDuelo.Enviar(AhType.END, acuse()))
        terminarSiListos(now)
        return out
    }

    private fun acuse(): String = AhGameEnd(lastEndResultId, lastEndAccepted).encode()

    private fun alAcuse(payload: String): List<EfectoDuelo> {
        val end = AhGameEnd.parse(payload) ?: return emptyList()
        val propio = mio ?: return emptyList()
        if (end.resultId == propio.resultId && rivalAceptoMio == null) rivalAceptoMio = end.accepted
        return emptyList()
    }

    // ---------------- tiempo ----------------

    fun tick(now: Long): List<EfectoDuelo> {
        val transcurrido = now - phaseSince
        return when (fase) {
            FaseDuelo.INVITANDO -> when {
                transcurrido > DueloTimings.INVITE_TTL_MS ->
                    cerrar(MotivoCierre.SIN_RESPUESTA, now, EfectoDuelo.Enviar(AhType.LEFT, MotivoSalida.TIEMPO.wire))
                now - lastBeaconAt >= DueloTimings.BEACON_MS -> {
                    lastBeaconAt = now
                    listOf(EfectoDuelo.Enviar(AhType.INV, config.encode()))
                }
                else -> emptyList()
            }
            FaseDuelo.INVITADO ->
                if (transcurrido > DueloTimings.INVITE_TTL_MS) cerrar(MotivoCierre.SIN_RESPUESTA, now) else emptyList()
            FaseDuelo.SALA -> when {
                transcurrido > DueloTimings.LOBBY_TTL_MS ->
                    cerrar(MotivoCierre.SIN_RESPUESTA, now, EfectoDuelo.Enviar(AhType.LEFT, MotivoSalida.TIEMPO.wire))
                rol == RolDuelo.INVITADO && now - lastBeaconAt >= DueloTimings.BEACON_MS -> {
                    lastBeaconAt = now
                    // RDY implica ACC: así una ACC perdida se recupera sola.
                    listOf(EfectoDuelo.Enviar(if (yoListo) AhType.RDY else AhType.ACC, AhText.cleanName(myName)))
                }
                else -> emptyList()
            }
            FaseDuelo.CUENTA_ATRAS -> when {
                now - cuentaAtrasDesde >= cuentaAtrasMs -> {
                    entrar(FaseDuelo.JUGANDO, now)
                    listOf(EfectoDuelo.Empezar)
                }
                rol == RolDuelo.ANFITRION && now - ultimoGoAt >= DueloTimings.GO_BEACON_MS -> {
                    ultimoGoAt = now
                    listOf(EfectoDuelo.Enviar(AhType.GO, AhGameStart(config.seed, cuentaAtrasMs).encode()))
                }
                else -> emptyList()
            }
            FaseDuelo.ESPERANDO_RIVAL, FaseDuelo.TERMINADO -> balizaResultado(now)
            else -> emptyList()
        }
    }

    /** Repite MI resultado (con espera creciente) hasta que el rival confirme que lo recibió. */
    private fun balizaResultado(now: Long): List<EfectoDuelo> {
        val propio = mio ?: return emptyList()
        if (fase == FaseDuelo.ESPERANDO_RIVAL && rivalSalio) {
            return cerrar(MotivoCierre.CANCELADO_POR_RIVAL, now) // nadie más va a mandar nada
        }
        if (now - finishedAt > DueloTimings.RESULT_WAIT_MS) {
            return if (fase == FaseDuelo.ESPERANDO_RIVAL) cerrar(MotivoCierre.SIN_RESPUESTA, now) else emptyList()
        }
        if (rivalAceptoMio != null || demasiadoLargo || rivalSalio) return emptyList()
        val espera = DueloTimings.RESULT_BACKOFF_MS[minOf(resBeacons, DueloTimings.RESULT_BACKOFF_MS.size - 1)]
        if (now - lastResSentAt < espera) return emptyList()
        resBeacons++
        lastResSentAt = now
        return listOf(EfectoDuelo.Enviar(AhType.RES, propio.paquete))
    }

    // ---------------- internos ----------------

    private fun empezarCuentaAtras(now: Long): List<EfectoDuelo> {
        yoListo = true
        cuentaAtrasMs = DueloTimings.COUNTDOWN_MS
        cuentaAtrasDesde = now
        lastBeaconAt = now
        ultimoGoAt = now
        entrar(FaseDuelo.CUENTA_ATRAS, now)
        return listOf(EfectoDuelo.Enviar(AhType.GO, AhGameStart(config.seed, cuentaAtrasMs).encode()))
    }

    private fun entrar(f: FaseDuelo, now: Long) {
        fase = f
        phaseSince = now
    }

    private fun terminarSiListos(now: Long) {
        if (mio != null && (rival != null || rivalRechazado) && fase == FaseDuelo.ESPERANDO_RIVAL) {
            entrar(FaseDuelo.TERMINADO, now)
        }
    }

    private fun cerrar(porque: MotivoCierre, now: Long, vararg extra: EfectoDuelo): List<EfectoDuelo> {
        fase = FaseDuelo.CERRADO
        motivoCierre = porque
        phaseSince = now
        return extra.toList() + EfectoDuelo.Cerrado(porque)
    }

    fun veredicto(): VeredictoDuelo {
        val propio = mio ?: return VeredictoDuelo.PENDIENTE
        if (rivalRechazado) return VeredictoDuelo.RIVAL_INVALIDO
        val suyo = rival ?: return VeredictoDuelo.PENDIENTE
        return when (comparar(propio.resultado, suyo.resultado)) {
            Veredicto.GANO -> VeredictoDuelo.GANO
            Veredicto.PERDIO -> VeredictoDuelo.PERDIO
            Veredicto.EMPATE -> VeredictoDuelo.EMPATE
        }
    }

    fun vista(now: Long): VistaDuelo = VistaDuelo(
        sessionId = sessionId, rol = rol, fase = fase, peerId = peer, peerName = peerName.ifBlank { "Rival" },
        config = config, entrada = entrada, reglas = reglas, yoListo = yoListo, rivalListo = rivalListo,
        puedeEmpezar = rol == RolDuelo.ANFITRION && fase == FaseDuelo.SALA && rivalListo,
        cuentaAtrasMs = if (fase == FaseDuelo.CUENTA_ATRAS) maxOf(0L, cuentaAtrasMs - (now - cuentaAtrasDesde)) else 0L,
        mio = mio, rival = rival, veredicto = veredicto(), rivalSalio = rivalSalio,
        rivalAceptoMio = rivalAceptoMio, resultadoDemasiadoLargo = demasiadoLargo, motivoCierre = motivoCierre
    )

    companion object {
        /** [config].hostName es mi nombre. [entrada] es la elegida con la semilla de la invitación. */
        fun anfitrion(
            sessionId: String, me: String, peer: String, peerName: String,
            config: DueloConfig, entrada: Entrada, reglas: Reglas, now: Long
        ) = DueloMachine(
            sessionId, RolDuelo.ANFITRION, me, peer, peerName, config, entrada, reglas,
            config.hostName, FaseDuelo.INVITANDO, now
        )

        /** [invitacion] ya validada por el coordinador (sesión nueva, remitente autenticado, contenido igual, no caducada). */
        fun invitado(
            invitacion: AhEnvelope, config: DueloConfig, entrada: Entrada, reglas: Reglas,
            me: String, myName: String, now: Long
        ): DueloMachine = DueloMachine(
            invitacion.sessionId, RolDuelo.INVITADO, me, invitacion.senderPeerId, config.hostName, config, entrada, reglas,
            myName, FaseDuelo.INVITADO, now
        ).also { it.lastPeerSeq = invitacion.sequence }
    }
}
