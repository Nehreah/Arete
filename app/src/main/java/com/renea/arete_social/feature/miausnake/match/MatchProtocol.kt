package com.renea.arete_social.feature.miausnake.match

import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.Challenge
import com.renea.arete_social.feature.miausnake.core.ChallengePacket
import com.renea.arete_social.feature.miausnake.core.CompetitiveState
import com.renea.arete_social.feature.miausnake.core.CompetitiveStatus
import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.core.ScheduledCompetitiveTurn
import com.renea.arete_social.feature.miausnake.core.SnakeCompetitor

const val MATCH_PROTOCOL_VERSION = 1
const val MATCH_GAME_ID = "miausnake"

/**
 * INV, ACC, RDY y GO abren la partida. En vivo, el invitado envía LT y el anfitrión devuelve
 * el tablero (LS). El reto paralelo conserva RES. LEFT cierra y PING/PONG miden el enlace.
 */
enum class MatchType(val wire: String) {
    LOBBY_INVITE("INV"),
    LOBBY_ACCEPT("ACC"),
    LOBBY_READY("RDY"),
    GAME_START("GO"),
    CHALLENGE_RESULT("RES"),
    GAME_END("END"),
    PLAYER_LEFT("LEFT"),
    PING("PING"),
    PONG("PONG"),
    LIVE_TURN("LT"),
    LIVE_STATE("LS"),
    LIVE_RESULT("LR");

    companion object {
        fun fromWire(w: String): MatchType? = entries.firstOrNull { it.wire == w }
    }
}

/**
 * Sobre de juego. [sentAt] es solo diagnóstico y caducidad de invitaciones: NUNCA decide nada de la
 * partida (los ticks los fija el motor determinista). [senderPeerId] debe coincidir con el remitente
 * autenticado por la malla; si no, el mensaje se descarta.
 */
data class MatchEnvelope(
    val protocolVersion: Int,
    val gameId: String,
    val sessionId: String,
    val senderPeerId: String,
    val messageId: String,
    val sequence: Long,
    val sentAt: Long,
    val type: MatchType,
    val payload: String
)

enum class EnvelopeError { NOT_ENVELOPE, TOO_LONG, UNSUPPORTED_VERSION, WRONG_GAME, BAD_FIELD, UNKNOWN_TYPE, BAD_PAYLOAD }

sealed interface EnvelopeDecode {
    data class Ok(val envelope: MatchEnvelope) : EnvelopeDecode
    data class Bad(val error: EnvelopeError) : EnvelopeDecode
}

object MatchLimits {
    /** La malla rechaza contenidos de más de 16.000 caracteres; se deja margen. */
    const val MAX_ENVELOPE_CHARS = 14_000
    const val MAX_SEQUENCE = 1_000_000L
    const val MAX_PING_PAYLOAD = 4_200
    const val MAX_RESULT_PAYLOAD = 13_000
    val ID = Regex("[A-Za-z0-9:_.-]{1,64}")
    val PEER = Regex("[A-Za-z0-9:_.-]{1,132}")
    val TOKEN = Regex("[A-Za-z0-9_-]*")
}

/** Texto de jugador seguro para viajar en un payload: sin controles, ≤ 24 bytes y sin `|` ni `;`. */
object MatchText {
    fun cleanName(raw: String): String =
        ChallengePacket.sanitizeName(raw.replace('|', ' ').replace(';', ' ')).trim()
}

