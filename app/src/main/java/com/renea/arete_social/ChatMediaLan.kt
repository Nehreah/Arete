package com.renea.arete_social

import android.media.MediaDataSource
import android.net.Uri
import kotlinx.coroutines.flow.StateFlow

sealed interface EstadoMediaChat {
    data object Preparando : EstadoMediaChat
    data object PendienteLan : EstadoMediaChat
    data class Descargando(val recibidos: Int, val total: Int) : EstadoMediaChat {
        val progreso: Float get() = if (total > 0) (recibidos.toFloat() / total).coerceIn(0f, 1f) else 0f
    }
    data object Verificada : EstadoMediaChat
    data class Error(val mensaje: String) : EstadoMediaChat
    data object Cancelada : EstadoMediaChat
}

data class AdjuntoPreparado(
    val attachmentId: String,
    val mime: String,
    val bytesPlain: Long,
    val sha256Plain: String,
    val sha256Cipher: String,
    val width: Int,
    val height: Int,
    val cekBase64: String,
    val duracionMs: Long? = null,
    val esVideo: Boolean = false
)

interface ChatMediaLan {
    companion object {
        const val MAX_VIDEO_BYTES = 25 * 1024 * 1024L
        const val MAX_VIDEO_DURACION_MS = 30_000L
    }

    val estados: StateFlow<Map<String, EstadoMediaChat>>
    fun miUsuarioIdActual(): String?
    fun tieneFotoLocal(attachmentId: String): Boolean
    fun tieneVideoLocal(attachmentId: String): Boolean
    fun leerFotoLocal(attachmentId: String): ByteArray?
    fun cancelarYLimpiar(attachmentId: String)

    suspend fun prepararFotoParaEnvio(
        chatId: String, remitenteId: String, destinatarioId: String?,
        jpegPlainBytes: ByteArray, width: Int, height: Int
    ): AdjuntoPreparado

    suspend fun prepararVideoParaEnvio(
        uri: Uri, chatId: String, remitenteId: String, destinatarioId: String?
    ): AdjuntoPreparado

    fun abrirVideoDataSource(
        attachmentId: String, chatId: String, remitenteId: String, cekBase64: String, tamanoPlain: Long
    ): MediaDataSource?

    fun solicitarDescarga(
        attachmentId: String, chatId: String, remitenteId: String, cekBase64: String?,
        sha256Plain: String, sha256Cipher: String?, bytesPlain: Long, esVideo: Boolean = false
    )
}
