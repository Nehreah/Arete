package com.renea.arete_social.data.remote

import com.renea.arete_social.data.community.EpochKeyManager
import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.util.hexToByteArray
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Utilidades criptográficas para la gestión de Buzones Ciegos (*Untrusted Blind Mailboxes*).
 *
 * ## Principios de Privacidad
 * 1. **Cero Conocimiento:** El servidor relay jamás conoce los identificadores reales de emisor ni receptor.
 *    Solo observa una etiqueta opaca de 64 caracteres hexadecimales derivada deterministamente.
 * 2. **Rotación Efímera:** Las etiquetas cambian según ventanas temporales rotativas de 24 horas,
 *    impidiendo la trazabilidad y correlación del tráfico a largo plazo.
 * 3. **Sobre Cifrado Autenticado v2 (Corte Limpio):** Todo `PaqueteMesh` se cifra antes del padding y
 *    subida al relay, ocultando remitente, destinatario, chatId, firmas y payloads al servidor.
 * 4. **Padding Anti-Análisis de Tráfico:** Aplica padding PKCS7 a bloques fijos para que el tamaño del
 *    paquete no filtre la longitud de los mensajes transmitidos.
 */
object BuzonCiegoCripto {

    /** Ventana temporal de rotación: 24 horas (en milisegundos). */
    const val VENTANA_ROTACION_MS = 24 * 3600 * 1000L

    /** Tamaño de bloque para padding constante (256 bytes). */
    const val TAMANO_BLOQUE_PADDING = 256

    private const val PREFIJO_USUARIO = "arete:blind_mailbox:user:v1:"
    private const val PREFIJO_COMUNIDAD = "arete:blind_mailbox:community:v1:"

    private val MAGIC_V2 = byteArrayOf(0x41, 0x52, 0x45, 0x32) // "ARE2"
    private const val MODO_DM_EPHEMERAL_ECDH: Byte = 0x01
    private const val MODO_DM_TAG_AEAD: Byte = 0x02
    private const val MODO_COMM_EPOCH_KE: Byte = 0x03
    private const val MODO_COMM_CHANNEL_AEAD: Byte = 0x04

    private val secureRandom = SecureRandom()

    sealed interface ResultadoDesenvolverSobre {
        data class Ok(val payloadBytes: ByteArray) : ResultadoDesenvolverSobre
        data object VersionAntiguaSinCifrar : ResultadoDesenvolverSobre
        data object AppPropiaDesactualizada : ResultadoDesenvolverSobre
        data object FalloDescifradoContacto : ResultadoDesenvolverSobre
        data object Invalido : ResultadoDesenvolverSobre
    }

    /**
     * Deriva la etiqueta de buzón hexadecimal para un usuario en una marca de tiempo dada.
     */
    fun derivarTagBuzonUsuario(usuarioId: String, timestampMs: Long = System.currentTimeMillis()): String {
        val ventana = timestampMs / VENTANA_ROTACION_MS
        val semilla = "$PREFIJO_USUARIO$usuarioId:$ventana"
        return sha256Hex(semilla.toByteArray(Charsets.UTF_8))
    }

    /**
     * Devuelve las etiquetas activas para un usuario: la ventana actual y la ventana inmediatamente anterior,
     * para asegurar que ningún mensaje enviado cerca del límite de medianoche se pierda.
     */
    fun tagsActivosParaUsuario(usuarioId: String, timestampMs: Long = System.currentTimeMillis()): List<String> {
        val tagActual = derivarTagBuzonUsuario(usuarioId, timestampMs)
        val tagAnterior = derivarTagBuzonUsuario(usuarioId, timestampMs - VENTANA_ROTACION_MS)
        return listOf(tagActual, tagAnterior).distinct()
    }

    /**
     * Deriva la etiqueta de buzón hexadecimal para una comunidad o canal temático.
     */
    fun derivarTagComunidad(comunidadIdHex: String, timestampMs: Long = System.currentTimeMillis()): String {
        val ventana = timestampMs / VENTANA_ROTACION_MS
        val semilla = "$PREFIJO_COMUNIDAD$comunidadIdHex:$ventana"
        return sha256Hex(semilla.toByteArray(Charsets.UTF_8))
    }

