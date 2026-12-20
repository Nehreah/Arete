package com.renea.arete_social.feature.ahorcado.match

import com.renea.arete_social.feature.ahorcado.content.Bolsa
import com.renea.arete_social.feature.ahorcado.content.Dificultad
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Resultado
import com.renea.arete_social.feature.ahorcado.core.esLetra
import com.renea.arete_social.feature.ahorcado.core.normalizar
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras
import java.security.MessageDigest

const val AH_PROTOCOL_VERSION = 1
const val AHORCADO_GAME_ID = "ahorcado"

/**
 * Tipos de mensaje del duelo (Fase 5) y del cooperativo (Fase 6).
 *
 * Duelo: INV → ACC → RDY → GO → RES → END.
 * Cooperativo: INV → ACC → RDY → GO → JUG / ACK (por turno) → FIN (opcional si vence el tiempo total).
 * LEFT cierra en cualquier punto.
 */
enum class AhType(val wire: String) {
    INV("INV"),
    ACC("ACC"),
    RDY("RDY"),
    GO("GO"),
    RES("RES"),
    END("END"),
    LEFT("LEFT"),
    JUG("JUG"),
    ACK("ACK"),
    FIN("FIN");

    companion object {
        fun fromWire(w: String): AhType? = entries.firstOrNull { it.wire == w }
    }
}

/**
 * Sobre de juego. [sentAt] es solo diagnóstico y caducidad de invitaciones: NUNCA decide nada de la
 * partida. [senderPeerId] debe coincidir con el remitente autenticado por la malla; si no, se descarta.
 */
data class AhEnvelope(
    val protocolVersion: Int,
    val gameId: String,
    val sessionId: String,
    val senderPeerId: String,
    val messageId: String,
    val sequence: Long,
    val sentAt: Long,
    val type: AhType,
    val payload: String
)

enum class AhEnvelopeError { NOT_ENVELOPE, TOO_LONG, UNSUPPORTED_VERSION, WRONG_GAME, BAD_FIELD, UNKNOWN_TYPE, BAD_PAYLOAD }

sealed interface AhDecode {
    data class Ok(val envelope: AhEnvelope) : AhDecode
    data class Bad(val error: AhEnvelopeError) : AhDecode
}

/** Topes propios del Ahorcado: sus mensajes son de decenas a pocos cientos de caracteres. */
object AhLimits {
    /** La malla rechaza contenidos de más de 16.000 caracteres; el duelo nunca se acerca a eso. */
    const val MAX_ENVELOPE_CHARS = 2_000
    const val MAX_RESULT_PAYLOAD = 1_500
    const val MAX_SEQUENCE = 1_000_000L

    /**
     * Jugadas de un duelo honrado: como mucho 27 letras distintas más 7 intentos de palabra completa
     * (6 fallidos y 1 acertado). Se deja margen.
     */
    const val MAX_JUGADAS = 40

    /** Largo máximo (en letras) de un intento de palabra completa. */
    const val MAX_LARGO_COMPLETA = 80

    /** Tope de turnos en cooperativo (27 letras + errores + tiempos agotados). */
    const val MAX_COOP_TURNOS = 200

    val ID = Regex("[A-Za-z0-9:_.-]{1,64}")
    val PEER = Regex("[A-Za-z0-9:_.-]{1,132}")
    val ID_RESULTADO = Regex("[0-9a-f]{32}")
}

/** Alfabeto de la red para las letras: A-Z y `~` en lugar de la Ñ. */
internal object AlfabetoRed {
    const val ENIE_WIRE = '~'

    fun aWire(c: Char): Char {
        val n = normalizar(c)
        require(n.esLetra()) { "letra no jugable" }
        return if (n == 'Ñ') ENIE_WIRE else n
    }

    fun esWire(c: Char): Boolean = c in 'A'..'Z' || c == ENIE_WIRE

    fun deWire(c: Char): Char = if (c == ENIE_WIRE) 'Ñ' else c
}

/** Texto de jugador seguro para viajar en un payload: sin controles, ≤ 24 caracteres y sin `|` ni `;`. */
object AhText {
    const val MAX_NOMBRE = 24

