package com.renea.arete_social.feature.ahorcado.match

import com.renea.arete_social.feature.ahorcado.content.Entrada
import com.renea.arete_social.feature.ahorcado.core.EstadoCoop
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.ReglasCoop
import com.renea.arete_social.feature.ahorcado.core.aplicarCoop
import com.renea.arete_social.feature.ahorcado.core.empiezaAnfitrion
import com.renea.arete_social.feature.ahorcado.core.normalizar
import com.renea.arete_social.feature.ahorcado.core.terminarPorTiempoCoop
import com.renea.arete_social.feature.ahorcado.core.valida

/** Tiempos de espera y reintentos del cooperativo cercano (misma referencia que [DueloTimings]). */
object CoopTimings {
    const val INVITE_TTL_MS = DueloTimings.INVITE_TTL_MS
    const val LOBBY_TTL_MS = DueloTimings.LOBBY_TTL_MS
    const val BEACON_MS = DueloTimings.BEACON_MS
    const val GO_BEACON_MS = DueloTimings.GO_BEACON_MS
    const val COUNTDOWN_MS = DueloTimings.COUNTDOWN_MS
    const val INVITE_MAX_AGE_MS = DueloTimings.INVITE_MAX_AGE_MS

    /** Cada cuánto se reenvía una jugada sin confirmar (`ACK`). */
    const val JUG_BEACON_MS = 1_000L

    /** Si el compañero no confirma nuestra jugada en este plazo, se cierra por sin respuesta. */
    const val ACK_TIMEOUT_MS = 20_000L

    /** Margen sobre el turno del compañero (20 s + 15 s) antes de darlo por desconectado. */
    const val PEER_TURN_GRACE_MS = 15_000L

    /** Reenvío y espera de acuse al cerrar por tiempo total agotado. */
    const val FIN_BEACON_MS = 1_000L
    const val FIN_TIMEOUT_MS = 15_000L
}

enum class FaseCoop { INVITANDO, INVITADO, SALA, CUENTA_ATRAS, JUGANDO, TERMINADO, CERRADO }

sealed interface EfectoCoop {
    data class Enviar(val tipo: AhType, val payload: String) : EfectoCoop
    data object Empezar : EfectoCoop
    data class Cerrado(val motivo: MotivoCierre) : EfectoCoop
}

/** Foto inmutable del cooperativo para pintar la pantalla. */
data class VistaCoop(
    val sessionId: String,
    val rol: RolDuelo,
    val fase: FaseCoop,
    val me: String,
    val peerId: String,
    val peerName: String,
    val config: CoopConfig,
    val entrada: Entrada,
    val reglas: ReglasCoop,
    val yoListo: Boolean,
    val rivalListo: Boolean,
    val puedeEmpezar: Boolean,
    val cuentaAtrasMs: Long,
    val estado: EstadoCoop,
    val turnoActual: Int,
    val soyTurno: Boolean,
    val erroresMios: Int,
    val erroresRival: Int,
    val yoEliminado: Boolean,
    val rivalEliminado: Boolean,
    val restanteTurnoMs: Long,
    val restanteTotalMs: Long,
    val aviso: String,
    val motivoCierre: MotivoCierre?
)

/**
 * Máquina de estados del cooperativo cercano (Fase 6). Determinista y sin E/S:
 *
 *  - Tablero compartido con turnos alternados y quién empieza derivado de la semilla (`empiezaAnfitrion`).
 *  - Cada jugada viaja con su número de turno y se confirma con `ACK`; solo se aplica si coincide con el
 *    turno esperado y la envía quien tiene el turno.
 *  - Cada teléfono controla el tiempo de SU propio turno (`tiempoTurnoMs` = 20 s): al vencer, envía `T`.
 *    El otro teléfono nunca lo genera por su cuenta, para evitar divergencias.
 *  - Si un jugador agota sus 4 errores pierde sus turnos y el compañero juega los siguientes.
 *  - Si el compañero no confirma ni responde dentro de los márgenes de [CoopTimings], o manda una jugada
 *    inválida, la partida se cierra con el motivo correspondiente.
 *  - El anfitrión controla el tiempo total y lo comunica con `FIN`.
 */
