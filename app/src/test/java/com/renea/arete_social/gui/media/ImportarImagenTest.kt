package com.renea.arete_social.gui.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImportarImagenTest {
    @Test
    fun normalizaExifReduceResolucionYCumpleElPresupuesto() = runTest {
        val bitmap = Bitmap.createBitmap(640, 320, Bitmap.Config.ARGB_8888)
        val jpeg = try {
            ByteArrayOutputStream().use { salida ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, salida))
                salida.toByteArray()
            }
        } finally { bitmap.recycle() }
        // Segmento EXIF TIFF big endian con orientación 6 (giro de 90 grados).
        val exif = byteArrayOf(
            0xff.toByte(), 0xe1.toByte(), 0, 34, 69, 120, 105, 102, 0, 0,
            77, 77, 0, 42, 0, 0, 0, 8, 0, 1, 1, 18, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0
        )
        val girada = jpeg.copyOfRange(0, 2) + exif + jpeg.copyOfRange(2, jpeg.size)
        val resultado = ImportarImagen.jpeg(lado = 240, maxBytes = 4_096) { girada.inputStream() }
        val opciones = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(resultado, 0, resultado.size, opciones)
        assertEquals(120, opciones.outWidth)
        assertEquals(240, opciones.outHeight)
        assertTrue(resultado.size <= 4_096)
    }

    @Test
    fun rechazaLosBytesQueNoSonUnaImagen() = runTest {
        val error = runCatching {
            ImportarImagen.jpeg(lado = 240, maxBytes = 4_096) { byteArrayOf(1, 2, 3).inputStream() }
        }.exceptionOrNull()
        assertEquals("La imagen no es válida.", error?.message)
    }
}
