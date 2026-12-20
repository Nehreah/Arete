package com.renea.arete_social.data.local.media

import android.content.Context
import androidx.security.crypto.MasterKey
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class CifradoFotosBitacora(private val contexto: Context) {
    private val clave: SecretKey by lazy {
        MasterKey.Builder(contexto, ALIAS)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        keystore.getKey(ALIAS, null) as? SecretKey ?: throw IOException("Clave de Bitácora no disponible.")
    }

    fun guardar(destino: File, alcance: String, bytes: ByteArray) {
        val protegido = sellar(alcance, bytes)
        val temporal = File.createTempFile("foto-bitacora-", ".tmp", destino.parentFile)
        try {
            FileOutputStream(temporal).use {
                it.write(protegido)
                it.fd.sync()
            }
            if (!leer(alcance, temporal.readBytes()).contentEquals(bytes)) {
                throw IOException("No se pudo verificar la foto cifrada.")
            }
            Files.move(temporal.toPath(), destino.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temporal.delete()
        }
    }

    fun sellar(alcance: String, bytes: ByteArray): ByteArray {
        val cifrador = Cipher.getInstance(ALGORITMO)
        cifrador.init(Cipher.ENCRYPT_MODE, clave)
        cifrador.updateAAD(alcance.toByteArray(Charsets.UTF_8))
        val iv = cifrador.iv
        check(iv.size == IV_BYTES)
        return CABECERA + iv + cifrador.doFinal(bytes)
    }

    fun leer(alcance: String, bytes: ByteArray): ByteArray {
        require(esCifrado(bytes) && bytes.size > SOBRECARGA)
        val cifrador = Cipher.getInstance(ALGORITMO)
        val iv = GCMParameterSpec(TAG_BYTES * 8, bytes, CABECERA.size, IV_BYTES)
        cifrador.init(Cipher.DECRYPT_MODE, clave, iv)
        cifrador.updateAAD(alcance.toByteArray(Charsets.UTF_8))
        val inicio = CABECERA.size + IV_BYTES
        return cifrador.doFinal(bytes, inicio, bytes.size - inicio)
    }

    companion object {
        private const val ALIAS = "arete_fotos_bitacora_v1"
        private const val ALGORITMO = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        private val CABECERA = "ARETEBF1".toByteArray(Charsets.US_ASCII)
        val SOBRECARGA: Int get() = CABECERA.size + IV_BYTES + TAG_BYTES

        fun esCifrado(bytes: ByteArray): Boolean =
            bytes.size >= CABECERA.size && CABECERA.indices.all { bytes[it] == CABECERA[it] }

        fun esArchivoCifrado(archivo: File): Boolean {
            if (archivo.length() < CABECERA.size) return false
            val cabecera = ByteArray(CABECERA.size)
            DataInputStream(archivo.inputStream()).use { it.readFully(cabecera) }
            return esCifrado(cabecera)
        }
    }
}
