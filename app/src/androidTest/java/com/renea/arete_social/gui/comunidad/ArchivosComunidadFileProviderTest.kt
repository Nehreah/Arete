package com.renea.arete_social.gui.comunidad

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.renea.arete_social.domain.model.ArchivoComunidad
import com.renea.arete_social.data.local.media.AlmacenArchivosComunidad
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ArchivosComunidadFileProviderTest {
    @Test
    fun abreUnArchivoCifradoEnElDesplazamientoSolicitadoSinExportarOtraCopia() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val comunidad = UUID.randomUUID().toString()
        val directorio = File(contexto.filesDir, "media/comunidades/$comunidad")
        val local = File(directorio, "prueba.dat.cif")
        val datos = ByteArray(140_000) { (it % 239).toByte() }
        val hash = AlmacenMediaPerfil.calcularHashSha256(datos)
        val almacen = AlmacenArchivosComunidad(contexto)
        try {
            assertTrue(directorio.mkdirs())
            assertThrows(IOException::class.java) {
                almacen.preparar(local, datos.inputStream(), datos.size.toLong(), "0".repeat(64))
            }
            assertEquals(emptyList<File>(), directorio.listFiles().orEmpty().toList())
            val preparado = almacen.preparar(local, datos.inputStream(), datos.size.toLong(), hash)
            Files.move(preparado.toPath(), local.toPath())
            assertFalse(datos.contentEquals(local.readBytes()))
            almacen.abrir(local).use {
                assertEquals(datos.size.toLong(), it.size())
                it.position(65_535)
                val muestra = ByteBuffer.allocate(81)
                while (muestra.hasRemaining()) assertTrue(it.read(muestra) > 0)
                assertArrayEquals(datos.copyOfRange(65_535, 65_535 + 81), muestra.array())
            }

            val archivo = ArchivoComunidad(id = "prueba", comunidadId = comunidad, nombre = "archivo.bin", url = local.absolutePath)
            val uri = requireNotNull(intentAbrirArchivoComunitario(contexto, comunidad, archivo)?.data)
            contexto.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
                assertTrue(it.moveToFirst())
                assertEquals(datos.size.toLong(), it.getLong(0))
            } ?: error("No se pudo consultar el tamaño del archivo")
            val descriptor = requireNotNull(contexto.contentResolver.openFileDescriptor(uri, "r"))
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { entrada ->
                entrada.channel.position(9_000)
                assertArrayEquals(datos.copyOfRange(9_000, datos.size), entrada.readBytes())
            }
            assertThrows(FileNotFoundException::class.java) { contexto.contentResolver.openFileDescriptor(uri, "rw") }
            assertEquals(listOf(local), directorio.listFiles().orEmpty().toList())
        } finally {
            directorio.deleteRecursively()
        }
    }

    @Test
    fun comparteSoloElArchivoSeleccionadoConPermisoDeLectura() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val comunidad = UUID.randomUUID().toString()
        val directorio = File(contexto.filesDir, "media/comunidades/$comunidad")
        val contenido = "Archivo de prueba"
        val local = File(directorio, "prueba.dat")
        val privado = File.createTempFile("arete-prueba", ".dat", contexto.filesDir)
        try {
            assertTrue(directorio.mkdirs())
            local.writeText(contenido)
            val archivo = ArchivoComunidad(
                id = "prueba", comunidadId = comunidad, nombre = "guía.txt",
                url = local.absolutePath, tipoMime = "text/plain"
            )
            val intent = requireNotNull(intentAbrirArchivoComunitario(contexto, comunidad, archivo))
            val uri = requireNotNull(intent.data)
            assertEquals("content", uri.scheme)
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals("text/plain", intent.type)
            assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(0, intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            assertEquals(contenido, contexto.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() })
            contexto.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals("guía.txt", cursor.getString(0))
                } ?: error("El proveedor no devolvió metadatos")

            assertNull(intentAbrirArchivoComunitario(contexto, comunidad, archivo.copy(url = privado.absolutePath)))
            assertNull(intentAbrirArchivoComunitario(contexto, comunidad, archivo.copy(id = "otro")))
            assertNull(intentAbrirArchivoComunitario(contexto, "otra", archivo))
        } finally {
            local.delete()
            directorio.delete()
            privado.delete()
        }
    }
}