    /** Idempotente: `cleanName(cleanName(x)) == cleanName(x)`. Nunca deja una mitad de par sustituto. */
    fun cleanName(raw: String): String {
        val sinRaros = raw.map { c -> if (c.isISOControl() || c == '|' || c == ';') ' ' else c }.joinToString("")
        var t = sinRaros.trim().take(MAX_NOMBRE)
        if (t.isNotEmpty() && t.last().isHighSurrogate()) t = t.dropLast(1)
        return t.trim()
    }
}

private fun hex8(seed: Long): String = (seed and 0xFFFFFFFFL).toString(16).uppercase().padStart(8, '0')

/**
 * Invitación: el anfitrión fija semilla, bolsa y versión del contenido. Formato
 * `7F3A9C01;P1;1a2b3c4d;Nombre`. Solo valen las bolsas del duelo (las que ofrece [Dificultad]).
 */
data class DueloConfig(val seed: Long, val bolsa: Bolsa, val version: String, val hostName: String) {
    init {
        require(seed in 0..0xFFFFFFFFL) { "la semilla viaja en 32 bits" }
        require(VERSION.matches(version)) { "versión de contenido inválida" }
        require(bolsa in BOLSAS_DUELO) { "bolsa no permitida en el duelo" }
    }

    fun encode(): String = hex8(seed) + ";" + bolsa.name + ";" + version + ";" + AhText.cleanName(hostName)

    companion object {
        val BOLSAS_DUELO: Set<Bolsa> = Dificultad.entries.map { it.bolsa }.toSet()
        private val SEED = Regex("[0-9A-F]{8}")
        private val VERSION = Regex("[0-9a-f]{1,8}")

        fun parse(payload: String): DueloConfig? {
            val p = payload.split(';')
            if (p.size != 4 || !SEED.matches(p[0])) return null
            val bolsa = Bolsa.entries.firstOrNull { it.name == p[1] }?.takeIf { it in BOLSAS_DUELO } ?: return null
            if (!VERSION.matches(p[2])) return null
            if (p[3] != AhText.cleanName(p[3])) return null
            return DueloConfig(p[0].toLong(16), bolsa, p[2], p[3])
        }
    }
}

/** `GO`: semilla acordada y cuenta atrás. Debe traer la MISMA semilla de la invitación. */
data class AhGameStart(val seed: Long, val countdownMs: Int) {
    fun encode(): String = hex8(seed) + ";$countdownMs"

    companion object {
        const val MIN_COUNTDOWN_MS = 1_000
        const val MAX_COUNTDOWN_MS = 10_000
        private val SEED = Regex("[0-9A-F]{8}")

        fun parse(payload: String): AhGameStart? {
            val p = payload.split(';')
            if (p.size != 2 || !SEED.matches(p[0])) return null
            val cd = p[1].toIntOrNull() ?: return null
            if (cd !in MIN_COUNTDOWN_MS..MAX_COUNTDOWN_MS) return null
            return AhGameStart(p[0].toLong(16), cd)
        }
    }
}

enum class MotivoSalida(val wire: String) {
    RECHAZO("D"), CANCELADO("C"), OCUPADO("B"), TIEMPO("T"), ERROR("E"),

    /** El invitado tiene otra versión del contenido: «actualiza la app». */
    CONTENIDO("V"),

    /** Se recibió una jugada inválida o fuera de turno en cooperativo. */
    JUGADA_INVALIDA("I");

    companion object {
        fun fromWire(w: String): MotivoSalida? = entries.firstOrNull { it.wire == w }
    }
}

/** `END`: acuse de que recibí tu resultado (identificado por [resultId]) y qué concluí al re-simularlo. */
data class AhGameEnd(val resultId: String, val accepted: Boolean) {
    fun encode(): String = resultId + ";" + (if (accepted) "OK" else "BAD")

    companion object {
        fun parse(payload: String): AhGameEnd? {
            val p = payload.split(';')
            if (p.size != 2 || !AhLimits.ID_RESULTADO.matches(p[0])) return null
            return when (p[1]) {
                "OK" -> AhGameEnd(p[0], true)
                "BAD" -> AhGameEnd(p[0], false)
                else -> null
            }
        }
    }
}

/** Resultado tal como viaja: lo declarado más las jugadas para que el otro teléfono lo re-simule. */
data class ResultadoWire(val id: String, val resultado: Resultado, val jugadas: List<Jugada>)

