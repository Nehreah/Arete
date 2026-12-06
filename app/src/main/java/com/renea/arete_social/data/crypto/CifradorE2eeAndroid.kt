package com.renea.arete_social.data.crypto

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.renea.arete_social.domain.crypto.CifradoE2eeException
import com.renea.arete_social.domain.crypto.CifradorE2ee
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val TAG = "CifradorE2eeAndroid"
private const val PREFS_NAME_CIFRADO = "antired_crypto_keystore_enc"
private const val PREFIX_E2EE_V3 = "ENC:v3:"
private const val PREFIX_E2EE_V4 = "ENC:v4:"
private const val ALGORITMO_EC = "EC"
private const val CURVA_EC = "secp256r1"
private const val ALGORITMO_ACUERDO = "ECDH"
private const val ALGORITMO_AES_GCM = "AES/GCM/NoPadding"
private const val GCM_TAG_LENGTH = 128
private const val GCM_IV_LENGTH = 12
private val BASE64_REGEX = Regex("^[A-Za-z0-9+/=]+$")

/**
 * Implementación de Cifrado Extremo a Extremo (E2EE) v3:
 * - Curvas Elípticas ECDH (P-256 / secp256r1) para intercambio de claves asimétrico.
 * - HKDF-SHA256 con salt = SHA-256(claves públicas ordenadas) e info = "antired-e2ee-v3".
 * - AES-256-GCM con IV aleatorio de 12 bytes y AAD contextual (remitenteId|destinatarioId).
 * - Almacenamiento seguro respaldado por Android Keystore con política fail-closed.
 * - Usa [java.util.Base64] para ejecución directa sobre JVM en pruebas unitarias.
 */
