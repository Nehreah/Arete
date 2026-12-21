package com.renea.arete_social.gui.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Looper
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal object ComprimirVideo {

    fun obtenerTamanoBytes(context: Context, uri: Uri): Long = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && cursor.moveToFirst() && !cursor.isNull(idx)) {
                val tam = cursor.getLong(idx)
                if (tam > 0L) return@runCatching tam
            }
        }
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
    }.getOrDefault(-1L)

    fun obtenerDuracionMs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    @OptIn(UnstableApi::class)
    suspend fun comprimir(
        context: Context,
        uri: Uri,
        maxBytes: Long,
        altoObjetivo: Int = 720,
        bitrateBps: Int = 2_200_000
    ): File = withContext(Dispatchers.Main) {
        val dirPrivado = File(context.filesDir, "chat_media_privada/transcode").apply { mkdirs() }
        val salida = File(dirPrivado, "comp_${UUID.randomUUID().toString().replace("-", "").take(16)}.mp4")

        val efectosVideo = listOf(Presentation.createForHeight(altoObjetivo))
        val editedItem = EditedMediaItem.Builder(MediaItem.fromUri(uri))
            .setEffects(Effects(emptyList(), efectosVideo))
            .build()

        val encoderFactory = DefaultEncoderFactory.Builder(context.applicationContext)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(bitrateBps)
                    .build()
            )
            .build()

        try {
            suspendCancellableCoroutine<Unit> { cont ->
                val transformer = Transformer.Builder(context.applicationContext)
                    .setLooper(Looper.getMainLooper())
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setEncoderFactory(encoderFactory)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resume(Unit)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            if (cont.isActive) {
                                cont.resumeWithException(
                                    IOException(exportException.message ?: "No se pudo comprimir el vídeo.", exportException)
                                )
                            }
                        }
                    })
                    .build()

                cont.invokeOnCancellation {
                    runCatching { transformer.cancel() }
                    salida.delete()
                }
                transformer.start(editedItem, salida.absolutePath)
            }
            if (!salida.isFile || salida.length() <= 0L) {
                throw IOException("El archivo comprimido quedó vacío.")
            }
            if (salida.length() > maxBytes) {
                salida.delete()
                throw IOException("Incluso comprimido supera el límite de ${maxBytes / (1024 * 1024)} MB.")
            }
            salida
        } catch (e: Exception) {
            salida.delete()
            throw e
        }
    }
}
