package com.renea.arete_social.data.local.media

import com.renea.arete_social.domain.util.toHex
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cifrado autenticado por adjunto (AES-256-GCM) con vinculación criptográfica AAD
 * a `(attachmentId, chatId, remitenteId)`.
 */
object CifradorAdjuntoChat {
    private const val ALGORITMO = "AES/GCM/NoPadding"
    private const val CLAVE_BYTES = 32
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private val rng = SecureRandom()

    fun generarClaveContenido(): ByteArray = ByteArray(CLAVE_BYTES).also(rng::nextBytes)

    fun construirAad(attachmentId: String, chatId: String, remitenteId: String): ByteArray =
        "arete-chat-media-v1|$attachmentId|$chatId|$remitenteId".toByteArray(Charsets.UTF_8)

    fun cifrar(plainBytes: ByteArray, cek: ByteArray, aad: ByteArray): ByteArray {
        require(cek.size == CLAVE_BYTES) { "La clave de contenido debe ser de 32 bytes." }
        val iv = ByteArray(IV_BYTES).also(rng::nextBytes)
        val cipher = Cipher.getInstance(ALGORITMO)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(cek, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aad)
        return iv + cipher.doFinal(plainBytes)
    }

    fun descifrar(cipherBytes: ByteArray, cek: ByteArray, aad: ByteArray): ByteArray {
        require(cek.size == CLAVE_BYTES) { "La clave de contenido debe ser de 32 bytes." }
        require(cipherBytes.size > IV_BYTES + TAG_BITS / 8) { "Payload cifrado inválido." }
        val cipher = Cipher.getInstance(ALGORITMO)
        val spec = GCMParameterSpec(TAG_BITS, cipherBytes, 0, IV_BYTES)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(cek, "AES"), spec)
        cipher.updateAAD(aad)
        return cipher.doFinal(cipherBytes, IV_BYTES, cipherBytes.size - IV_BYTES)
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()
}