/** Invitación: el anfitrión fija mapa, modo, semilla y reglas en un código `MIAU1-17-M-7F3A9C`. */
data class LobbyConfig(
    val challenge: Challenge,
    val hostName: String,
    val liveCompetitive: Boolean = false,
    val snakeCollision: Boolean = true,
    val scheduledTurns: Boolean = liveCompetitive
) {
    fun encode(): String = buildString {
        append(challenge.toCode())
        append(';')
        append(MatchText.cleanName(hostName))
        if (liveCompetitive) {
            append(if (scheduledTurns) ";T" else ";C")
            append(if (snakeCollision) '1' else '0')
        }
    }

    companion object {
        fun parse(payload: String): LobbyConfig? {
            val parts = payload.split(';')
            if (parts.size !in 2..3) return null
            val c = Challenge.parse(parts[0]) ?: return null
            val name = parts[1]
            if (name != MatchText.cleanName(name)) return null
            if (parts.size == 2) return LobbyConfig(c, name)
            val flag = parts[2]
            return when (flag) {
                "T1", "T0" -> LobbyConfig(c, name, liveCompetitive = true, snakeCollision = flag[1] == '1')
                "C1", "C0" -> LobbyConfig(c, name, liveCompetitive = true, snakeCollision = flag[1] == '1', scheduledTurns = false)
                else -> null
            }
        }
    }
}

/** Giro remoto en tiempo real para duelo competitivo en el mismo tablero. */
object LiveTurnCodec {
    fun encode(turn: ScheduledCompetitiveTurn): String =
        "${turn.tick},${turn.crashes},${encode(turn.dir)}"