class CifradorE2eeAndroid(
    private val context: Context? = null,
    prefsOverride: SharedPreferences? = null
) : CifradorE2ee {

    private val prefs: SharedPreferences by lazy {
        prefsOverride ?: abrirPrefsCifradas(
            context ?: error("Context requerido para CifradorE2eeAndroid si no se provee prefsOverride")
        )
    }

    private fun abrirPrefsCifradas(ctx: Context): SharedPreferences {
        return runCatching {
            val masterKey = MasterKey.Builder(ctx)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                ctx,
                PREFS_NAME_CIFRADO,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse { error ->
            Log.e(TAG, "Android Keystore no disponible para E2EE; fallando cerrado sin borrar claves: ${error.message}", error)
            throw CifradoE2eeException("Almacén seguro de claves Keystore no disponible temporalmente: ${error.message}", error)
        }
    }

    override fun obtenerClavePublicaConocida(usuarioId: String): String? {
        if (usuarioId.isBlank()) return null
        val direct = prefs.getString("peer_pub_$usuarioId", null)
        if (direct != null) return direct

        val norm = usuarioId.replace("-", "").trim().lowercase()
        val fromNorm = prefs.getString("peer_pub_$norm", null)
        if (fromNorm != null) return fromNorm

        if (usuarioId.startsWith("invitado-local-")) {
            val sinPrefijo = usuarioId.removePrefix("invitado-local-")
            val fromSinPrefijo = prefs.getString("peer_pub_$sinPrefijo", null)
                ?: prefs.getString("peer_pub_${sinPrefijo.replace("-", "").lowercase()}", null)
            if (fromSinPrefijo != null) return fromSinPrefijo
        } else {
            val conPrefijo = "invitado-local-$usuarioId"
            val fromConPrefijo = prefs.getString("peer_pub_$conPrefijo", null)
                ?: prefs.getString("peer_pub_invitado-local-$norm", null)
            if (fromConPrefijo != null) return fromConPrefijo
        }
        return null
    }

    override fun obtenerOrigenClavePublicaConocida(usuarioId: String): String? {
        if (usuarioId.isBlank()) return null
        val direct = prefs.getString("peer_orig_$usuarioId", null)
        if (direct != null) return direct
        val norm = usuarioId.replace("-", "").trim().lowercase()
        return prefs.getString("peer_orig_$norm", null)
    }

    override fun guardarClavePublicaConocida(
        usuarioId: String,
        clavePublicaBase64: String,
        origen: String
    ) {
        if (clavePublicaBase64.isNotBlank() && usuarioId.isNotBlank()) {
            val origenExistente = obtenerOrigenClavePublicaConocida(usuarioId)
            if ((origenExistente == "verificado" || origenExistente == "oficial") && (origen == "mesh" || origen == "mesh_no_verificada")) {
                return
            }
            val norm = usuarioId.replace("-", "").trim().lowercase()
            val editor = prefs.edit()
                .putString("peer_pub_$usuarioId", clavePublicaBase64)
                .putString("peer_orig_$usuarioId", origen)

            if (norm.isNotEmpty() && norm != usuarioId) {
                editor.putString("peer_pub_$norm", clavePublicaBase64)
                editor.putString("peer_orig_$norm", origen)
            }
            if (usuarioId.startsWith("invitado-local-")) {
                val sinPrefijo = usuarioId.removePrefix("invitado-local-")
                editor.putString("peer_pub_$sinPrefijo", clavePublicaBase64)
                editor.putString("peer_orig_$sinPrefijo", origen)
                val normSin = sinPrefijo.replace("-", "").trim().lowercase()
                if (normSin.isNotEmpty()) {
                    editor.putString("peer_pub_$normSin", clavePublicaBase64)
                    editor.putString("peer_orig_$normSin", origen)
                }
            } else {
                val conPrefijo = "invitado-local-$usuarioId"
                editor.putString("peer_pub_$conPrefijo", clavePublicaBase64)
                editor.putString("peer_orig_$conPrefijo", origen)
            }
            editor.commit()
        }
    }

    override fun borrarClavePublicaConocida(usuarioId: String) {
        if (usuarioId.isBlank()) return
        val norm = usuarioId.replace("-", "").trim().lowercase()
        val editor = prefs.edit()
            .remove("peer_pub_$usuarioId")
            .remove("peer_orig_$usuarioId")

        if (norm.isNotEmpty()) {
            editor.remove("peer_pub_$norm")
            editor.remove("peer_orig_$norm")
        }
        if (usuarioId.startsWith("invitado-local-")) {
            val sinPrefijo = usuarioId.removePrefix("invitado-local-")
            editor.remove("peer_pub_$sinPrefijo")
            editor.remove("peer_orig_$sinPrefijo")
            val normSin = sinPrefijo.replace("-", "").trim().lowercase()
            if (normSin.isNotEmpty()) {
                editor.remove("peer_pub_$normSin")
                editor.remove("peer_orig_$normSin")
            }
        } else {
            val conPrefijo = "invitado-local-$usuarioId"
            editor.remove("peer_pub_$conPrefijo")
            editor.remove("peer_orig_$conPrefijo")
            val normCon = "invitado-local-$norm"
            editor.remove("peer_pub_$normCon")
            editor.remove("peer_orig_$normCon")
        }
        editor.commit()
    }

    private val secureRandom = SecureRandom()
    private val lockClaves = Any()

    private fun buscarValorNormalizado(prefijo: String, usuarioId: String): String? {
        if (usuarioId.isBlank()) return null
        prefs.getString("$prefijo$usuarioId", null)?.let { return it }
        val norm = usuarioId.replace("-", "").trim().lowercase()
        prefs.getString("$prefijo$norm", null)?.let { return it }

        if (usuarioId.startsWith("invitado-local-")) {
            val sinPrefijo = usuarioId.removePrefix("invitado-local-")
            prefs.getString("$prefijo$sinPrefijo", null)?.let { return it }
            val normSin = sinPrefijo.replace("-", "").trim().lowercase()
            prefs.getString("$prefijo$normSin", null)?.let { return it }
        } else {
            val conPrefijo = "invitado-local-$usuarioId"
            prefs.getString("$prefijo$conPrefijo", null)?.let { return it }
            prefs.getString("${prefijo}invitado-local-$norm", null)?.let { return it }
        }
        return null
    }

    override fun obtenerClavePublicaPropia(usuarioId: String): String {
        synchronized(lockClaves) {
            val clavePublicaExistente = buscarValorNormalizado("pub_", usuarioId)
            if (clavePublicaExistente != null) {
                return clavePublicaExistente
            }

            val kpg = KeyPairGenerator.getInstance(ALGORITMO_EC)
            try {
                kpg.initialize(ECGenParameterSpec(CURVA_EC), secureRandom)
            } catch (_: Exception) {
                kpg.initialize(256, secureRandom)
            }

            val parClaves = kpg.generateKeyPair()
            val pubBase64 = Base64.getEncoder().encodeToString(parClaves.public.encoded)
            val privBase64 = Base64.getEncoder().encodeToString(parClaves.private.encoded)

            prefs.edit()
                .putString("pub_$usuarioId", pubBase64)
                .putString("priv_$usuarioId", privBase64)
                .commit()

            return pubBase64
        }
    }

    private fun obtenerClavePrivadaExistente(usuarioId: String): PrivateKey? {
        val privBase64 = synchronized(lockClaves) { buscarValorNormalizado("priv_", usuarioId) } ?: return null
        val bytes = Base64.getDecoder().decode(privBase64)
        val keyFactory = KeyFactory.getInstance(ALGORITMO_EC)
        return keyFactory.generatePrivate(PKCS8EncodedKeySpec(bytes))
    }

    private fun obtenerClavePrivadaPropia(usuarioId: String): PrivateKey? {
        obtenerClavePublicaPropia(usuarioId)
        return obtenerClavePrivadaExistente(usuarioId)
    }

    private fun decodificarClavePublica(clavePublicaBase64: String): PublicKey {
        val bytes = Base64.getDecoder().decode(clavePublicaBase64)
        val keyFactory = KeyFactory.getInstance(ALGORITMO_EC)
        return keyFactory.generatePublic(X509EncodedKeySpec(bytes))
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, len: Int = 32): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)

        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(info)
        mac.update(0x01.toByte())
        return mac.doFinal().copyOf(len)
    }

    private fun derivarClaveAes(
        miClavePrivada: PrivateKey,
        clavePublicaContraparte: PublicKey,
        miClavePublicaBase64: String,
        clavePublicaContraparteBase64: String,
        esV4: Boolean = true
    ): SecretKeySpec {
        val keyAgreement = KeyAgreement.getInstance(ALGORITMO_ACUERDO)
        keyAgreement.init(miClavePrivada)
        keyAgreement.doPhase(clavePublicaContraparte, true)
        val sharedSecret = keyAgreement.generateSecret()

        // Salt = SHA-256 de las dos claves públicas ordenadas lexicográficamente
        val (primera, segunda) = if (miClavePublicaBase64 < clavePublicaContraparteBase64) {
            Pair(miClavePublicaBase64, clavePublicaContraparteBase64)
        } else {
            Pair(clavePublicaContraparteBase64, miClavePublicaBase64)
        }
        val salt = MessageDigest.getInstance("SHA-256").digest("$primera|$segunda".toByteArray(Charsets.UTF_8))
        val infoString = if (esV4) "arete-e2ee-v4" else "antired-e2ee-v3"
        val info = infoString.toByteArray(Charsets.UTF_8)

        val aesKeyBytes = hkdfSha256(sharedSecret, salt, info, len = 32)
        return SecretKeySpec(aesKeyBytes, "AES")
    }

    override fun cifrar(
        textoPlano: String,
        clavePublicaDestinatarioBase64: String,
        miUsuarioId: String,
        destinatarioId: String,
        chatId: String
    ): String {
        try {
            val miPrivada = obtenerClavePrivadaPropia(miUsuarioId)
                ?: throw CifradoE2eeException("Clave privada local no disponible")
            val miPublicaBase64 = obtenerClavePublicaPropia(miUsuarioId)
            val publicaDestino = decodificarClavePublica(clavePublicaDestinatarioBase64)

            val esV4 = chatId.isNotBlank()
            val secretKey = derivarClaveAes(
                miClavePrivada = miPrivada,
                clavePublicaContraparte = publicaDestino,
                miClavePublicaBase64 = miPublicaBase64,
                clavePublicaContraparteBase64 = clavePublicaDestinatarioBase64,
                esV4 = esV4
            )

            val iv = ByteArray(GCM_IV_LENGTH).also { secureRandom.nextBytes(it) }
            val cipher = Cipher.getInstance(ALGORITMO_AES_GCM)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH, iv))

            val aad = if (chatId.isNotBlank()) {
                "$miUsuarioId|$destinatarioId|$chatId"
            } else {
                "$miUsuarioId|$destinatarioId"
            }.toByteArray(Charsets.UTF_8)
            cipher.updateAAD(aad)

            val cipherBytes = cipher.doFinal(textoPlano.toByteArray(Charsets.UTF_8))

            val ivBase64 = Base64.getEncoder().encodeToString(iv)
            val cipherBase64 = Base64.getEncoder().encodeToString(cipherBytes)
            return if (chatId.isNotBlank()) {
                "$PREFIX_E2EE_V4$chatId:$ivBase64:$cipherBase64"
            } else {
                "$PREFIX_E2EE_V3$ivBase64:$cipherBase64"
            }
        } catch (e: CifradoE2eeException) {
            throw e
        } catch (e: Exception) {
            throw CifradoE2eeException("No se pudo cifrar el mensaje: ${e.message}", e)
        }
    }

    private fun parsearV4DesdeDerecha(textoSinPrefijo: String): Triple<String, String, String>? {
        val ultimoSep = textoSinPrefijo.lastIndexOf(':')
        if (ultimoSep <= 0 || ultimoSep == textoSinPrefijo.lastIndex) return null
        val penultimoSep = textoSinPrefijo.lastIndexOf(':', ultimoSep - 1)
        if (penultimoSep < 0) return null
        val aadChatId = textoSinPrefijo.substring(0, penultimoSep)
        val ivB64 = textoSinPrefijo.substring(penultimoSep + 1, ultimoSep)
        val cipherB64 = textoSinPrefijo.substring(ultimoSep + 1)
        return Triple(aadChatId, ivB64, cipherB64)
    }

    override fun descifrar(
        textoCifrado: String,
        clavePublicaContraparteBase64: String,
        miUsuarioId: String,
        remitenteOriginalId: String,
        destinatarioOriginalId: String,
        chatId: String
    ): String {
        if (!esCifrado(textoCifrado)) {
            if (textoCifrado.startsWith(PREFIX_E2EE_V4) || textoCifrado.startsWith(PREFIX_E2EE_V3)) {
                return "[🔒 Mensaje cifrado - Formato inválido]"
            }
            return textoCifrado
        }

        return runCatching {
            val miPrivada = obtenerClavePrivadaPropia(miUsuarioId)
                ?: return "[🔒 Mensaje cifrado - Clave local no disponible]"
            val miPublicaBase64 = obtenerClavePublicaPropia(miUsuarioId)
            val publicaContraparte = decodificarClavePublica(clavePublicaContraparteBase64)

            val esV4 = textoCifrado.startsWith(PREFIX_E2EE_V4)
            val secretKey = derivarClaveAes(
                miClavePrivada = miPrivada,
                clavePublicaContraparte = publicaContraparte,
                miClavePublicaBase64 = miPublicaBase64,
                clavePublicaContraparteBase64 = clavePublicaContraparteBase64,
                esV4 = esV4
            )

            val aadChatId: String
            val ivB64: String
            val cipherB64: String
            if (esV4) {
                val parsed = parsearV4DesdeDerecha(textoCifrado.removePrefix(PREFIX_E2EE_V4))
                    ?: return "[🔒 Mensaje cifrado - Formato inválido]"
                aadChatId = parsed.first
                ivB64 = parsed.second
                cipherB64 = parsed.third
            } else {
                val partes = textoCifrado.removePrefix(PREFIX_E2EE_V3).split(":")
                if (partes.size != 2) return "[🔒 Mensaje cifrado - Formato inválido]"
                aadChatId = ""
                ivB64 = partes[0]
                cipherB64 = partes[1]
            }

            // H-09: En formato v4, validar que el chatId del payload coincida con el chatId de la conversación actual
            if (esV4 && chatId.isNotBlank() && aadChatId != chatId) {
                Log.w(TAG, "Rechazado descifrado E2EE v4: chatId de AAD '$aadChatId' no coincide con el chatId esperado '$chatId'")
                return "[🔒 Mensaje cifrado para otra conversación]"
            }

            val iv = Base64.getDecoder().decode(ivB64)
            val cipherBytes = Base64.getDecoder().decode(cipherB64)

            val cipher = Cipher.getInstance(ALGORITMO_AES_GCM)
            val gcmSpec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, gcmSpec)

            val destinoAAD = destinatarioOriginalId.ifBlank { miUsuarioId }
            val aadString = if (esV4) {
                "$remitenteOriginalId|$destinoAAD|$aadChatId"
            } else {
                "$remitenteOriginalId|$destinoAAD"
            }
            cipher.updateAAD(aadString.toByteArray(Charsets.UTF_8))

            val plainBytes = cipher.doFinal(cipherBytes)
            String(plainBytes, Charsets.UTF_8)
        }.getOrElse {
            "[🔒 Mensaje cifrado E2EE]"
        }
    }

    override fun esCifrado(contenido: String): Boolean {
        if (contenido.startsWith(PREFIX_E2EE_V4)) {
            val parsed = parsearV4DesdeDerecha(contenido.removePrefix(PREFIX_E2EE_V4)) ?: return false
            return parsed.second.isNotEmpty() && parsed.third.isNotEmpty() &&
                    BASE64_REGEX.matches(parsed.second) && BASE64_REGEX.matches(parsed.third)
        }
        if (contenido.startsWith(PREFIX_E2EE_V3)) {
            val payload = contenido.removePrefix(PREFIX_E2EE_V3)
            val partes = payload.split(":")
            if (partes.size != 2) return false
            return partes[0].isNotEmpty() && partes[1].isNotEmpty() &&
                    BASE64_REGEX.matches(partes[0]) && BASE64_REGEX.matches(partes[1])
        }
        return false
    }

    override fun cifrarAnonimo(
        datos: ByteArray,
        clavePublicaDestinatarioBase64: String,
        aad: ByteArray
    ): ByteArray {
        val kpg = KeyPairGenerator.getInstance(ALGORITMO_EC)
        try {
            kpg.initialize(ECGenParameterSpec(CURVA_EC), secureRandom)
        } catch (_: Exception) {
            kpg.initialize(256, secureRandom)
        }
        val efimera = kpg.generateKeyPair()
        val epkBytes = efimera.public.encoded
        val pubDestino = decodificarClavePublica(clavePublicaDestinatarioBase64)

        val ka = KeyAgreement.getInstance(ALGORITMO_ACUERDO)
        ka.init(efimera.private)
        ka.doPhase(pubDestino, true)
        val sharedSecret = ka.generateSecret()

        val salt = MessageDigest.getInstance("SHA-256").digest(epkBytes)
        val info = "arete-relay-anon-v2".toByteArray(Charsets.UTF_8)
        val aesKeyBytes = hkdfSha256(sharedSecret, salt, info, len = 32)
        val secretKey = SecretKeySpec(aesKeyBytes, "AES")

        val iv = ByteArray(GCM_IV_LENGTH).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(ALGORITMO_AES_GCM)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH, iv))
        cipher.updateAAD(epkBytes + aad)
        val ct = cipher.doFinal(datos)

        return java.nio.ByteBuffer.allocate(2 + epkBytes.size + iv.size + ct.size)
            .putShort(epkBytes.size.toShort())
            .put(epkBytes)
            .put(iv)
            .put(ct)
            .array()
    }

    override fun descifrarAnonimo(
        sobreBytes: ByteArray,
        misUsuariosIds: List<String>,
        aad: ByteArray
    ): ByteArray? {
        if (sobreBytes.size < 2 + GCM_IV_LENGTH + 16) return null
        val buf = java.nio.ByteBuffer.wrap(sobreBytes)
        val epkLen = buf.short.toInt() and 0xFFFF
        if (epkLen <= 0 || epkLen > 512 || sobreBytes.size < 2 + epkLen + GCM_IV_LENGTH + 16) return null
        val epkBytes = ByteArray(epkLen)
        buf.get(epkBytes)
        val iv = ByteArray(GCM_IV_LENGTH)
        buf.get(iv)
        val ct = ByteArray(buf.remaining())
        buf.get(ct)

        val epk = runCatching {
            KeyFactory.getInstance(ALGORITMO_EC).generatePublic(X509EncodedKeySpec(epkBytes))
        }.getOrNull() ?: return null

        val salt = MessageDigest.getInstance("SHA-256").digest(epkBytes)
        val info = "arete-relay-anon-v2".toByteArray(Charsets.UTF_8)

        for (uid in misUsuariosIds.distinct()) {
            if (uid.isBlank()) continue
            val miPrivada = runCatching { obtenerClavePrivadaExistente(uid) }.getOrNull() ?: continue
            val descifrado = runCatching {
                val ka = KeyAgreement.getInstance(ALGORITMO_ACUERDO)
                ka.init(miPrivada)
                ka.doPhase(epk, true)
                val sharedSecret = ka.generateSecret()
                val aesKeyBytes = hkdfSha256(sharedSecret, salt, info, len = 32)
                val cipher = Cipher.getInstance(ALGORITMO_AES_GCM)
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKeyBytes, "AES"), GCMParameterSpec(GCM_TAG_LENGTH, iv))
                cipher.updateAAD(epkBytes + aad)
                cipher.doFinal(ct)
            }.getOrNull()
            if (descifrado != null) return descifrado
        }
        return null
    }
}
