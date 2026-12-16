package com.renea.arete_social.feature.auth

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import com.renea.arete_social.testutils.FakeSharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class GestorPerfilEfemeroTest {
    @After fun cerrarSesion() = GestorPerfilEfemero.limpiar()

    @Test fun `migra solo el autor de la cuenta y no recupera borrados al volver a entrar`() {
        val app = RuntimeEnvironment.getApplication()
        val legado = app.getSharedPreferences("antired_perfil_efemero_prefs_invitado", Context.MODE_PRIVATE)
        val claves = JSONArray()
            .put(publicacion("a-antigua", "cuenta-a"))
            .put(publicacion("b-antigua", "cuenta-b"))
            .put(publicacion("no-atribuible", ""))
        legado.edit().putString("publicaciones_semanales_json", claves.toString()).commit()

        GestorPerfilEfemero.inicializar(app, "cuenta-a")
        assertEquals(listOf("a-antigua"), GestorPerfilEfemero.publicaciones.value.map { it.id })
        assertNull(GestorPerfilEfemero.agregarPublicacionTexto("cuenta-b", "B", "Otra cuenta"))
        val nueva = requireNotNull(GestorPerfilEfemero.agregarPublicacionTexto("cuenta-a", "A", "Nota nueva"))
        assertTrue(GestorPerfilEfemero.eliminarPublicacion("a-antigua", "cuenta-a"))
        GestorPerfilEfemero.limpiar()
        assertTrue(GestorPerfilEfemero.publicaciones.value.isEmpty())
        assertNull(GestorPerfilEfemero.agregarPublicacionTexto("cuenta-a", "A", "Sesión inactiva"))

        GestorPerfilEfemero.inicializar(app, "cuenta-b")
        assertEquals(listOf("b-antigua"), GestorPerfilEfemero.publicaciones.value.map { it.id })
        assertFalse(GestorPerfilEfemero.eliminarPublicacion("b-antigua", "cuenta-a"))

        GestorPerfilEfemero.inicializar(app, "cuenta-a")
        assertEquals(listOf(nueva.id), GestorPerfilEfemero.publicaciones.value.map { it.id })
        assertEquals(listOf(nueva.id), GestorPerfilEfemero.leerPublicacionesPropiasPersistidas(app, "cuenta-a").map { it.id })
    }

    @Test fun `no confirma una nota cuando falla el guardado y admite reintentar`() {
        val almacen = FakeSharedPreferences()
        var falla = false
        val prefs = object : SharedPreferences by almacen {
            override fun edit(): SharedPreferences.Editor {
                val editor = almacen.edit()
                return object : SharedPreferences.Editor by editor {
                    override fun commit(): Boolean = editor.commit() && !falla
                    override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                        editor.putString(key, value)
                    }
                }
            }
        }
        val app = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
        }
        GestorPerfilEfemero.inicializar(app, "prueba-disco")
        falla = true
        assertNull(GestorPerfilEfemero.agregarPublicacionTexto("prueba-disco", "Ana", "Nota"))
        assertTrue(GestorPerfilEfemero.publicaciones.value.isEmpty())
        falla = false
        assertNotNull(GestorPerfilEfemero.agregarPublicacionTexto("prueba-disco", "Ana", "Nota"))
    }

    private fun publicacion(id: String, autor: String): JSONObject =
        JSONObject().put("id", id).put("usuarioId", autor)
            .put("contenido", "Nota de prueba").put("timestamp", System.currentTimeMillis())
}