    fun parseTurn(payload: String): ScheduledCompetitiveTurn? {
        val parts = payload.split(',', limit = 3)
        if (parts.size != 3) return null
        val tick = parts[0].toLongOrNull()?.takeIf { it in 1..MatchLimits.MAX_SEQUENCE } ?: return null
        val crashes = parts[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
        val direction = parse(parts[2]) ?: return null
        return ScheduledCompetitiveTurn(tick, crashes, direction)
    }

    fun encode(dir: Direction): String = when (dir) {
        Direction.UP -> "U"
        Direction.DOWN -> "D"
        Direction.LEFT -> "L"
        Direction.RIGHT -> "R"
    }

    fun parse(payload: String): Direction? = when (payload) {
        "U" -> Direction.UP
        "D" -> Direction.DOWN
        "L" -> Direction.LEFT
        "R" -> Direction.RIGHT
        else -> null
    }
}

/** Instantánea compacta y libre de excepciones del tablero compartido en vivo. */
data class LiveCompetitiveSnapshot(
    val status: CompetitiveStatus,
    val elapsedMs: Long,
    val food: Cell,
    val host: SnakeCompetitor,
    val guest: SnakeCompetitor,
    val hostAccMs: Long = -1L,
    val guestAccMs: Long = -1L,
    val timing: LiveMatchTiming? = null
) {
    fun encode(): String = buildString {
        append(when (status) {
            CompetitiveStatus.Running -> 'R'
            CompetitiveStatus.Paused -> 'P'
            CompetitiveStatus.WonPlayer -> 'H'
            CompetitiveStatus.WonRival -> 'G'
        })
        append(';').append(elapsedMs.coerceAtLeast(0L))
        append(';').append(food.x).append(',').append(food.y)
        append(';').append(encodeSnake(host))
        append(';').append(encodeSnake(guest))
        if (hostAccMs >= 0L || guestAccMs >= 0L ||
            host.queue.isNotEmpty() || guest.queue.isNotEmpty() ||
            host.ticksMoved > 0L || guest.ticksMoved > 0L || timing != null
        ) {
            append(';').append(hostAccMs.coerceAtLeast(-1L))
            append(',').append(guestAccMs.coerceAtLeast(-1L))
            append(',').append(encodeQueue(host.queue))
            append(',').append(encodeQueue(guest.queue))
            append(',').append(host.ticksMoved.coerceAtLeast(0L))
            append(',').append(guest.ticksMoved.coerceAtLeast(0L))
            timing?.let { append(',').append(it.wire) }
        }
    }

    fun toState(goalBites: Int, snakeCollision: Boolean): CompetitiveState = CompetitiveState(
        player = host,
        rival = guest,
        food = food,
        goalBites = goalBites,
        snakeCollision = snakeCollision,
        elapsedMs = elapsedMs,
        rng = 0L,
        status = status
    )

    companion object {
        fun fromState(
            st: CompetitiveState,
            hostAccMs: Long = -1L,
            guestAccMs: Long = -1L,
            timing: LiveMatchTiming? = null
        ): LiveCompetitiveSnapshot = LiveCompetitiveSnapshot(
            status = st.status,
            elapsedMs = st.elapsedMs,
            food = st.food,
            host = st.player,
            guest = st.rival,
            hostAccMs = hostAccMs,
            guestAccMs = guestAccMs,
            timing = timing
        )

        private fun encodeQueue(q: List<Direction>): String = buildString(q.size) {
            for (d in q.take(2)) append(LiveTurnCodec.encode(d))
        }

        private fun parseQueue(raw: String): List<Direction>? {
            if (raw.length > 2) return null
            if (raw.isEmpty()) return emptyList()
            val out = ArrayList<Direction>(raw.length)
            for (ch in raw) {
                val d = LiveTurnCodec.parse(ch.toString()) ?: return null
                out += d
            }
            return out
        }

        private fun encodeSnake(s: SnakeCompetitor): String = buildString {
            append(s.foodEaten).append(',')
            append(s.crashes).append(',')
            append(s.invulnerableTicks).append(',')
            append(s.crashFlashTicks).append(',')
            append(s.pendingGrowth).append(',')
            append(LiveTurnCodec.encode(s.direction)).append(',')
            s.snake.forEachIndexed { idx, c ->
                if (idx > 0) append(':')
                append(c.x).append(',').append(c.y)
            }
        }

        private fun parseCell(raw: String): Cell? {
            val comma = raw.indexOf(',')
            if (comma <= 0) return null
            val x = raw.substring(0, comma).toIntOrNull() ?: return null
            val y = raw.substring(comma + 1).toIntOrNull() ?: return null
            return Cell(x, y)
        }

        private fun parseSnake(raw: String): SnakeCompetitor? {
            // format: food,crashes,invul,flash,pending,dir,x0,y0:x1,y1... -> last field contains colons
            val headParts = raw.split(',', limit = 7)
            if (headParts.size != 7) return null
            val food = headParts[0].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val crashes = headParts[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val invul = headParts[2].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val flash = headParts[3].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val pending = headParts[4].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val dir = LiveTurnCodec.parse(headParts[5]) ?: return null
            val cellsRaw = headParts[6].split(':')
            if (cellsRaw.isEmpty()) return null
            val cells = ArrayList<Cell>(cellsRaw.size)
            for (token in cellsRaw) {
                cells += parseCell(token) ?: return null
            }
            return SnakeCompetitor(
                snake = cells,
                direction = dir,
                foodEaten = food,
                pendingGrowth = pending,
                score = food * 10,
                invulnerableTicks = invul,
                crashFlashTicks = flash,
                crashes = crashes
            )
        }

        fun parse(payload: String): LiveCompetitiveSnapshot? {
            if (payload.length > MatchLimits.MAX_RESULT_PAYLOAD) return null
            val parts = payload.split(';')
            if (parts.size != 5 && parts.size != 6) return null
            val status = when (parts[0]) {
                "R" -> CompetitiveStatus.Running
                "P" -> CompetitiveStatus.Paused
                "H" -> CompetitiveStatus.WonPlayer
                "G" -> CompetitiveStatus.WonRival
                else -> return null
            }
            val elapsed = parts[1].toLongOrNull()?.takeIf { it >= 0L } ?: return null
            val food = parseCell(parts[2]) ?: return null
            val host = parseSnake(parts[3]) ?: return null
            val guest = parseSnake(parts[4]) ?: return null
            if (parts.size == 5) {
                return LiveCompetitiveSnapshot(status, elapsed, food, host, guest)
            }
            val meta = parts[5].split(',', limit = 7)
            if (meta.size != 4 && meta.size !in 6..7) return null
            val hAcc = meta[0].toLongOrNull()?.takeIf { it >= -1L } ?: return null
            val gAcc = meta[1].toLongOrNull()?.takeIf { it >= -1L } ?: return null
            val hQ = parseQueue(meta[2]) ?: return null
            val gQ = parseQueue(meta[3]) ?: return null
            val hTicks = if (meta.size >= 6) {
                meta[4].toLongOrNull()?.takeIf { it >= 0L } ?: return null
            } else 0L
            val gTicks = if (meta.size >= 6) {
                meta[5].toLongOrNull()?.takeIf { it >= 0L } ?: return null
            } else 0L
            val timing = if (meta.size == 7) {
                LiveMatchTiming.entries.firstOrNull { it.wire == meta[6] } ?: return null
            } else null
            return LiveCompetitiveSnapshot(
                status = status,
                elapsedMs = elapsed,
                food = food,
                host = host.copy(queue = hQ, ticksMoved = hTicks),
                guest = guest.copy(queue = gQ, ticksMoved = gTicks),
                hostAccMs = hAcc,
                guestAccMs = gAcc,
                timing = timing
            )
        }
    }
}

/** Resumen final de un duelo competitivo en vivo ("W;12;9;42150" = gané yo con 12 vs 9 bocados en 42.15s). */
data class LiveResultPayload(
    val wonBySender: Boolean,
    val senderBites: Int,
    val peerBites: Int,
    val elapsedMs: Long
) {
    fun encode(): String = "${if (wonBySender) "W" else "L"};$senderBites;$peerBites;${elapsedMs.coerceAtLeast(0L)}"

    companion object {
        fun parse(payload: String): LiveResultPayload? {
            val p = payload.split(';')
            if (p.size != 4) return null
            val won = when (p[0]) {
                "W" -> true
                "L" -> false
                else -> return null
            }
            val sb = p[1].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val pb = p[2].toIntOrNull()?.takeIf { it >= 0 } ?: return null
            val ms = p[3].toLongOrNull()?.takeIf { it >= 0L } ?: return null
            return LiveResultPayload(won, sb, pb, ms)
        }
    }
}

/** `GO`: semilla acordada, tick inicial (siempre 0 en esta fase) y cuenta atrás. */
data class GameStart(val seed: Long, val startTick: Int, val countdownMs: Int) {
    fun encode(): String =
        (seed and 0xFFFFFFL).toString(16).uppercase().padStart(6, '0') + ";$startTick;$countdownMs"

    companion object {
        const val MIN_COUNTDOWN_MS = 1_000
        const val MAX_COUNTDOWN_MS = 10_000
        private val SEED = Regex("[0-9A-F]{6}")

        fun parse(payload: String): GameStart? {
            val p = payload.split(';')
            if (p.size != 3 || !SEED.matches(p[0])) return null
            val tick = p[1].toIntOrNull() ?: return null
            val cd = p[2].toIntOrNull() ?: return null
            if (tick != 0 || cd !in MIN_COUNTDOWN_MS..MAX_COUNTDOWN_MS) return null
            return GameStart(p[0].toLong(16), tick, cd)
        }
    }
}

enum class LeftReason(val wire: String) {
    DECLINED("D"), CANCELLED("C"), BUSY("B"), TIMEOUT("T"), ERROR("E");

    companion object {
        fun fromWire(w: String): LeftReason? = entries.firstOrNull { it.wire == w }
    }
}

/** `END`: acuse de que recibí tu resultado (identificado por [resultId]) y qué concluí al re-simularlo. */
data class GameEnd(val resultId: String, val accepted: Boolean) {
    fun encode(): String = resultId + ";" + (if (accepted) "OK" else "BAD")

    companion object {
        private val ID = Regex("[0-9a-f]{32}")

        fun parse(payload: String): GameEnd? {
            val p = payload.split(';')
            if (p.size != 2 || !ID.matches(p[0])) return null
            return when (p[1]) {
                "OK" -> GameEnd(p[0], true)
                "BAD" -> GameEnd(p[0], false)
                else -> null
            }
        }
    }
}

/**
 * Codec de texto de una sola línea, acotado y que NUNCA lanza por datos externos:
 * `MSM1|juego|sesión|remitente|mensaje|secuencia|sentAt|TIPO|payload`.
 */
object MatchCodec {
    private const val FIELDS = 9

    fun encode(e: MatchEnvelope): String {
        require(validEnvelope(e)) { "sobre inválido" }
        return "MSM${e.protocolVersion}|${e.gameId}|${e.sessionId}|${e.senderPeerId}|${e.messageId}|" +
            "${e.sequence}|${e.sentAt}|${e.type.wire}|${e.payload}"
    }

    fun decode(text: String): EnvelopeDecode {
        if (text.length > MatchLimits.MAX_ENVELOPE_CHARS) return EnvelopeDecode.Bad(EnvelopeError.TOO_LONG)
        if (!text.startsWith("MSM")) return EnvelopeDecode.Bad(EnvelopeError.NOT_ENVELOPE)
        val p = text.split('|', limit = FIELDS)
        if (p.size != FIELDS) return EnvelopeDecode.Bad(EnvelopeError.BAD_FIELD)
        val version = p[0].removePrefix("MSM").toIntOrNull() ?: return EnvelopeDecode.Bad(EnvelopeError.NOT_ENVELOPE)
        if (version != MATCH_PROTOCOL_VERSION) return EnvelopeDecode.Bad(EnvelopeError.UNSUPPORTED_VERSION)
        if (p[1] != MATCH_GAME_ID) return EnvelopeDecode.Bad(EnvelopeError.WRONG_GAME)
        val type = MatchType.fromWire(p[7]) ?: return EnvelopeDecode.Bad(EnvelopeError.UNKNOWN_TYPE)
        val seq = p[5].toLongOrNull() ?: return EnvelopeDecode.Bad(EnvelopeError.BAD_FIELD)
        val sentAt = p[6].toLongOrNull() ?: return EnvelopeDecode.Bad(EnvelopeError.BAD_FIELD)
        val env = MatchEnvelope(version, p[1], p[2], p[3], p[4], seq, sentAt, type, p[8])
        if (!validEnvelope(env)) return EnvelopeDecode.Bad(EnvelopeError.BAD_FIELD)
        if (!validPayload(env.type, env.payload)) return EnvelopeDecode.Bad(EnvelopeError.BAD_PAYLOAD)
        return EnvelopeDecode.Ok(env)
    }

    fun validEnvelope(e: MatchEnvelope): Boolean =
        e.protocolVersion == MATCH_PROTOCOL_VERSION && e.gameId == MATCH_GAME_ID &&
            MatchLimits.ID.matches(e.sessionId) && MatchLimits.PEER.matches(e.senderPeerId) &&
            MatchLimits.ID.matches(e.messageId) && e.sequence in 0..MatchLimits.MAX_SEQUENCE && e.sentAt >= 0 &&
            e.payload.none { it == '\n' || it == '\r' }

    fun validPayload(type: MatchType, payload: String): Boolean = when (type) {
        MatchType.LOBBY_INVITE -> LobbyConfig.parse(payload) != null
        MatchType.LOBBY_ACCEPT, MatchType.LOBBY_READY -> payload == MatchText.cleanName(payload)
        MatchType.GAME_START -> GameStart.parse(payload) != null
        MatchType.CHALLENGE_RESULT -> payload.length <= MatchLimits.MAX_RESULT_PAYLOAD &&
            payload.startsWith(ChallengePacket.PREFIX) && payload.none { it == '|' || it.isWhitespace() }
        MatchType.GAME_END -> GameEnd.parse(payload) != null
        MatchType.PLAYER_LEFT -> LeftReason.fromWire(payload) != null
        MatchType.PING, MatchType.PONG ->
            payload.length <= MatchLimits.MAX_PING_PAYLOAD && MatchLimits.TOKEN.matches(payload)
        MatchType.LIVE_TURN -> LiveTurnCodec.parseTurn(payload) != null
        MatchType.LIVE_STATE -> LiveCompetitiveSnapshot.parse(payload) != null
        MatchType.LIVE_RESULT -> LiveResultPayload.parse(payload) != null
    }
}