    /**
     * Devuelve las etiquetas activas para una comunidad (ventana actual y previa).
     */
    fun tagsActivosParaComunidad(comunidadIdHex: String, timestampMs: Long = System.currentTimeMillis()): List<String> {
        val tagActual = derivarTagComunidad(comunidadIdHex, timestampMs)
        val tagAnterior = derivarTagComunidad(comunidadIdHex, timestampMs - VENTANA_ROTACION_MS)
        return listOf(tagActual, tagAnterior).distinct()
    }

    /**
     * Aplica relleno (padding PKCS7) a los datos hasta el múltiplo más cercano de [bloqueBytes].
     */
    fun aplicarPadding(datos: ByteArray, bloqueBytes: Int = TAMANO_BLOQUE_PADDING): ByteArray {
        val resto = datos.size % bloqueBytes
        val padLen = if (resto == 0) bloqueBytes else bloqueBytes - resto
        val padByte = padLen.toByte()

        val resultado = ByteArray(datos.size + padLen)
        System.arraycopy(datos, 0, resultado, 0, datos.size)
        for (i in datos.size until resultado.size) {
            resultado[i] = padByte
        }
        return resultado
    }

    /**
     * Remueve el relleno PKCS7 de los datos recibidos.
     * Si el relleno no es válido o está corrupto, devuelve los datos intactos o falla de forma segura.
     */
    fun removerPadding(datos: ByteArray): ByteArray {
        if (datos.isEmpty()) return datos
        val padLen = datos.last().toInt() and 0xFF
        if (padLen <= 0 || padLen > TAMANO_BLOQUE_PADDING || padLen > datos.size) {
            return datos
        }
        // Validar integridad de todos los bytes de relleno
        for (i in (datos.size - padLen) until datos.size) {
            if ((datos[i].toInt() and 0xFF) != padLen) {
                return datos // Padding inválido: devolver sin recortar
            }
        }
        val limpio = ByteArray(datos.size - padLen)
        System.arraycopy(datos, 0, limpio, 0, limpio.size)
        return limpio
    }

