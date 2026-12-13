package com.renea.arete_social.data.community

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Protege en reposo las claves de época de comunidades (Ke, 32 bytes)
 * mediante cifrado AES-256-GCM respaldado por hardware (AndroidKeyStore) cuando está disponible,
 * o clave simétrica segura en entorno de pruebas JVM (ARETE-SEC-001).
 *
 * Formato almacenado: "ENC:v1:<iv_b64>:<ciphertext_b64>"
 * Soporta retrocompatibilidad con registros previos en texto claro hexadecimal.
 */
class EpochKeyStorageProtector(
    private val keyStoreProvider: String = ANDROID_KEYSTORE_PROVIDER,
    private val alias: String = KEY_ALIAS
) {
    companion object {
        const val ANDROID_KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "arete_epoch_wrap_key"
        private const val PREFIX_V1 = "ENC:v1:"
        private const val GCM_TAG_LENGTH_BITS = 128
        private val keyStoreLock = Any()
        private val jvmTestKey by lazy {
            KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        }
    }

    private val isAndroidKeyStore: Boolean = keyStoreProvider == ANDROID_KEYSTORE_PROVIDER

    private fun masterKey(create: Boolean): SecretKey = synchronized(keyStoreLock) {
        if (!isAndroidKeyStore) return@synchronized jvmTestKey

        try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
            if (ks.containsAlias(alias)) {
                val entry = ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry
                    ?: error("La clave de época almacenada no es AES")
                return@synchronized entry.secretKey
            }
            check(create) { "No se encontró la clave maestra de comunidades" }

            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                ANDROID_KEYSTORE_PROVIDER
            )
            val spec = KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        } catch (e: Exception) {
            throw SecurityException("No se pudo acceder a la clave de comunidades en Android Keystore", e)
        }
    }

    /**
     * Cifra la clave de época Ke (32 bytes) antes de guardarla en la base de datos Room.
     */
    fun encryptKe(ke: ByteArray): String {
        val key = masterKey(create = true)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(ke)

        val ivB64 = Base64.getEncoder().encodeToString(iv)
        val ctB64 = Base64.getEncoder().encodeToString(ciphertext)
        return "$PREFIX_V1$ivB64:$ctB64"
    }

    /**
     * Descifra la clave de época almacenada en la base de datos.
     * Si el valor es texto claro heredado (hexadecimal), lo decodifica directamente.
     */
    fun decryptKe(storedValue: String): ByteArray {
        if (!storedValue.startsWith(PREFIX_V1)) {
            // Retrocompatibilidad con registros antiguos en claro hex
            return hexToBytes(storedValue)
        }

        val payload = storedValue.removePrefix(PREFIX_V1)
        val parts = payload.split(":")
        require(parts.size == 2) { "Formato de clave de época cifrada inválido" }

        val iv = Base64.getDecoder().decode(parts[0])
        val ciphertext = Base64.getDecoder().decode(parts[1])

        val key = masterKey(create = false)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    fun isEncrypted(storedValue: String): Boolean = storedValue.startsWith(PREFIX_V1)

    fun deleteMasterKey() {
        if (!isAndroidKeyStore) return
        synchronized(keyStoreLock) {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE_PROVIDER).apply { load(null) }
            if (ks.containsAlias(alias)) {
                ks.deleteEntry(alias)
            }
        }
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        val result = ByteArray(clean.length / 2)
        for (i in result.indices) {
            val idx = i * 2
            result[i] = clean.substring(idx, idx + 2).toInt(16).toByte()
        }
        return result
    }
}
