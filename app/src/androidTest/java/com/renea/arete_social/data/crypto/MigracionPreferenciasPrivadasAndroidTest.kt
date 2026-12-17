package com.renea.arete_social.data.crypto

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.renea.arete_social.data.local.prefs.MigracionPreferenciasPrivadas
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigracionPreferenciasPrivadasAndroidTest {
    @Test
    fun copiaConKeystoreYRetiraElXmlEnClaro() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val nombre = "ar_privada_prueba_${UUID.randomUUID()}"
        val valor = "contenido-sintetico-${UUID.randomUUID()}"
        val directorio = File(contexto.dataDir, "shared_prefs")
        try {
            val preferencias = contexto.getSharedPreferences(nombre, Context.MODE_PRIVATE)
            assertTrue(preferencias.edit().putString("publicacion", valor).commit())
            val cifradas = MigracionPreferenciasPrivadas.abrir(contexto, nombre)
            assertEquals(valor, cifradas.getString("publicacion", null))
            assertFalse(File(directorio, "$nombre.xml").exists())
            val xml = File(directorio, "${nombre}_cifrado_v1.xml").readText()
            assertFalse(xml.contains("publicacion"))
            assertFalse(xml.contains(valor))
            assertEquals(valor, MigracionPreferenciasPrivadas.abrir(contexto, nombre).getString("publicacion", null))
        } finally {
            contexto.deleteSharedPreferences(nombre)
            contexto.deleteSharedPreferences("${nombre}_cifrado_v1")
        }
    }
}