    /**
     * Calcula el digest SHA-256 y lo retorna en formato hexadecimal de 64 caracteres en minúsculas.
     */
    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format(Locale.US, "%02x", b))
        }
        return sb.toString()
    }

    // ─── Envoltura Cifrada v2 para Relay Ciego (Corte Limpio) ────────────────

    fun envolverSobreV2Dm(
        plaintext: ByteArray,
        destinatarioId: String,
        tagHex: String,
        cifradorE2ee: CifradorE2ee? = null
    ): ByteArray {
        val aadTag = tagHex.toByteArray(Charsets.UTF_8)
        val pubDestino = cifradorE2ee?.obtenerClavePublicaConocida(destinatarioId)
        if (cifradorE2ee != null && !pubDestino.isNullOrBlank()) {
            val cifradoOpt = runCatching {
                cifradorE2ee.cifrarAnonimo(plaintext, pubDestino, aadTag)
            }.getOrNull()
            if (cifradoOpt != null) {
                return ByteBuffer.allocate(MAGIC_V2.size + 1 + cifradoOpt.size)
                    .put(MAGIC_V2)
                    .put(MODO_DM_EPHEMERAL_ECDH)
                    .put(cifradoOpt)
                    .array()
            }
        }
        val ikm = sha256Bytes("arete:relay_v2:dm_key:$destinatarioId".toByteArray(Charsets.UTF_8))
        val cuerpo = cifrarAeadConSalt(plaintext, ikm, "arete-relay-dm-v2", aadTag)
        return ByteBuffer.allocate(MAGIC_V2.size + 1 + cuerpo.size)
            .put(MAGIC_V2)
            .put(MODO_DM_TAG_AEAD)
            .put(cuerpo)
            .array()
    }

    fun envolverSobreV2Comunidad(
        plaintext: ByteArray,
        comunidadId: String,
        tagHex: String,
        epochKeyManager: EpochKeyManager? = null
    ): ByteArray {
        val aadTag = tagHex.toByteArray(Charsets.UTF_8)
        val commBytes = runCatching { comunidadId.hexToByteArray() }.getOrNull()
        if (epochKeyManager != null && commBytes != null && commBytes.isNotEmpty()) {
            val epochId = epochKeyManager.getCurrentEpochId(commBytes)
            val ke = epochId?.let { epochKeyManager.getEpochKey(commBytes, it) }
            if (epochId != null && ke != null && epochId.size <= 255) {
                val relaySubkey = epochKeyManager.deriveSubkey(ke, "relay_v2")
                val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(relaySubkey, "AES"), GCMParameterSpec(128, iv))
                cipher.updateAAD(aadTag + commBytes + epochId)
                val ct = cipher.doFinal(plaintext)
                return ByteBuffer.allocate(MAGIC_V2.size + 1 + 1 + epochId.size + iv.size + ct.size)
                    .put(MAGIC_V2)
                    .put(MODO_COMM_EPOCH_KE)
                    .put(epochId.size.toByte())
                    .put(epochId)
                    .put(iv)
                    .put(ct)
                    .array()
            }
        }
        val ikm = sha256Bytes("arete:relay_v2:comm_key:$comunidadId".toByteArray(Charsets.UTF_8))
        val cuerpo = cifrarAeadConSalt(plaintext, ikm, "arete-relay-comm-v2", aadTag)
        return ByteBuffer.allocate(MAGIC_V2.size + 1 + cuerpo.size)
            .put(MAGIC_V2)
            .put(MODO_COMM_CHANNEL_AEAD)
            .put(cuerpo)
            .array()
    }

    fun desenvolverSobreV2(
        payloadSinPadding: ByteArray,
        tagHex: String,
        misUsuarioIds: List<String>,
        comunidadesActivas: List<String> = emptyList(),
        cifradorE2ee: CifradorE2ee? = null,
        epochKeyManager: EpochKeyManager? = null
    ): ResultadoDesenvolverSobre {
        if (payloadSinPadding.isEmpty()) return ResultadoDesenvolverSobre.Invalido

        // Corte limpio: detectar si el sobre viene de una versión v1 (JSON en texto plano)
        val primerByteNoEspacio = payloadSinPadding.firstOrNull {
            it != ' '.code.toByte() && it != '\n'.code.toByte() && it != '\r'.code.toByte() && it != '\t'.code.toByte()
        }
        if (primerByteNoEspacio == '{'.code.toByte()) {
            return ResultadoDesenvolverSobre.VersionAntiguaSinCifrar
        }

        // Detectar cabecera de versión futura "ARE3".."ARE9"
        if (payloadSinPadding.size >= 4 &&
            payloadSinPadding[0] == 0x41.toByte() &&
            payloadSinPadding[1] == 0x52.toByte() &&
            payloadSinPadding[2] == 0x45.toByte() &&
            payloadSinPadding[3] in '3'.code.toByte()..'9'.code.toByte()
        ) {
            return ResultadoDesenvolverSobre.AppPropiaDesactualizada
        }

        if (payloadSinPadding.size < 5 || !payloadSinPadding.copyOfRange(0, 4).contentEquals(MAGIC_V2)) {
            return ResultadoDesenvolverSobre.Invalido
        }

        val modo = payloadSinPadding[4]
        val cuerpo = payloadSinPadding.copyOfRange(5, payloadSinPadding.size)
        val aadTag = tagHex.toByteArray(Charsets.UTF_8)

        return when (modo) {
            MODO_DM_EPHEMERAL_ECDH -> {
                val plain = cifradorE2ee?.descifrarAnonimo(cuerpo, misUsuarioIds, aadTag)
                if (plain != null) ResultadoDesenvolverSobre.Ok(plain)
                else ResultadoDesenvolverSobre.FalloDescifradoContacto
            }
            MODO_DM_TAG_AEAD -> {
                for (uid in misUsuarioIds.distinct()) {
                    if (uid.isBlank()) continue
                    val ikm = sha256Bytes("arete:relay_v2:dm_key:$uid".toByteArray(Charsets.UTF_8))
                    val plain = descifrarAeadConSalt(cuerpo, ikm, "arete-relay-dm-v2", aadTag)
                    if (plain != null) return ResultadoDesenvolverSobre.Ok(plain)
                }
                ResultadoDesenvolverSobre.FalloDescifradoContacto
            }
            MODO_COMM_EPOCH_KE -> {
                if (epochKeyManager == null || cuerpo.size < 1 + 12 + 16) {
                    return ResultadoDesenvolverSobre.FalloDescifradoContacto
                }
                val epLen = cuerpo[0].toInt() and 0xFF
                if (epLen <= 0 || cuerpo.size < 1 + epLen + 12 + 16) {
                    return ResultadoDesenvolverSobre.Invalido
                }
                val epochId = cuerpo.copyOfRange(1, 1 + epLen)
                val iv = cuerpo.copyOfRange(1 + epLen, 1 + epLen + 12)
                val ct = cuerpo.copyOfRange(1 + epLen + 12, cuerpo.size)
                for (cid in comunidadesActivas.distinct()) {
                    val commBytes = runCatching { cid.hexToByteArray() }.getOrNull() ?: continue
                    val ke = epochKeyManager.getEpochKey(commBytes, epochId) ?: continue
                    val relaySubkey = epochKeyManager.deriveSubkey(ke, "relay_v2")
                    val plain = runCatching {
                        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(relaySubkey, "AES"), GCMParameterSpec(128, iv))
                        cipher.updateAAD(aadTag + commBytes + epochId)
                        cipher.doFinal(ct)
                    }.getOrNull()
                    if (plain != null) return ResultadoDesenvolverSobre.Ok(plain)
                }
                ResultadoDesenvolverSobre.FalloDescifradoContacto
            }
            MODO_COMM_CHANNEL_AEAD -> {
                for (cid in comunidadesActivas.distinct()) {
                    if (cid.isBlank()) continue
                    val ikm = sha256Bytes("arete:relay_v2:comm_key:$cid".toByteArray(Charsets.UTF_8))
                    val plain = descifrarAeadConSalt(cuerpo, ikm, "arete-relay-comm-v2", aadTag)
                    if (plain != null) return ResultadoDesenvolverSobre.Ok(plain)
                }
                ResultadoDesenvolverSobre.FalloDescifradoContacto
            }
            else -> ResultadoDesenvolverSobre.AppPropiaDesactualizada
        }
    }

    private fun cifrarAeadConSalt(
        plaintext: ByteArray,
        ikm: ByteArray,
        infoStr: String,
        aad: ByteArray
    ): ByteArray {
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val keyBytes = hkdfSha256(ikm, salt, infoStr.toByteArray(Charsets.UTF_8))
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(salt + aad)
        val ct = cipher.doFinal(plaintext)
        return ByteBuffer.allocate(salt.size + iv.size + ct.size)
            .put(salt)
            .put(iv)
            .put(ct)
            .array()
    }

    private fun descifrarAeadConSalt(
        cuerpo: ByteArray,
        ikm: ByteArray,
        infoStr: String,
        aad: ByteArray
    ): ByteArray? {
        if (cuerpo.size < 16 + 12 + 16) return null
        val salt = cuerpo.copyOfRange(0, 16)
        val iv = cuerpo.copyOfRange(16, 28)
        val ct = cuerpo.copyOfRange(28, cuerpo.size)
        return runCatching {
            val keyBytes = hkdfSha256(ikm, salt, infoStr.toByteArray(Charsets.UTF_8))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(salt + aad)
            cipher.doFinal(ct)
        }.getOrNull()
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(info)
        mac.update(0x01.toByte())
        return mac.doFinal().copyOf(32)
    }

    private fun sha256Bytes(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)
}
