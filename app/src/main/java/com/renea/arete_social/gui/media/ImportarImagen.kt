package com.renea.arete_social.gui.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.coroutineContext

internal object ImportarImagen {
    private const val MAX_ENTRADA = 32 * 1024 * 1024
    private const val MAX_PIXELES = 120_000_000L

    suspend fun bitmap(contexto: Context, uri: Uri, lado: Int): Bitmap = withContext(Dispatchers.IO) {
        decodificar(lado) { contexto.contentResolver.openInputStream(uri) }
    }

    suspend fun jpeg(
        contexto: Context, uri: Uri, lado: Int, maxBytes: Int, calidad: Int = 85
    ): ByteArray = jpeg(lado, maxBytes, calidad) { contexto.contentResolver.openInputStream(uri) }

    suspend fun jpeg(
        lado: Int, maxBytes: Int, calidad: Int = 85, abrir: () -> InputStream?
    ): ByteArray = withContext(Dispatchers.IO) {
        val foto = decodificar(lado, abrir)
        try {
            var anchoMaximo = lado
            while (anchoMaximo >= 192) {
                val escala = minOf(1f, anchoMaximo.toFloat() / maxOf(foto.width, foto.height))
                val reducida = if (escala == 1f) foto else Bitmap.createScaledBitmap(
                    foto, (foto.width * escala).toInt().coerceAtLeast(1),
                    (foto.height * escala).toInt().coerceAtLeast(1), true
                )
                try {
                    val salida = ByteArrayOutputStream()
                    for (nivel in calidad downTo 55 step 10) {
                        salida.reset()
                        if (reducida.compress(Bitmap.CompressFormat.JPEG, nivel, salida) && salida.size() in 1..maxBytes) {
                            return@withContext salida.toByteArray()
                        }
                    }
                } finally {
                    if (reducida !== foto) reducida.recycle()
                }
                anchoMaximo = anchoMaximo * 3 / 4
            }
            throw IOException("No se pudo reducir la imagen al tamaño permitido.")
        } finally { foto.recycle() }
    }

    private suspend fun decodificar(lado: Int, abrir: () -> InputStream?): Bitmap {
        val fuente = abrir()?.use { entrada ->
            val salida = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                coroutineContext.ensureActive()
                val n = entrada.read(buffer)
                if (n < 0) break
                require(salida.size() + n <= MAX_ENTRADA) { "La imagen supera los 32 MiB." }
                salida.write(buffer, 0, n)
            }
            salida.toByteArray()
        } ?: throw IOException("No se pudo abrir la imagen.")
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(fuente, 0, fuente.size, limites)
        require(limites.outWidth > 0 && limites.outHeight > 0) { "La imagen no es válida." }
        require(limites.outWidth.toLong() * limites.outHeight <= MAX_PIXELES) { "La imagen tiene demasiados píxeles." }
        var muestra = 1
        while (maxOf(limites.outWidth, limites.outHeight).toLong() > 2L * lado * muestra) muestra *= 2
        val opciones = BitmapFactory.Options().apply { inSampleSize = muestra }
        val original = BitmapFactory.decodeByteArray(fuente, 0, fuente.size, opciones)
            ?: throw IOException("No se pudo decodificar la imagen.")
        val exif = try {
            ExifInterface(fuente.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: IOException) { ExifInterface.ORIENTATION_NORMAL }
        val matriz = Matrix()
        when (exif) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matriz.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matriz.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matriz.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matriz.setRotate(90f); matriz.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matriz.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matriz.setRotate(-90f); matriz.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matriz.setRotate(-90f)
        }
        val escala = minOf(1f, lado.toFloat() / maxOf(original.width, original.height))
        matriz.postScale(escala, escala)
        return Bitmap.createBitmap(original, 0, 0, original.width, original.height, matriz, true).also {
            if (it !== original) original.recycle()
        }
    }
}