/**
 * `RES`: `AH1-<resultId>-<resuelto 0|1>-<turnos>-<errores>-<jugadas>`.
 * Las jugadas van separadas por coma: `LE` = letra E, `WGATO` = palabra completa (solo letras; la Ñ viaja
 * como `~`). `TiempoAgotado` no existe en el duelo: no tiene forma de escribirse.
 *
 * El id es un SHA-256 recortado de (sesión, resultado, jugadas): así un mensaje corrupto o manipulado se
 * detecta antes de re-simular, y el END identifica QUÉ resultado se aceptó o rechazó.
 */
object ResultadoCodec {
    const val PREFIJO = "AH1"

    fun idDe(sessionId: String, r: Resultado, jugadas: List<Jugada>): String {
        val base = sessionId + "|" + (if (r.resuelto) 1 else 0) + "|" + r.turnos + "|" + r.errores + "|" + jugadasATexto(jugadas)
        val h = MessageDigest.getInstance("SHA-256").digest(base.toByteArray(Charsets.UTF_8))
        return h.take(16).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    fun encode(sessionId: String, r: Resultado, jugadas: List<Jugada>): String {
        require(jugadas.size <= AhLimits.MAX_JUGADAS) { "demasiadas jugadas" }
        return listOf(
            PREFIJO, idDe(sessionId, r, jugadas), if (r.resuelto) "1" else "0", r.turnos.toString(), r.errores.toString(),
            jugadasATexto(jugadas)
        ).joinToString("-")
    }

    /** Solo la sintaxis: el id y la re-simulación los comprueba quien recibe. Nunca lanza. */
    fun parse(payload: String): ResultadoWire? {
        if (payload.length > AhLimits.MAX_RESULT_PAYLOAD) return null
        val p = payload.split('-')
        if (p.size != 6 || p[0] != PREFIJO || !AhLimits.ID_RESULTADO.matches(p[1])) return null
        val resuelto = when (p[2]) {
            "1" -> true
            "0" -> false
            else -> return null
        }
        val turnos = p[3].toIntOrNull()?.takeIf { it in 0..AhLimits.MAX_JUGADAS } ?: return null
        val errores = p[4].toIntOrNull()?.takeIf { it in 0..turnos } ?: return null
        val jugadas = textoAJugadas(p[5]) ?: return null
        if (jugadas.size != turnos) return null // cada jugada aceptada es un turno
        return ResultadoWire(p[1], Resultado(resuelto, turnos, errores), jugadas)
    }

    private fun jugadasATexto(jugadas: List<Jugada>): String = jugadas.joinToString(",") { j ->
        when (j) {
            is Jugada.Letra -> "L" + AlfabetoRed.aWire(j.c)
            is Jugada.Completa -> {
                val letras = soloLetras(normalizarTexto(j.texto))
                require(letras.isNotEmpty()) { "palabra completa sin letras" }
                "W" + letras.map { AlfabetoRed.aWire(it) }.joinToString("")
            }
            Jugada.TiempoAgotado -> throw IllegalArgumentException("el duelo no admite TiempoAgotado")
        }
    }

    private fun textoAJugadas(t: String): List<Jugada>? {
        if (t.isEmpty()) return emptyList()
        val trozos = t.split(',')
        if (trozos.size > AhLimits.MAX_JUGADAS) return null
        val out = ArrayList<Jugada>(trozos.size)
        for (x in trozos) {
            out += when {
                x.length == 2 && x[0] == 'L' && AlfabetoRed.esWire(x[1]) -> Jugada.Letra(AlfabetoRed.deWire(x[1]))
                x.length in 2..(AhLimits.MAX_LARGO_COMPLETA + 1) && x[0] == 'W' && x.substring(1).all { AlfabetoRed.esWire(it) } ->
                    Jugada.Completa(x.substring(1).map { AlfabetoRed.deWire(it) }.joinToString(""))
                else -> return null
            }
        }
        return out
    }
}

/**
 * Códec de texto de una sola línea, acotado y que NUNCA lanza por datos externos:
 * `AHM1|juego|sesión|remitente|mensaje|secuencia|sentAt|TIPO|payload`.
 *
 * Es propio (no reutiliza el de Miau Snake): el de Snake descarta todo lo que no sea su juego y sus
 * tipos son un enum cerrado con validaciones de Snake. Lo común se extraerá cuando los dos estén estables.
 */
object AhCodec {
    private const val FIELDS = 9
    private const val PREFIJO = "AHM"

