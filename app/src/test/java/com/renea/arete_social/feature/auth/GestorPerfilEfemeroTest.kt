package com.renea.arete_social.feature.auth

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.local.perfil.CachePerfilLocal
import com.renea.arete_social.domain.model.EstadoPerfilSnapshot
import com.renea.arete_social.domain.model.SnapshotPerfil
import com.renea.arete_social.domain.model.TipoPublicacionPerfil
import com.renea.arete_social.domain.model.TipoSeccionPerfil
import com.renea.arete_social.domain.model.VIGENCIA_BITACORA_MS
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
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class GestorPerfilEfemeroTest {
    @After fun cerrarSesion() = GestorPerfilEfemero.limpiar()

    @Test fun `reintentar un id conserva una sola nota incluso al reiniciar y no restaura una baja`() {
        val app = RuntimeEnvironment.getApplication()
        val gestor = GestorPerfilEfemero
        gestor.inicializar(app, "ana", AlmacenMediaPerfil)
        val nota = gestor.agregarPublicacionTexto("ana", "Ana", "Texto", id = "estable")
        assertNotNull(nota)
        gestor.limpiar()
        gestor.inicializar(app, "ana", AlmacenMediaPerfil)
        assertEquals(nota, gestor.agregarPublicacionTexto("ana", "Ana", "Texto", id = "estable"))
        assertEquals(1, gestor.publicaciones.value.size)
        assertTrue(gestor.eliminarPublicacion("estable", "ana"))
        gestor.limpiar()
        gestor.inicializar(app, "ana", AlmacenMediaPerfil)
        assertNull(gestor.agregarPublicacionTexto("ana", "Ana", "Texto", id = "estable"))
        assertTrue(gestor.publicaciones.value.isEmpty())
    }

    @Test fun `migra coincidencias exactas y conserva reacciones y notas de distinta fecha`() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("antired_perfil_efemero_prefs_ana", Context.MODE_PRIVATE)
        val momento = System.currentTimeMillis()
        val json = JSONArray()
            .put(publicacion("original", "ana").put("timestamp", momento).put("usuariosLike", JSONArray().put("beto")))
            .put(publicacion("duplicada", "ana").put("timestamp", momento).put("usuariosLike", JSONArray().put("cata")))
            .put(publicacion("repeticion-intencional", "ana").put("timestamp", momento + 10))
            .put(publicacion("de-otra-cuenta", "otra").put("timestamp", momento))
        prefs.edit().putString("publicaciones_semanales_json", json.toString()).commit()
        GestorPerfilEfemero.inicializar(app, "ana", AlmacenMediaPerfil)
        val guardadas = GestorPerfilEfemero.publicaciones.value
        assertEquals(listOf("original", "repeticion-intencional"), guardadas.map { it.id })
        assertEquals(setOf("beto", "cata"), guardadas.first().usuariosLike)
        assertEquals(2, guardadas.first().likes)
    }

    @Test fun `migra solo el autor de la cuenta y no recupera borrados al volver a entrar`() {
        val app = RuntimeEnvironment.getApplication()
        val legado = app.getSharedPreferences("antired_perfil_efemero_prefs_invitado", Context.MODE_PRIVATE)
        val claves = JSONArray()
            .put(publicacion("a-antigua", "cuenta-a"))
            .put(publicacion("b-antigua", "cuenta-b"))
            .put(publicacion("no-atribuible", ""))
        legado.edit().putString("publicaciones_semanales_json", claves.toString()).commit()

        GestorPerfilEfemero.inicializar(app, "cuenta-a", AlmacenMediaPerfil)
        assertEquals(listOf("a-antigua"), GestorPerfilEfemero.publicaciones.value.map { it.id })
        assertNull(GestorPerfilEfemero.agregarPublicacionTexto("cuenta-b", "B", "Otra cuenta"))
        val nueva = requireNotNull(GestorPerfilEfemero.agregarPublicacionTexto("cuenta-a", "A", "Nota nueva"))
        assertTrue(GestorPerfilEfemero.eliminarPublicacion("a-antigua", "cuenta-a"))
        GestorPerfilEfemero.limpiar()
        assertTrue(GestorPerfilEfemero.publicaciones.value.isEmpty())
        assertNull(GestorPerfilEfemero.agregarPublicacionTexto("cuenta-a", "A", "Sesión inactiva"))

        GestorPerfilEfemero.inicializar(app, "cuenta-b", AlmacenMediaPerfil)
        assertEquals(listOf("b-antigua"), GestorPerfilEfemero.publicaciones.value.map { it.id })
        assertFalse(GestorPerfilEfemero.eliminarPublicacion("b-antigua", "cuenta-a"))

        GestorPerfilEfemero.inicializar(app, "cuenta-a", AlmacenMediaPerfil)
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
        GestorPerfilEfemero.inicializar(app, "prueba-disco", AlmacenMediaPerfil)
        falla = true
        assertNull(GestorPerfilEfemero.agregarPublicacionTexto("prueba-disco", "Ana", "Nota"))
        assertTrue(GestorPerfilEfemero.publicaciones.value.isEmpty())
        falla = false
        assertNotNull(GestorPerfilEfemero.agregarPublicacionTexto("prueba-disco", "Ana", "Nota"))
    }

    @Test fun `una edicion conserva identidad fecha y reacciones y reconcilia el manifiesto al reiniciar`() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = FakeSharedPreferences()
        val cuenta = "autora"
        val gestor = GestorPerfilEfemero
        gestor.inicializar(app, cuenta, AlmacenMediaPerfil)
        val nota = requireNotNull(gestor.agregarPublicacionTexto(cuenta, "Ana", "Original"))
        assertTrue(gestor.toggleLike(nota.id, cuenta))
        val anterior = gestor.publicaciones.value.single()
        val cache = CachePerfilLocal(prefs)
        cache.actualizarMiPerfil(cuenta, "Ana", "", privado = false)
        cache.actualizarMisEstados(cuenta, listOf(anterior))
        val previo = requireNotNull(cache.miManifiesto(cuenta, esAmigo = true))
        val prefsReceptor = FakeSharedPreferences()
        val receptor = CachePerfilLocal(prefsReceptor)
        val seccion = TipoSeccionPerfil.BITACORA
        assertTrue(receptor.guardarManifiestoRecibido(previo))
        assertTrue(receptor.guardarSeccionRecibida(
            cuenta, seccion, requireNotNull(cache.obtenerDatosSeccion(cuenta, seccion)), previo.secciones.getValue(seccion.name)
        ))
        assertEquals("Original", receptor.recibido(cuenta)?.estados?.single()?.texto)

        assertFalse(gestor.editarPublicacion(nota.id, "otra", nota.tipo, "Ajena"))
        assertFalse(gestor.editarPublicacion(nota.id, cuenta, TipoPublicacionPerfil.FOTO_MATRIX, "No es una foto"))
        assertTrue(gestor.editarPublicacion(nota.id, cuenta, nota.tipo, " Editada "))
        gestor.limpiar()
        gestor.inicializar(app, cuenta, AlmacenMediaPerfil)
        val editada = gestor.publicaciones.value.single()
        assertEquals(anterior.copy(contenido = "Editada"), editada)
        val reabierta = CachePerfilLocal(prefs, publicacionesLocalesActuales = gestor::publicacionesDeCuentaActiva)
        assertTrue(reabierta.actualizarMisEstados(cuenta, listOf(anterior)))
        val nuevo = requireNotNull(reabierta.miManifiesto(cuenta, esAmigo = true))
        assertEquals(previo.versionGlobal + 1, nuevo.versionGlobal)
        assertTrue(receptor.guardarManifiestoRecibido(nuevo))
        assertFalse(receptor.guardarManifiestoRecibido(previo))
        assertTrue(receptor.recibido(cuenta)?.estados.orEmpty().isEmpty())
        assertTrue(receptor.guardarSeccionRecibida(
            cuenta, seccion, requireNotNull(reabierta.obtenerDatosSeccion(cuenta, seccion)), nuevo.secciones.getValue(seccion.name)
        ))
        assertEquals("Editada", CachePerfilLocal(prefsReceptor).recibido(cuenta)?.estados?.single()?.texto)
        val snapshot = requireNotNull(CachePerfilLocal(prefs).miSnapshot(cuenta))
        assertEquals("Editada", snapshot.estados.single().texto)
        assertEquals(nota.timestamp, snapshot.estados.single().ts)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `reemplazar borrar y vencer fotos limpia solo archivos de bitacora sin referencias de esa cuenta`() {
        val app = RuntimeEnvironment.getApplication()
        val temp = Files.createTempDirectory("arete-bitacora").toFile()
        val gestor = GestorPerfilEfemero
        try {
            AlmacenMediaPerfil.inicializarConDirectorio(temp)
            val foto = dataUrl(Color.RED)
            val otra = dataUrl(Color.BLUE)
            val compartidaConPortada = requireNotNull(AlmacenMediaPerfil.migrarSiEsDataUrl(foto, esAvatar = false))
            gestor.inicializar(app, "b", AlmacenMediaPerfil)
            val rutaOtraCuenta = requireNotNull(gestor.agregarPublicacionFoto("b", "B", foto)).contenido
            gestor.inicializar(app, "a", AlmacenMediaPerfil)
            val primera = requireNotNull(gestor.agregarPublicacionFoto("a", "A", foto, id = "foto-estable"))
            assertEquals(primera, gestor.agregarPublicacionFoto("a", "A", foto, id = "foto-estable"))
            assertEquals(1, gestor.publicaciones.value.size)
            val segunda = requireNotNull(gestor.agregarPublicacionFoto("a", "A", foto))
            assertEquals(primera.contenido, segunda.contenido)
            val hash = requireNotNull(AlmacenMediaPerfil.obtenerOGenerarHashMiniatura(primera.contenido, esAvatar = false))
            val miniatura = temp.listFiles().orEmpty().single {
                it.name.startsWith("thumb_${File(primera.contenido).nameWithoutExtension}_") && it.name.contains(hash.take(12))
            }

            assertTrue(gestor.editarPublicacion(primera.id, "a", primera.tipo, otra))
            assertTrue(File(primera.contenido).exists())
            assertTrue(miniatura.exists())
            assertTrue(gestor.eliminarPublicacion(segunda.id, "a"))
            assertFalse(File(primera.contenido).exists())
            assertFalse(miniatura.exists())
            val reemplazada = gestor.publicaciones.value.single()
            assertTrue(File(reemplazada.contenido).exists())

            gestor.limpiar()
            val prefs = app.getSharedPreferences("antired_perfil_efemero_prefs_a", Context.MODE_PRIVATE)
            val vencida = JSONArray(prefs.getString("publicaciones_semanales_json", "[]"))
            vencida.getJSONObject(0).put("timestamp", System.currentTimeMillis() - VIGENCIA_BITACORA_MS - 1)
            prefs.edit().putString("publicaciones_semanales_json", vencida.toString()).commit()
            gestor.inicializar(app, "a", AlmacenMediaPerfil)
            assertTrue(gestor.publicaciones.value.isEmpty())
            assertFalse(File(reemplazada.contenido).exists())
            assertTrue(File(compartidaConPortada).exists())
            assertTrue(File(rutaOtraCuenta).exists())
        } finally {
            temp.deleteRecursively()
        }
    }

    private fun dataUrl(color: Int): String {
        val imagen = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        imagen.eraseColor(color)
        val out = ByteArrayOutputStream()
        imagen.compress(Bitmap.CompressFormat.PNG, 100, out)
        imagen.recycle()
        return "data:image/png;base64,${Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)}"
    }

    @Test
    fun `avatar y portada LAN prevalecen sobre las miniaturas tardias y se revocan con el manifiesto`() {
        val temp = Files.createTempDirectory("arete-perfil-variantes").toFile()
        try {
            AlmacenMediaPerfil.inicializarConDirectorio(temp)
            val cache = CachePerfilLocal(FakeSharedPreferences(), cuentaRecibidosProveedor = { "yo" })
            val avatar = byteArrayOf(1, 2)
            val portada = byteArrayOf(3, 4)
            val hashMini = AlmacenMediaPerfil.calcularHashSha256(byteArrayOf(5))
            val hashAvatar = AlmacenMediaPerfil.calcularHashSha256(avatar)
            val hashPortada = AlmacenMediaPerfil.calcularHashSha256(portada)
            cache.guardarRecibido(SnapshotPerfil(
                usuarioId = "ana", fotoHash = hashMini, portadaHash = hashMini,
                avatarLanHash = hashAvatar, portadaLanHash = hashPortada
            ))
            cache.guardarFotoLanRecibida("yo", "ana", hashAvatar, avatar)
            cache.guardarFotoLanRecibida("yo", "ana", hashPortada, portada)
            val recibido = requireNotNull(cache.recibido("ana"))
            val rutaAvatar = File(requireNotNull(recibido.foto))
            val rutaPortada = File(requireNotNull(recibido.portada))
            assertTrue(avatar.contentEquals(rutaAvatar.readBytes()))
            assertTrue(portada.contentEquals(rutaPortada.readBytes()))
            cache.actualizarRutaMedia("ana", hashMini, "/miniatura-tardia")
            assertEquals(rutaAvatar.path, cache.recibido("ana")?.foto)
            assertEquals(rutaPortada.path, cache.recibido("ana")?.portada)

            cache.guardarManifiestoRecibido(com.renea.arete_social.domain.model.ManifiestoPerfil(
                usuarioId = "ana", nombre = "Ana", esPrivado = true, versionGlobal = 2
            ))
            assertNull(cache.recibido("ana")?.foto)
            assertNull(cache.recibido("ana")?.portada)
            assertFalse(rutaAvatar.exists())
            assertFalse(rutaPortada.exists())
        } finally {
            temp.deleteRecursively()
        }
    }

    @Test
    fun `la variante LAN reemplaza a la miniatura en la misma publicacion y se retira con ella`() {
        val temp = Files.createTempDirectory("arete-bitacora-variantes").toFile()
        try {
            AlmacenMediaPerfil.inicializarConDirectorio(temp)
            val cache = CachePerfilLocal(FakeSharedPreferences(), cuentaRecibidosProveedor = { "yo" })
            val miniatura = byteArrayOf(1, 2, 3)
            val completa = byteArrayOf(4, 5, 6, 7)
            val miniHash = AlmacenMediaPerfil.calcularHashSha256(miniatura)
            val lanHash = AlmacenMediaPerfil.calcularHashSha256(completa)
            val estado = EstadoPerfilSnapshot("foto", "", System.currentTimeMillis(), miniHash, lanHash)
            val perfil = SnapshotPerfil(usuarioId = "ana", estados = listOf(estado))
            cache.guardarRecibido(perfil)
            cache.guardarMediaPerfilRecibida("yo", "ana", miniHash, miniatura)
            val antes = cache.publicacionesRecibidas("ana").single()
            cache.guardarFotoLanRecibida("otra", "ana", lanHash, completa)
            cache.guardarFotoLanRecibida("yo", "ana", lanHash, miniatura)
            assertEquals(antes, cache.publicacionesRecibidas("ana").single())

            cache.guardarFotoLanRecibida("yo", "ana", lanHash, completa)
            val despues = cache.publicacionesRecibidas("ana").single()
            assertEquals(antes, despues.copy(contenido = antes.contenido))
            assertTrue(completa.contentEquals(File(despues.contenido).readBytes()))
            cache.guardarRecibido(perfil.copy(estados = emptyList()))
            assertFalse(File(antes.contenido).exists())
            assertFalse(File(despues.contenido).exists())
        } finally {
            temp.deleteRecursively()
        }
    }

    @Test
    fun `la baja recibida retira la miniatura solo sin referencias y no acepta una respuesta tardia`() {
        val temp = Files.createTempDirectory("arete-bitacora-recibida").toFile()
        try {
            AlmacenMediaPerfil.inicializarConDirectorio(temp)
            var cuenta = "a"
            var ahora = System.currentTimeMillis()
            val cache = CachePerfilLocal(FakeSharedPreferences(), reloj = { ahora }, cuentaRecibidosProveedor = { cuenta })
            val bytes = byteArrayOf(4, 5, 6)
            val hash = AlmacenMediaPerfil.calcularHashSha256(bytes)
            val legacy = AlmacenMediaPerfil.guardarBytesConHash(bytes, hash, esMiniatura = true)
            val estado = EstadoPerfilSnapshot(id = "foto", texto = "", ts = ahora, fotoHash = hash)
            val autor = SnapshotPerfil(usuarioId = "ana", estados = listOf(estado))
            val otro = autor.copy(usuarioId = "beto")

            cache.guardarRecibido(autor)
            cache.guardarRecibido(otro)
            assertNull(cache.guardarMediaPerfilRecibida("a", "ana", hash, bytes))
            assertTrue(cache.tieneFotoBitacoraRecibida(hash))
            val ruta = File(cache.publicacionesRecibidas("ana").single().contenido)
            assertTrue(ruta.exists())
            assertTrue(ruta != legacy)

            cuenta = "b"
            assertFalse(cache.tieneFotoBitacoraRecibida(hash))
            cache.guardarRecibido(autor)
            cache.guardarMediaPerfilRecibida("b", "ana", hash, bytes)
            val rutaB = File(cache.publicacionesRecibidas("ana").single().contenido)
            assertTrue(rutaB.exists())
            assertTrue(rutaB != ruta)

            cuenta = "a"
            cache.guardarRecibido(autor.copy(estados = emptyList()))
            assertTrue(ruta.exists())
            cache.revocarRecibido("beto", mantenerNombre = false)
            assertFalse(ruta.exists())
            cache.guardarMediaPerfilRecibida("a", "ana", hash, bytes)
            assertFalse(ruta.exists())
            assertTrue(rutaB.exists())
            assertTrue(legacy.exists())

            cuenta = "b"
            ahora += VIGENCIA_BITACORA_MS
            cache.podarFotosBitacoraRecibidas()
            assertFalse(rutaB.exists())
        } finally {
            temp.deleteRecursively()
        }
    }

    private fun publicacion(id: String, autor: String): JSONObject =
        JSONObject().put("id", id).put("usuarioId", autor)
            .put("contenido", "Nota de prueba").put("timestamp", System.currentTimeMillis())
}
