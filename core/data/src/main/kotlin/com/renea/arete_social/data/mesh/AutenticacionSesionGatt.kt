package com.renea.arete_social.data.mesh

import androidx.annotation.VisibleForTesting
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Autenticación mutua de sesión para enlaces BLE GATT sobre la característica de mensajes.
 *
 * Emite un reto criptográfico fresco en cada lado (`retoCliente`, `retoServidor`) y verifica
 * firma ECDSA + pin conocido sobre una transcripción canónica ligada a las dos identidades
 * y ambos retos de esta conexión, evitando reintentos o suplantaciones mediante paquetes
 * `[PING_DIRECTO]` capturados previamente.
 */
@VisibleForTesting(otherwise = VisibleForTesting.PACKAGE_PRIVATE)
class AutenticacionSesionGatt(
    private val clavePublica: () -> String?,
    private val firmar: (ByteArray) -> String?,
    private val verificar: (ByteArray, String, String) -> Boolean,
    private val validarPin: (String, String) -> Boolean,
    private val coincidenIds: (String?, String?) -> Boolean = { a, b ->
        a != null && b != null && a.trim().lowercase().replace("-", "") == b.trim().lowercase().replace("-", "")
    }
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    sealed interface MensajeGattAuth {
        @Serializable
        @SerialName("hello")
        data class Hello(
            val idCliente: String,
            val retoCliente: String,
            val visible: Boolean = false
        ) : MensajeGattAuth

        @Serializable
        @SerialName("challenge")
        data class Challenge(
            val idServidor: String,
            val retoCliente: String,
            val retoServidor: String,
            val claveServidor: String,
            val firmaServidor: String
        ) : MensajeGattAuth

        @Serializable
        @SerialName("response")
        data class Response(
            val idCliente: String,
            val retoCliente: String,
            val retoServidor: String,
            val claveCliente: String,
            val firmaCliente: String,
            val visible: Boolean = false
        ) : MensajeGattAuth

        @Serializable
        @SerialName("ok")
        data class Ok(
            val retoCliente: String,
            val retoServidor: String
        ) : MensajeGattAuth
    }

    data class DesafioCliente(
        val idCliente: String,
        val retoCliente: String,
        val visible: Boolean,
        val esperadoId: String? = null,
        val claveEsperada: String? = null
    )

    data class ResultadoChallengeCliente(
        val idServidor: String,
        val claveServidor: String,
        val retoServidor: String,
        val responseJson: String
    )

    data class SesionPendienteServidor(
        val mac: String,
        val idCliente: String,
        val retoCliente: String,
        val retoServidor: String,
        val visible: Boolean,
        val creadaMs: Long = System.currentTimeMillis()
    )

    data class ParAutenticadoGatt(
        val idCliente: String,
        val claveCliente: String,
        val visible: Boolean,
        val okJson: String
    )

    fun iniciarHandshakeCliente(
        idCliente: String,
        visible: Boolean,
        esperadoId: String? = null,
        claveEsperada: String? = null
    ): Pair<DesafioCliente, String>? {
        if (idCliente.isBlank() || idCliente.length > 132) return null
        val retoCliente = nuevoReto()
        val desafio = DesafioCliente(
            idCliente = idCliente,
            retoCliente = retoCliente,
            visible = visible,
            esperadoId = esperadoId,
            claveEsperada = claveEsperada
        )
        val payload = json.encodeToString<MensajeGattAuth>(
            MensajeGattAuth.Hello(idCliente = idCliente, retoCliente = retoCliente, visible = visible)
        )
        return desafio to payload
    }

    fun procesarHelloServidor(
        mac: String,
        idServidor: String,
        msgJson: String,
        ahoraMs: Long = System.currentTimeMillis()
    ): Pair<SesionPendienteServidor, String>? {
        if (idServidor.isBlank() || idServidor.length > 132) return null
        val hello = decodificar(msgJson) as? MensajeGattAuth.Hello ?: return null
        if (hello.idCliente.isBlank() || hello.idCliente.length > 132) return null
        if (coincidenIds(hello.idCliente, idServidor)) return null
        val retoCliente = validarReto(hello.retoCliente) ?: return null
        val retoServidor = nuevoReto()
        val claveServidor = clavePublica()?.takeIf { it.length in 1..1024 } ?: return null
        val datosTx = datos(hello.idCliente, idServidor, retoCliente, retoServidor)
        val firmaServidor = firmar(bytes("servidor", datosTx))?.takeIf { it.length in 1..512 } ?: return null
        val pendiente = SesionPendienteServidor(
            mac = mac,
            idCliente = hello.idCliente,
            retoCliente = retoCliente,
            retoServidor = retoServidor,
            visible = hello.visible,
            creadaMs = ahoraMs
        )
        val payload = json.encodeToString<MensajeGattAuth>(
            MensajeGattAuth.Challenge(
                idServidor = idServidor,
                retoCliente = retoCliente,
                retoServidor = retoServidor,
                claveServidor = claveServidor,
                firmaServidor = firmaServidor
            )
        )
        return pendiente to payload
    }

    fun procesarChallengeCliente(
        desafio: DesafioCliente,
        msgJson: String
    ): ResultadoChallengeCliente? {
        val ch = decodificar(msgJson) as? MensajeGattAuth.Challenge ?: return null
        if (ch.retoCliente != desafio.retoCliente) return null
        val retoServidor = validarReto(ch.retoServidor) ?: return null
        if (ch.idServidor.isBlank() || ch.idServidor.length > 132) return null
        if (coincidenIds(ch.idServidor, desafio.idCliente)) return null
        if (desafio.esperadoId != null && !coincidenIds(ch.idServidor, desafio.esperadoId)) return null
        if (ch.claveServidor.length !in 1..1024 || ch.firmaServidor.length !in 1..512) return null
        if (desafio.claveEsperada != null && ch.claveServidor != desafio.claveEsperada) return null

        val datosTx = datos(desafio.idCliente, ch.idServidor, desafio.retoCliente, retoServidor)
        if (!validarPin(ch.idServidor, ch.claveServidor)) return null
        if (!verificar(bytes("servidor", datosTx), ch.firmaServidor, ch.claveServidor)) return null

        val claveCliente = clavePublica()?.takeIf { it.length in 1..1024 } ?: return null
        val firmaCliente = firmar(bytes("cliente", datosTx))?.takeIf { it.length in 1..512 } ?: return null
        val respJson = json.encodeToString<MensajeGattAuth>(
            MensajeGattAuth.Response(
                idCliente = desafio.idCliente,
                retoCliente = desafio.retoCliente,
                retoServidor = retoServidor,
                claveCliente = claveCliente,
                firmaCliente = firmaCliente,
                visible = desafio.visible
            )
        )
        return ResultadoChallengeCliente(
            idServidor = ch.idServidor,
            claveServidor = ch.claveServidor,
            retoServidor = retoServidor,
            responseJson = respJson
        )
    }

    fun procesarResponseServidor(
        pendiente: SesionPendienteServidor,
        idServidor: String,
        msgJson: String,
        ahoraMs: Long = System.currentTimeMillis()
    ): ParAutenticadoGatt? {
        if (ahoraMs - pendiente.creadaMs > TIMEOUT_HANDSHAKE_MS) return null
        val resp = decodificar(msgJson) as? MensajeGattAuth.Response ?: return null
        if (resp.retoCliente != pendiente.retoCliente || resp.retoServidor != pendiente.retoServidor) return null
        if (!coincidenIds(resp.idCliente, pendiente.idCliente)) return null
        if (resp.claveCliente.length !in 1..1024 || resp.firmaCliente.length !in 1..512) return null

        val datosTx = datos(pendiente.idCliente, idServidor, pendiente.retoCliente, pendiente.retoServidor)
        if (!validarPin(pendiente.idCliente, resp.claveCliente)) return null
        if (!verificar(bytes("cliente", datosTx), resp.firmaCliente, resp.claveCliente)) return null

        val okJson = json.encodeToString<MensajeGattAuth>(
            MensajeGattAuth.Ok(
                retoCliente = pendiente.retoCliente,
                retoServidor = pendiente.retoServidor
            )
        )
        return ParAutenticadoGatt(
            idCliente = pendiente.idCliente,
            claveCliente = resp.claveCliente,
            visible = resp.visible,
            okJson = okJson
        )
    }

    fun confirmarOkCliente(
        desafio: DesafioCliente,
        retoServidor: String,
        msgJson: String
    ): Boolean {
        val ok = decodificar(msgJson) as? MensajeGattAuth.Ok ?: return false
        return ok.retoCliente == desafio.retoCliente && ok.retoServidor == retoServidor
    }

    fun esHello(msgJson: String): Boolean = decodificar(msgJson) is MensajeGattAuth.Hello

    private fun decodificar(msgJson: String): MensajeGattAuth? =
        runCatching { json.decodeFromString<MensajeGattAuth>(msgJson) }.getOrNull()

    private fun datos(idCliente: String, idServidor: String, retoCliente: String, retoServidor: String): String =
        "${idCliente.length}:$idCliente${idServidor.length}:$idServidor|$retoCliente|$retoServidor"

    private fun bytes(lado: String, datos: String): ByteArray =
        "ARETE-GATT-v1|$lado|$datos".toByteArray(Charsets.UTF_8)

    private fun nuevoReto(): String = UUID.randomUUID().toString()

    private fun validarReto(raw: String): String? =
        runCatching {
            val u = UUID.fromString(raw)
            if (raw.length == 36 && u.toString() == raw) raw else null
        }.getOrNull()

    companion object {
        const val TIMEOUT_HANDSHAKE_MS = 10_000L
    }
}