    fun encode(e: AhEnvelope): String {
        require(validEnvelope(e)) { "sobre inválido" }
        return "$PREFIJO${e.protocolVersion}|${e.gameId}|${e.sessionId}|${e.senderPeerId}|${e.messageId}|" +
            "${e.sequence}|${e.sentAt}|${e.type.wire}|${e.payload}"
    }

    fun decode(text: String): AhDecode {
        if (text.length > AhLimits.MAX_ENVELOPE_CHARS) return AhDecode.Bad(AhEnvelopeError.TOO_LONG)
        if (!text.startsWith(PREFIJO)) return AhDecode.Bad(AhEnvelopeError.NOT_ENVELOPE)
        val p = text.split('|', limit = FIELDS)
        if (p.size != FIELDS) return AhDecode.Bad(AhEnvelopeError.BAD_FIELD)
        val version = p[0].removePrefix(PREFIJO).toIntOrNull() ?: return AhDecode.Bad(AhEnvelopeError.NOT_ENVELOPE)
        if (version != AH_PROTOCOL_VERSION) return AhDecode.Bad(AhEnvelopeError.UNSUPPORTED_VERSION)
        if (p[1] != AHORCADO_GAME_ID) return AhDecode.Bad(AhEnvelopeError.WRONG_GAME)
        val type = AhType.fromWire(p[7]) ?: return AhDecode.Bad(AhEnvelopeError.UNKNOWN_TYPE)
        val seq = p[5].toLongOrNull() ?: return AhDecode.Bad(AhEnvelopeError.BAD_FIELD)
        val sentAt = p[6].toLongOrNull() ?: return AhDecode.Bad(AhEnvelopeError.BAD_FIELD)
        val env = AhEnvelope(version, p[1], p[2], p[3], p[4], seq, sentAt, type, p[8])
        if (!validEnvelope(env)) return AhDecode.Bad(AhEnvelopeError.BAD_FIELD)
        if (!validPayload(env.type, env.payload)) return AhDecode.Bad(AhEnvelopeError.BAD_PAYLOAD)
        return AhDecode.Ok(env)
    }

    fun validEnvelope(e: AhEnvelope): Boolean =
        e.protocolVersion == AH_PROTOCOL_VERSION && e.gameId == AHORCADO_GAME_ID &&
            AhLimits.ID.matches(e.sessionId) && AhLimits.PEER.matches(e.senderPeerId) &&
            AhLimits.ID.matches(e.messageId) && e.sequence in 0..AhLimits.MAX_SEQUENCE && e.sentAt >= 0 &&
            e.payload.none { it.isISOControl() }

    fun validPayload(type: AhType, payload: String): Boolean = when (type) {
        AhType.INV -> DueloConfig.parse(payload) != null || CoopConfig.parse(payload) != null
        AhType.ACC, AhType.RDY -> payload == AhText.cleanName(payload)
        AhType.GO -> AhGameStart.parse(payload) != null
        AhType.RES -> ResultadoCodec.parse(payload) != null
        AhType.END -> AhGameEnd.parse(payload) != null
        AhType.LEFT -> MotivoSalida.fromWire(payload) != null
        AhType.JUG -> CoopJugadaWire.parse(payload) != null
        AhType.ACK -> CoopAckWire.parse(payload) != null
        AhType.FIN -> CoopFinWire.parse(payload) != null
    }
}

/**
 * Invitación del cooperativo: `COOP;7F3A9C01;F1;1a2b3c4d;Nombre`. Solo admite bolsas de frases (F1, F2, F3).
 */
data class CoopConfig(val seed: Long, val bolsa: Bolsa, val version: String, val hostName: String) {
    init {
        require(seed in 0..0xFFFFFFFFL) { "la semilla viaja en 32 bits" }
        require(VERSION.matches(version)) { "versión de contenido inválida" }
        require(bolsa in BOLSAS_COOP) { "bolsa no permitida en el cooperativo" }
    }

    fun encode(): String = "$PREFIJO;${hex8(seed)};${bolsa.name};$version;${AhText.cleanName(hostName)}"

