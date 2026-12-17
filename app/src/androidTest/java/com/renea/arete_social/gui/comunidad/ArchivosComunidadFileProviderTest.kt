package com.renea.arete_social.gui.comunidad

import android.content.Intent
import android.provider.OpenableColumns
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.renea.arete_social.feature.comunidades.ArchivoComunidad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ArchivosComunidadFileProviderTest {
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