class CoopMachine private constructor(
    val sessionId: String,
    val rol: RolDuelo,
    val me: String,
    val peer: String,
    private var peerName: String,
    val config: CoopConfig,
    val entrada: Entrada,
    val reglas: ReglasCoop,
    private val myName: String,
    startPhase: FaseCoop,
    now: Long
) {
    private class JugPendiente(val wire: CoopJugadaWire, val creadaEn: Long, var ultimoEnvioEn: Long)

    var fase: FaseCoop = startPhase
        private set
    var motivoCierre: MotivoCierre? = null
        private set

    private val anfitrionId = if (rol == RolDuelo.ANFITRION) me else peer
    private val invitadoId = if (rol == RolDuelo.ANFITRION) peer else me
    var estado: EstadoCoop = EstadoCoop.nuevo(entrada.texto, anfitrionId, invitadoId, empiezaAnfitrion(config.seed))
        private set

    var turnoEsperado: Int = 0
        private set

    private var phaseSince = now
    private var lastPeerSeq = -1L
    private var yoListo = false
    private var rivalListo = false
    private var cuentaAtrasMs = 0
    private var cuentaAtrasDesde = 0L
    private var lastBeaconAt = now
    private var ultimoGoAt = -1L

    private var partidaDesde = 0L
    private var turnoDesde = 0L
    private var terminadoEn = 0L
    private var aviso = ""

    private val sinAck = ArrayList<JugPendiente>()
    private var finPendienteTurno: Int? = null
    private var lastFinSentAt = 0L
    private var finConfirmado = false

    val cerrado: Boolean get() = fase == FaseCoop.CERRADO

    fun efectosIniciales(): List<EfectoCoop> =
        if (rol == RolDuelo.ANFITRION) listOf(EfectoCoop.Enviar(AhType.INV, config.encode())) else emptyList()

    // ---------------- acciones del jugador ----------------

    fun aceptar(now: Long): List<EfectoCoop> {
        if (rol != RolDuelo.INVITADO || fase != FaseCoop.INVITADO) return emptyList()
        entrar(FaseCoop.SALA, now)
        return listOf(EfectoCoop.Enviar(AhType.ACC, AhText.cleanName(myName)))
    }

    fun rechazar(now: Long): List<EfectoCoop> {
        if (rol != RolDuelo.INVITADO || fase != FaseCoop.INVITADO) return emptyList()
        return cerrar(MotivoCierre.RECHAZADO_POR_MI, now, EfectoCoop.Enviar(AhType.LEFT, MotivoSalida.RECHAZO.wire))
    }

    fun listo(now: Long): List<EfectoCoop> {
        if (fase != FaseCoop.SALA || yoListo) return emptyList()
        return when (rol) {
            RolDuelo.INVITADO -> {
                yoListo = true
                lastBeaconAt = now
                listOf(EfectoCoop.Enviar(AhType.RDY, AhText.cleanName(myName)))
            }
            RolDuelo.ANFITRION -> if (rivalListo) empezarCuentaAtras(now) else emptyList()
        }
    }

    fun salir(now: Long): List<EfectoCoop> {
        if (fase == FaseCoop.CERRADO) return emptyList()
        val avisar = fase != FaseCoop.TERMINADO
        val extra = if (avisar) arrayOf<EfectoCoop>(EfectoCoop.Enviar(AhType.LEFT, MotivoSalida.CANCELADO.wire)) else emptyArray()
        return cerrar(MotivoCierre.CANCELADO_POR_MI, now, *extra)
    }

    /** Aplica una jugada local (letra o palabra completa) si es mi turno y es válida. */
    fun jugar(j: Jugada, now: Long): List<EfectoCoop> {
        if (fase != FaseCoop.JUGANDO || estado.turnoDe != me) return emptyList()
        if (j is Jugada.TiempoAgotado || !valida(estado.base, j)) return emptyList()
        if (turnoEsperado >= AhLimits.MAX_COOP_TURNOS) return emptyList()
        return ejecutarTurnoLocal(j, now)
    }

    // ---------------- mensajes del par ----------------

    private fun mismoId(a: String, b: String): Boolean {
        if (a == b) return true
        fun n(s: String) = s.trim().lowercase().replace("-", "").removePrefix("invitadolocal")
        return n(a).isNotEmpty() && n(a) == n(b)
    }

    fun alRecibir(env: AhEnvelope, now: Long): List<EfectoCoop> {
        if (fase == FaseCoop.CERRADO) return emptyList()
        if (env.sessionId != sessionId || !mismoId(env.senderPeerId, peer)) return emptyList()
        if (env.sequence <= lastPeerSeq) return emptyList()
        lastPeerSeq = env.sequence
        return when (env.type) {
            AhType.LEFT -> alSalirCompanero(MotivoSalida.fromWire(env.payload) ?: MotivoSalida.ERROR, now)
            AhType.ACC -> alAceptar(env.payload, now)
            AhType.RDY -> alEstarListo(env.payload, now)
            AhType.GO -> alEmpezar(env.payload, now)
            AhType.JUG -> alJugada(env.payload, now)
            AhType.ACK -> alAck(env.payload)
            AhType.FIN -> alFin(env.payload, now)
            AhType.INV, AhType.RES, AhType.END -> emptyList()
        }
    }

    private fun alSalirCompanero(motivo: MotivoSalida, now: Long): List<EfectoCoop> {
        if (fase == FaseCoop.TERMINADO) {
            // Ya terminó la partida: el compañero cerró la pantalla, así que dejamos de reenviar balizas.
            sinAck.clear()
            finConfirmado = true
            return emptyList()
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

    private fun alAceptar(nombre: String, now: Long): List<EfectoCoop> {
        if (rol != RolDuelo.ANFITRION) return emptyList()
        if (nombre.isNotBlank()) peerName = nombre
        if (fase == FaseCoop.INVITANDO) entrar(FaseCoop.SALA, now)
        return repetirGoSiHaceFalta(now)
    }

    private fun alEstarListo(nombre: String, now: Long): List<EfectoCoop> {
        if (rol != RolDuelo.ANFITRION) return emptyList()
        if (nombre.isNotBlank()) peerName = nombre
        if (fase == FaseCoop.INVITANDO) entrar(FaseCoop.SALA, now)
        if (fase == FaseCoop.SALA) rivalListo = true
        return repetirGoSiHaceFalta(now)
    }

    private fun repetirGoSiHaceFalta(now: Long): List<EfectoCoop> {
        val empezo = fase == FaseCoop.CUENTA_ATRAS || fase == FaseCoop.JUGANDO || fase == FaseCoop.TERMINADO
        if (rol != RolDuelo.ANFITRION || !empezo || now - ultimoGoAt < CoopTimings.GO_BEACON_MS) return emptyList()
        ultimoGoAt = now
        return listOf(EfectoCoop.Enviar(AhType.GO, AhGameStart(config.seed, cuentaAtrasMs).encode()))
    }

    private fun alEmpezar(payload: String, now: Long): List<EfectoCoop> {
        if (rol != RolDuelo.INVITADO || fase != FaseCoop.SALA) return emptyList()
        val go = AhGameStart.parse(payload) ?: return emptyList()
        if (go.seed != config.seed) {
            return cerrar(MotivoCierre.PROTOCOLO, now, EfectoCoop.Enviar(AhType.LEFT, MotivoSalida.ERROR.wire))
        }
        cuentaAtrasMs = go.countdownMs
        cuentaAtrasDesde = now
        entrar(FaseCoop.CUENTA_ATRAS, now)
        return emptyList()
    }

    private fun alJugada(payload: String, now: Long): List<EfectoCoop> {
        val wire = CoopJugadaWire.parse(payload) ?: return emptyList()
        if (fase == FaseCoop.TERMINADO) {
            return if (wire.turno < turnoEsperado) {
                listOf(EfectoCoop.Enviar(AhType.ACK, CoopAckWire(wire.turno).encode()))
            } else {
                emptyList()
            }
        }
        if (fase != FaseCoop.JUGANDO) return emptyList()
        return when {
            wire.turno == turnoEsperado && estado.turnoDe == peer -> {
                if (!valida(estado.base, wire.jugada)) {
                    cerrar(
                        MotivoCierre.JUGADA_INVALIDA,
                        now,
                        EfectoCoop.Enviar(AhType.LEFT, MotivoSalida.JUGADA_INVALIDA.wire)
                    )
                } else {
                    val antes = estado
                    val despues = aplicarCoop(antes, reglas, wire.jugada)
                    estado = despues
                    turnoEsperado++
                    turnoDesde = now
                    aviso = textoAviso(peerName.ifBlank { "Compañero" }, antes, despues, wire.jugada)
                    if (despues.fin != null) {
                        terminadoEn = now
                        entrar(FaseCoop.TERMINADO, now)
                    }
                    listOf(EfectoCoop.Enviar(AhType.ACK, CoopAckWire(wire.turno).encode()))
                }
            }
            wire.turno == turnoEsperado && estado.turnoDe != peer ->
                cerrar(
                    MotivoCierre.JUGADA_INVALIDA,
                    now,
                    EfectoCoop.Enviar(AhType.LEFT, MotivoSalida.JUGADA_INVALIDA.wire)
                )
            wire.turno < turnoEsperado ->
                listOf(EfectoCoop.Enviar(AhType.ACK, CoopAckWire(wire.turno).encode()))
            else -> emptyList() // adelantado: llegará la repetición cuando se confirme el anterior
        }
    }

    private fun alAck(payload: String): List<EfectoCoop> {
        val ack = CoopAckWire.parse(payload) ?: return emptyList()
        sinAck.removeAll { it.wire.turno == ack.turno }
        return emptyList()
    }

    private fun alFin(payload: String, now: Long): List<EfectoCoop> {
        val fin = CoopFinWire.parse(payload) ?: return emptyList()
        return when (fin.motivo) {
            CoopFinMotivo.TIEMPO -> {
                if (rol != RolDuelo.INVITADO) return emptyList()
                if (fase == FaseCoop.JUGANDO) {
                    estado = terminarPorTiempoCoop(estado)
                    sinAck.clear()
                    aviso = "Se acabó el tiempo."
                    terminadoEn = now
                    entrar(FaseCoop.TERMINADO, now)
                }
                if (fase == FaseCoop.JUGANDO || fase == FaseCoop.TERMINADO) {
                    listOf(EfectoCoop.Enviar(AhType.FIN, CoopFinWire(CoopFinMotivo.ACK, fin.turno).encode()))
                } else {
                    emptyList()
                }
            }
            CoopFinMotivo.ACK -> {
                if (rol == RolDuelo.ANFITRION && finPendienteTurno == fin.turno) finConfirmado = true
                emptyList()
            }
        }
    }

    // ---------------- tiempo ----------------

    fun tick(now: Long): List<EfectoCoop> {
        val transcurrido = now - phaseSince
        return when (fase) {
            FaseCoop.INVITANDO -> when {
                transcurrido > CoopTimings.INVITE_TTL_MS ->
                    cerrar(MotivoCierre.SIN_RESPUESTA, now, EfectoCoop.Enviar(AhType.LEFT, MotivoSalida.TIEMPO.wire))
                now - lastBeaconAt >= CoopTimings.BEACON_MS -> {
                    lastBeaconAt = now
                    listOf(EfectoCoop.Enviar(AhType.INV, config.encode()))
                }
                else -> emptyList()
            }
            FaseCoop.INVITADO ->
                if (transcurrido > CoopTimings.INVITE_TTL_MS) cerrar(MotivoCierre.SIN_RESPUESTA, now) else emptyList()
            FaseCoop.SALA -> when {
                transcurrido > CoopTimings.LOBBY_TTL_MS ->
                    cerrar(MotivoCierre.SIN_RESPUESTA, now, EfectoCoop.Enviar(AhType.LEFT, MotivoSalida.TIEMPO.wire))
                rol == RolDuelo.INVITADO && now - lastBeaconAt >= CoopTimings.BEACON_MS -> {
                    lastBeaconAt = now
                    listOf(EfectoCoop.Enviar(if (yoListo) AhType.RDY else AhType.ACC, AhText.cleanName(myName)))
                }
                else -> emptyList()
            }
            FaseCoop.CUENTA_ATRAS -> when {
                now - cuentaAtrasDesde >= cuentaAtrasMs -> {
                    partidaDesde = now
                    turnoDesde = now
                    entrar(FaseCoop.JUGANDO, now)
                    listOf(EfectoCoop.Empezar)
                }
                rol == RolDuelo.ANFITRION && now - ultimoGoAt >= CoopTimings.GO_BEACON_MS -> {
                    ultimoGoAt = now
                    listOf(EfectoCoop.Enviar(AhType.GO, AhGameStart(config.seed, cuentaAtrasMs).encode()))
                }
                else -> emptyList()
            }
            FaseCoop.JUGANDO -> tickJugando(now)
            FaseCoop.TERMINADO -> tickTerminado(now)
            FaseCoop.CERRADO -> emptyList()
        }
    }

    private fun tickJugando(now: Long): List<EfectoCoop> {
        if (rol == RolDuelo.ANFITRION && now - partidaDesde >= reglas.tiempoTotalMs) {
            estado = terminarPorTiempoCoop(estado)
            sinAck.clear()
            val turnoFin = turnoEsperado.coerceAtMost(AhLimits.MAX_COOP_TURNOS)
            finPendienteTurno = turnoFin
            lastFinSentAt = now
            aviso = "Se acabó el tiempo."
            terminadoEn = now
            entrar(FaseCoop.TERMINADO, now)
            return listOf(EfectoCoop.Enviar(AhType.FIN, CoopFinWire(CoopFinMotivo.TIEMPO, turnoFin).encode()))
        }

        if (sinAck.isNotEmpty() && now - sinAck.first().creadaEn > CoopTimings.ACK_TIMEOUT_MS) {
            return cerrar(MotivoCierre.SIN_RESPUESTA, now, EfectoCoop.Enviar(AhType.LEFT, MotivoSalida.TIEMPO.wire))
        }

        val out = ArrayList<EfectoCoop>()
        if (estado.turnoDe == me && now - turnoDesde >= reglas.tiempoTurnoMs) {
            if (turnoEsperado >= AhLimits.MAX_COOP_TURNOS) {
                return cerrar(MotivoCierre.PROTOCOLO, now, EfectoCoop.Enviar(AhType.LEFT, MotivoSalida.ERROR.wire))
            }
            out += ejecutarTurnoLocal(Jugada.TiempoAgotado, now)
        } else if (estado.turnoDe == peer && now - turnoDesde > reglas.tiempoTurnoMs + CoopTimings.PEER_TURN_GRACE_MS) {
            return cerrar(MotivoCierre.SIN_RESPUESTA, now, EfectoCoop.Enviar(AhType.LEFT, MotivoSalida.TIEMPO.wire))
        }

        for (p in sinAck) {
            if (now - p.ultimoEnvioEn >= CoopTimings.JUG_BEACON_MS) {
                p.ultimoEnvioEn = now
                out += EfectoCoop.Enviar(AhType.JUG, p.wire.encode())
            }
        }
        return out
    }

    private fun tickTerminado(now: Long): List<EfectoCoop> {
        val out = ArrayList<EfectoCoop>()
        if (sinAck.isNotEmpty()) {
            if (now - sinAck.first().creadaEn > CoopTimings.ACK_TIMEOUT_MS) {
                sinAck.clear()
            } else {
                for (p in sinAck) {
                    if (now - p.ultimoEnvioEn >= CoopTimings.JUG_BEACON_MS) {
                        p.ultimoEnvioEn = now
                        out += EfectoCoop.Enviar(AhType.JUG, p.wire.encode())
                    }
                }
            }
        }
        val turnoFin = finPendienteTurno
        if (turnoFin != null && !finConfirmado) {
            if (now - terminadoEn > CoopTimings.FIN_TIMEOUT_MS) {
                finConfirmado = true
            } else if (now - lastFinSentAt >= CoopTimings.FIN_BEACON_MS) {
                lastFinSentAt = now
                out += EfectoCoop.Enviar(AhType.FIN, CoopFinWire(CoopFinMotivo.TIEMPO, turnoFin).encode())
            }
        }
        return out
    }

    // ---------------- internos ----------------

    private fun ejecutarTurnoLocal(j: Jugada, now: Long): List<EfectoCoop> {
        val antes = estado
        val despues = aplicarCoop(antes, reglas, j)
        val wire = CoopJugadaWire(turnoEsperado, j)
        sinAck += JugPendiente(wire, creadaEn = now, ultimoEnvioEn = now)
        turnoEsperado++
        turnoDesde = now
        estado = despues
        aviso = textoAviso("Tú", antes, despues, j)
        if (despues.fin != null) {
            terminadoEn = now
            entrar(FaseCoop.TERMINADO, now)
        }
        return listOf(EfectoCoop.Enviar(AhType.JUG, wire.encode()))
    }

    private fun textoAviso(quien: String, antes: EstadoCoop, despues: EstadoCoop, j: Jugada): String {
        val fallo = despues.base.errores > antes.base.errores
        return when (j) {
            is Jugada.Letra -> "$quien jugó la ${normalizar(j.c)}: ${if (fallo) "no está." else "sí está."}"
            is Jugada.Completa -> if (fallo) "$quien probó la frase y falló." else "¡$quien completó la frase!"
            Jugada.TiempoAgotado -> "$quien agotó el tiempo del turno."
        }
    }

    private fun empezarCuentaAtras(now: Long): List<EfectoCoop> {
        yoListo = true
        cuentaAtrasMs = CoopTimings.COUNTDOWN_MS
        cuentaAtrasDesde = now
        lastBeaconAt = now
        ultimoGoAt = now
        entrar(FaseCoop.CUENTA_ATRAS, now)
        return listOf(EfectoCoop.Enviar(AhType.GO, AhGameStart(config.seed, cuentaAtrasMs).encode()))
    }

    private fun entrar(f: FaseCoop, now: Long) {
        fase = f
        phaseSince = now
    }

    private fun cerrar(porque: MotivoCierre, now: Long, vararg extra: EfectoCoop): List<EfectoCoop> {
        fase = FaseCoop.CERRADO
        motivoCierre = porque
        phaseSince = now
        sinAck.clear()
        return extra.toList() + EfectoCoop.Cerrado(porque)
    }

    fun vista(now: Long): VistaCoop {
        val cd = if (fase == FaseCoop.CUENTA_ATRAS) (cuentaAtrasMs - (now - cuentaAtrasDesde)).coerceAtLeast(0L) else 0L
        val errYo = estado.errores.getValue(me)
        val errRival = estado.errores.getValue(peer)
        val restTurno = when (fase) {
            FaseCoop.JUGANDO -> (reglas.tiempoTurnoMs - (now - turnoDesde)).coerceAtLeast(0L)
            else -> 0L
        }
        val restTotal = when (fase) {
            FaseCoop.JUGANDO -> (reglas.tiempoTotalMs - (now - partidaDesde)).coerceAtLeast(0L)
            FaseCoop.TERMINADO -> (reglas.tiempoTotalMs - (terminadoEn - partidaDesde)).coerceAtLeast(0L)
            else -> reglas.tiempoTotalMs
        }
        return VistaCoop(
            sessionId = sessionId,
            rol = rol,
            fase = fase,
            me = me,
            peerId = peer,
            peerName = peerName.ifBlank { "Compañero" },
            config = config,
            entrada = entrada,
            reglas = reglas,
            yoListo = yoListo,
            rivalListo = rivalListo,
            puedeEmpezar = rol == RolDuelo.ANFITRION && fase == FaseCoop.SALA && rivalListo && !yoListo,
            cuentaAtrasMs = cd,
            estado = estado,
            turnoActual = turnoEsperado,
            soyTurno = fase == FaseCoop.JUGANDO && estado.turnoDe == me,
            erroresMios = errYo,
            erroresRival = errRival,
            yoEliminado = errYo >= reglas.erroresPorJugador,
            rivalEliminado = errRival >= reglas.erroresPorJugador,
            restanteTurnoMs = restTurno,
            restanteTotalMs = restTotal,
            aviso = aviso,
            motivoCierre = motivoCierre
        )
    }

    companion object {
        fun anfitrion(
            sessionId: String,
            me: String,
            peer: String,
            peerName: String,
            config: CoopConfig,
            entrada: Entrada,
            reglas: ReglasCoop,
            now: Long
        ): CoopMachine = CoopMachine(
            sessionId, RolDuelo.ANFITRION, me, peer, peerName, config, entrada, reglas, config.hostName, FaseCoop.INVITANDO, now
        )

        fun invitado(
            invitacion: AhEnvelope,
            config: CoopConfig,
            entrada: Entrada,
            reglas: ReglasCoop,
            me: String,
            myName: String,
            now: Long
        ): CoopMachine = CoopMachine(
            invitacion.sessionId, RolDuelo.INVITADO, me, invitacion.senderPeerId, config.hostName,
            config, entrada, reglas, myName, FaseCoop.INVITADO, now
        )
    }
}
