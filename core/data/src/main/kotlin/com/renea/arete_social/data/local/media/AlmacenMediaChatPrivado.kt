package com.renea.arete_social.data.local.media

import android.content.Context
import java.io.File

/**
 * Almacenamiento privado en reposo para adjuntos multimedia del chat.
 * Guarda los archivos cifrados bajo `filesDir/chat_media_privada/` (excluido de backups,
 * sin indexar en MediaStore ni en cachés públicas).
 */
class AlmacenMediaChatPrivado(context: Context) {
    private val app = context.applicationContext
    private val directorio: File by lazy {
        File(app.filesDir, DIR_PRIVADO).apply { mkdirs() }
    }
    private val directorioParciales: File by lazy {
        File(directorio, "parciales").apply { mkdirs() }
    }
    private val cifradorLocal by lazy { CifradoFotosBitacora(app) }

    fun validarId(attachmentId: String): Boolean = SAFE_ID_REGEX.matches(attachmentId)

    fun archivoCifradoEnvio(attachmentId: String): File {
        require(validarId(attachmentId)) { "ID de adjunto inválido." }
        return File(directorio, "$attachmentId.enc")
    }

    fun archivoFotoLocal(attachmentId: String): File {
        require(validarId(attachmentId)) { "ID de adjunto inválido." }
        return File(directorio, "$attachmentId.img.cif")
    }

    fun archivoVideoLocal(attachmentId: String): File {
        require(validarId(attachmentId)) { "ID de adjunto inválido." }
        return File(directorio, "$attachmentId.vid.enc")
    }

    fun archivoParcial(attachmentId: String): File {
        require(validarId(attachmentId)) { "ID de adjunto inválido." }
        return File(directorioParciales, "$attachmentId.part.cif")
    }

    fun guardarPayloadTransporte(attachmentId: String, cipherBytes: ByteArray) {
        val destino = archivoCifradoEnvio(attachmentId)
        cifradorLocal.guardar(destino, "chat-tx/$attachmentId", cipherBytes)
    }

    fun leerPayloadTransporte(attachmentId: String): ByteArray? {
        val archivo = archivoCifradoEnvio(attachmentId)
        if (!archivo.isFile) return null
        return runCatching {
            cifradorLocal.leer("chat-tx/$attachmentId", archivo.readBytes())
        }.getOrNull()
    }

    fun guardarFotoDescifradaEnReposo(attachmentId: String, plainJpeg: ByteArray) {
        val destino = archivoFotoLocal(attachmentId)
        cifradorLocal.guardar(destino, "chat-img/$attachmentId", plainJpeg)
    }

    fun leerFotoLocal(attachmentId: String): ByteArray? {
        val archivo = archivoFotoLocal(attachmentId)
        if (!archivo.isFile) return null
        return runCatching {
            cifradorLocal.leer("chat-img/$attachmentId", archivo.readBytes())
        }.getOrNull()
    }

    fun tieneFotoLocal(attachmentId: String): Boolean =
        validarId(attachmentId) && archivoFotoLocal(attachmentId).isFile

    fun tieneVideoLocal(attachmentId: String): Boolean =
        validarId(attachmentId) && archivoVideoLocal(attachmentId).isFile

    fun eliminarAdjunto(attachmentId: String) {
        if (!validarId(attachmentId)) return
        archivoCifradoEnvio(attachmentId).delete()
        archivoFotoLocal(attachmentId).delete()
        archivoVideoLocal(attachmentId).delete()
        val parcial = archivoParcial(attachmentId)
        parcial.delete()
        File("${parcial.path}.meta").delete()
    }

    fun limpiarParcialesHuerfanos() {
        directorioParciales.listFiles()?.forEach { it.delete() }
    }

    companion object {
        const val DIR_PRIVADO = "chat_media_privada"
        private val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_-]{1,64}$")
    }
}
