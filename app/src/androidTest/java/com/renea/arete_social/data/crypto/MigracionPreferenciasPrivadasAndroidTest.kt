package com.renea.arete_social.data.crypto

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.renea.arete_social.data.local.prefs.MigracionPreferenciasPrivadas
import com.renea.arete_social.data.local.perfil.CachePerfilLocal
import com.renea.arete_social.data.local.perfil.CacheUsuariosLocal
import com.renea.arete_social.domain.model.SnapshotPerfil
import com.renea.arete_social.domain.model.Usuario
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigracionPreferenciasPrivadasAndroidTest {
    @Test
    fun migraUsuariosSinPerderLaPrivacidadDelPerfil() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val nombre = "ar_cache_usuarios_prueba_${UUID.randomUUID()}"
        val usuario = Usuario(id = "a", nombre = "usuario-${UUID.randomUUID()}", perfilPrivado = true)
        val directorio = File(contexto.dataDir, "shared_prefs")
        try {
            val anteriores = contexto.getSharedPreferences(nombre, Context.MODE_PRIVATE)
            CacheUsuariosLocal(anteriores).guardar(usuario)
            assertTrue(anteriores.edit().commit())

            val migrada = CacheUsuariosLocal(MigracionPreferenciasPrivadas.abrir(contexto, nombre))
            assertEquals(usuario, migrada.obtener(usuario.id))
            assertFalse(File(directorio, "$nombre.xml").exists())
            assertFalse(File(directorio, "${nombre}_cifrado_v1.xml").readText().contains(usuario.nombre))
        } finally {
            contexto.deleteSharedPreferences(nombre)
            contexto.deleteSharedPreferences("${nombre}_cifrado_v1")
        }
    }

    @Test
    fun migraLaCacheDePerfilYConservaLasCopiasPorCuenta() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val nombre = "ar_cache_perfil_prueba_${UUID.randomUUID()}"
        val nombrePerfil = "perfil-sintetico-${UUID.randomUUID()}"
        val nombreRecibido = "recibido-sintetico-${UUID.randomUUID()}"
        val directorio = File(contexto.dataDir, "shared_prefs")
        var cuenta = "a"
        try {
            val anteriores = contexto.getSharedPreferences(nombre, Context.MODE_PRIVATE)
            val cache = CachePerfilLocal(anteriores, cuentaRecibidosProveedor = { cuenta })
            assertTrue(cache.actualizarMiPerfil("a", nombrePerfil, "", privado = true))
            assertTrue(cache.guardarRecibido(SnapshotPerfil(usuarioId = "par", nombre = nombreRecibido), "a"))
            assertTrue(anteriores.edit().commit())

            val cifradas = MigracionPreferenciasPrivadas.abrir(contexto, nombre)
            val migrada = CachePerfilLocal(cifradas, cuentaRecibidosProveedor = { cuenta })
            assertEquals(nombrePerfil, migrada.miSnapshot("a")?.nombre)
            assertEquals(nombreRecibido, migrada.recibido("par")?.nombre)
            cuenta = "b"
            assertNull(migrada.recibido("par"))
            assertFalse(File(directorio, "$nombre.xml").exists())
            val xml = File(directorio, "${nombre}_cifrado_v1.xml").readText()
            assertFalse(xml.contains(nombrePerfil))
            assertFalse(xml.contains(nombreRecibido))
        } finally {
            contexto.deleteSharedPreferences(nombre)
            contexto.deleteSharedPreferences("${nombre}_cifrado_v1")
        }
    }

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