    companion object {
        private const val PREFIJO = "COOP"
        val BOLSAS_COOP: Set<Bolsa> = setOf(Bolsa.F1, Bolsa.F2, Bolsa.F3)
        private val SEED = Regex("[0-9A-F]{8}")
        private val VERSION = Regex("[0-9a-f]{1,8}")

        fun parse(payload: String): CoopConfig? {
            val p = payload.split(';')
            if (p.size != 5 || p[0] != PREFIJO || !SEED.matches(p[1])) return null
            val bolsa = Bolsa.entries.firstOrNull { it.name == p[2] }?.takeIf { it in BOLSAS_COOP } ?: return null
            if (!VERSION.matches(p[3])) return null
            if (p[4] != AhText.cleanName(p[4])) return null
            return CoopConfig(p[1].toLong(16), bolsa, p[3], p[4])
        }
    }
}

/**
 * Jugada de cooperativo con su número de turno:
 * `7;L;E` (letra), `8;W;ABUENENTENDEDOR` (palabra completa, solo letras), `9;T;-` (tiempo de turno agotado).
 */
data class CoopJugadaWire(val turno: Int, val jugada: Jugada) {
    init {
        require(turno in 0..AhLimits.MAX_COOP_TURNOS) { "turno fuera de rango" }
    }

    fun encode(): String = when (jugada) {
        is Jugada.Letra -> "$turno;L;${AlfabetoRed.aWire(jugada.c)}"
        is Jugada.Completa -> {
            val letras = soloLetras(normalizarTexto(jugada.texto))
            require(letras.length in 1..AhLimits.MAX_LARGO_COMPLETA) { "palabra completa inválida" }
            "$turno;W;" + letras.map { AlfabetoRed.aWire(it) }.joinToString("")
        }
        Jugada.TiempoAgotado -> "$turno;T;-"
    }

    companion object {
        fun parse(payload: String): CoopJugadaWire? {
            val p = payload.split(';')
            if (p.size != 3) return null
            val turno = p[0].toIntOrNull()?.takeIf { it.toString() == p[0] && it in 0..AhLimits.MAX_COOP_TURNOS } ?: return null
            val jugada = when (p[1]) {
                "L" -> {
                    if (p[2].length != 1 || !AlfabetoRed.esWire(p[2][0])) return null
                    Jugada.Letra(AlfabetoRed.deWire(p[2][0]))
                }
                "W" -> {
                    val w = p[2]
                    if (w.length !in 1..AhLimits.MAX_LARGO_COMPLETA || !w.all { AlfabetoRed.esWire(it) }) return null
                    Jugada.Completa(w.map { AlfabetoRed.deWire(it) }.joinToString(""))
                }
                "T" -> if (p[2] == "-") Jugada.TiempoAgotado else return null
                else -> return null
            }
            return CoopJugadaWire(turno, jugada)
        }
    }
}

/** Confirmación `ACK` de una jugada cooperativa: `<turno>`. */
data class CoopAckWire(val turno: Int) {
    init {
        require(turno in 0..AhLimits.MAX_COOP_TURNOS) { "turno fuera de rango" }
    }

    fun encode(): String = turno.toString()

    companion object {
        fun parse(payload: String): CoopAckWire? {
            val turno = payload.toIntOrNull()
                ?.takeIf { it.toString() == payload && it in 0..AhLimits.MAX_COOP_TURNOS }
                ?: return null
            return CoopAckWire(turno)
        }
    }
}

enum class CoopFinMotivo(val wire: String) {
    TIEMPO("T"),
    ACK("OK");

    companion object {
        fun fromWire(w: String): CoopFinMotivo? = entries.firstOrNull { it.wire == w }
    }
}

/** Cierre cooperativo por tiempo total agotado (`T;<turno>`) y su acuse (`OK;<turno>`). */
data class CoopFinWire(val motivo: CoopFinMotivo, val turno: Int) {
    init {
        require(turno in 0..AhLimits.MAX_COOP_TURNOS) { "turno fuera de rango" }
    }

    fun encode(): String = "${motivo.wire};$turno"

    companion object {
        fun parse(payload: String): CoopFinWire? {
            val p = payload.split(';')
            if (p.size != 2) return null
            val motivo = CoopFinMotivo.fromWire(p[0]) ?: return null
            val turno = p[1].toIntOrNull()?.takeIf { it.toString() == p[1] && it in 0..AhLimits.MAX_COOP_TURNOS } ?: return null
            return CoopFinWire(motivo, turno)
        }
    }
}
