package com.renea.arete_social.data.local.media

import android.content.Context
import android.util.Base64
import com.google.crypto.tink.BinaryKeysetReader
import com.google.crypto.tink.BinaryKeysetWriter
import com.google.crypto.tink.CleartextKeysetHandle
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.StreamingAead
import com.google.crypto.tink.streamingaead.StreamingAeadConfig
import com.renea.arete_social.data.local.prefs.PreferenciasCifradasFactory
import com.renea.arete_social.domain.model.ArchivoComunidad
import com.renea.arete_social.domain.util.toHex
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.security.GeneralSecurityException
import java.security.MessageDigest

/** Almacena archivos completos. Los parciales reanudables viven en el gestor de transferencia. */
class AlmacenArchivosComunidad(contexto: Context) {
    private val app = contexto.applicationContext
    private val cifrado by lazy { abrirCifrado(app) }

    fun rutaLocal(archivo: ArchivoComunidad): File? = rutaLocal(app, archivo)

    fun preparar(destino: File, origen: InputStream, tamano: Long, sha256: String): File {
        require(tamano in 0..ArchivoComunidad.MAX_BYTES.toLong())
        val temporal = File.createTempFile("archivo-cifrado-", ".tmp", destino.parentFile)
        try {
            temporal.outputStream().use { salida ->
                cifrado.newEncryptingStream(salida, alcance(destino)).use { protegido ->
                    if (copiarHasta(origen, protegido, tamano) != tamano) throw IOException("Tamaño de archivo incorrecto.")
                }
            }
            RandomAccessFile(temporal, "rw").use { it.fd.sync() }
            temporal.inputStream().use { protegido ->
                cifrado.newDecryptingStream(protegido, alcance(destino)).use { entrada ->
                    verificar(entrada, tamano, sha256)
                }
            }
            return temporal
        } catch (e: Exception) {
            temporal.delete()
            if (e is GeneralSecurityException) throw IOException("No se pudo cifrar el archivo.", e)
            throw e
        }
    }

    private fun verificar(entrada: InputStream, tamano: Long, sha256: String) {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(TAMANO_BUFFER)
        var total = 0L
        while (true) {
            val n = entrada.read(buffer)
            if (n < 0) break
            total += n
            if (total > tamano) throw IOException("Tamaño de archivo incorrecto.")
            digest.update(buffer, 0, n)
        }
        if (total != tamano || digest.digest().toHex() != sha256) {
            throw IOException("La copia cifrada no coincide con el descriptor.")
        }
    }

    fun abrir(archivo: File): SeekableByteChannel {
        val entrada = archivo.inputStream().channel
        if (!archivo.name.endsWith(ArchivoComunidad.SUFIJO_CIFRADO_LOCAL)) return entrada
        return try {
            cifrado.newSeekableDecryptingChannel(entrada, alcance(archivo)).apply {
                // Tink autentica el primer segmento y determina el tamaño al leer por primera vez.
                read(ByteBuffer.allocate(1))
                position(0)
            }
        } catch (e: Exception) {
            entrada.close()
            if (e is GeneralSecurityException) throw IOException("No se pudo abrir el archivo cifrado.", e)
            throw e
        }
    }

    private fun alcance(archivo: File): ByteArray =
        "${archivo.parentFile?.name}/${archivo.name}".toByteArray(Charsets.UTF_8)

    companion object {
        private const val TAMANO_BUFFER = 64 * 1024
        private const val PREFERENCIAS = "arete_claves_archivos_comunidad"
        private const val CLAVE = "archivos_v1"
        private val ID = Regex("[a-zA-Z0-9_-]{1,64}")

        fun rutaLocal(contexto: Context, archivo: ArchivoComunidad): File? {
            if (!ID.matches(archivo.comunidadId) || !ID.matches(archivo.id)) return null
            return runCatching {
                val directorio = File(contexto.filesDir.canonicalFile, "media/comunidades/${archivo.comunidadId}")
                val local = File(archivo.url)
                if (!local.isAbsolute || directorio.canonicalFile != directorio) return null
                local.canonicalFile.takeIf {
                    it.parentFile == directorio && it.isFile && archivo.esNombreLocal(it.name)
                }
            }.getOrNull()
        }

        @Synchronized
        private fun abrirCifrado(contexto: Context): StreamingAead {
            StreamingAeadConfig.register()
            val prefs = PreferenciasCifradasFactory.abrir(contexto, PREFERENCIAS)
            val guardada = prefs.getString(CLAVE, null)
            val handle = if (guardada != null) {
                CleartextKeysetHandle.read(BinaryKeysetReader.withBytes(Base64.decode(guardada, Base64.NO_WRAP)))
            } else {
                val nueva = KeysetHandle.generateNew(KeyTemplates.get("AES256_GCM_HKDF_4KB"))
                val serializada = ByteArrayOutputStream().use { salida ->
                    CleartextKeysetHandle.write(nueva, BinaryKeysetWriter.withOutputStream(salida))
                    Base64.encodeToString(salida.toByteArray(), Base64.NO_WRAP)
                }
                if (!prefs.edit().putString(CLAVE, serializada).commit()) {
                    prefs.edit().remove(CLAVE).commit()
                    throw IOException("No se pudo guardar la clave de archivos comunitarios.")
                }
                nueva
            }
            return handle.getPrimitive(StreamingAead::class.java)
        }

        private fun copiarHasta(origen: InputStream, destino: java.io.OutputStream, limite: Long): Long {
            val buffer = ByteArray(TAMANO_BUFFER)
            var total = 0L
            while (true) {
                val n = origen.read(buffer)
                if (n < 0) return total
                total += n
                if (total > limite) throw IOException("Tamaño de archivo incorrecto.")
                destino.write(buffer, 0, n)
            }
        }
    }
}
