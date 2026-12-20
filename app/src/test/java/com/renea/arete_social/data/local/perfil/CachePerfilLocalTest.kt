package com.renea.arete_social.data.local.perfil

import com.renea.arete_social.domain.model.EstadoPerfilSnapshot
import com.renea.arete_social.domain.model.ManifiestoPerfil
import com.renea.arete_social.domain.model.ObraLibreria
import com.renea.arete_social.domain.model.PerfilIntereses
import com.renea.arete_social.domain.model.PublicacionPerfil
import com.renea.arete_social.domain.model.SeccionGustosDatos
import com.renea.arete_social.domain.model.SeccionBitacoraDatos
import com.renea.arete_social.domain.model.SeccionHeader
import com.renea.arete_social.domain.model.SnapshotPerfil
import com.renea.arete_social.domain.model.TipoObra
import com.renea.arete_social.domain.model.TipoPublicacionPerfil
import com.renea.arete_social.domain.model.TipoSeccionPerfil
import com.renea.arete_social.domain.model.VIGENCIA_BITACORA_MS
import com.renea.arete_social.testutils.FakeSharedPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CachePerfilLocalTest {

    private var ahora = 1_000_000_000_000L
    private val prefs = FakeSharedPreferences()
    private fun cache() = CachePerfilLocal(prefs, reloj = { ahora })

    private fun recibido(id: String) = SnapshotPerfil(
        usuarioId = id, nombre = id, privado = true,
        estados = listOf(EstadoPerfilSnapshot("e", "hola", ahora))
    )

    @Test fun `sin preferencias protegidas no guarda ni sirve copias de perfil`() {
        val cache = CachePerfilLocal(null, cuentaRecibidosProveedor = { "cuenta" })
        assertFalse(cache.actualizarMiPerfil("cuenta", "Ana", "", privado = true))
        assertFalse(cache.guardarRecibido(recibido("vecino"), "cuenta"))
        assertNull(cache.miSnapshot("cuenta"))
        assertNull(cache.recibido("vecino"))
    }

    @Test fun `mi perfil nuevo es privado por defecto hasta conocer su privacidad`() {
        val c = cache()
        c.actualizarMisEstados("yo", emptyList())
        assertTrue(c.miSnapshot("yo")!!.privado)
    }

    @Test fun `el vencimiento avanza y persiste la revision del perfil sin servir la nota`() {
        val cache = cache()
        cache.actualizarMiPerfil("yo", "Ana", "", privado = true)
        cache.actualizarMisEstados("yo", listOf(
            PublicacionPerfil(id = "nota", usuarioId = "yo", tipo = TipoPublicacionPerfil.TEXTO_RETRO, contenido = "hola", timestamp = ahora)
        ))
        val antes = cache.miManifiesto("yo", esAmigo = true)!!
        assertTrue(TipoSeccionPerfil.BITACORA.name in antes.secciones)
        ahora += VIGENCIA_BITACORA_MS

        val despues = cache.miManifiesto("yo", esAmigo = true)!!
        assertEquals(antes.versionGlobal + 1, despues.versionGlobal)
        assertFalse(TipoSeccionPerfil.BITACORA.name in despues.secciones)
        assertEquals(despues.versionGlobal, cache().miSnapshot("yo")?.perfilVer)
        assertTrue(cache().miSnapshot("yo")!!.estados.isEmpty())
    }

    @Test fun `un manifiesto nuevo invalida notas borradas antes de recibir la nueva seccion`() {
        val autor = "vecino"
        val tipo = TipoSeccionPerfil.BITACORA
        val nota = EstadoPerfilSnapshot("borrar", "Hola", ahora)
        val quedan = EstadoPerfilSnapshot("conservar", "Sigo aquí", ahora)
        val cache = cache()
        val antigua = ManifiestoPerfil(
            v = 2, usuarioId = autor, nombre = "Vecino", versionGlobal = 4L, esPrivado = false,
            secciones = mapOf(tipo.name to SeccionHeader(4L, "anterior", 20)),
            actualizadoEn = ahora
        )
        assertTrue(cache.guardarManifiestoRecibido(antigua))
        val datos = Json.encodeToString(SeccionBitacoraDatos.serializer(), SeccionBitacoraDatos(listOf(nota, quedan)))
        cache.guardarSeccionRecibida(autor, tipo, datos, antigua.secciones.getValue(tipo.name))
        assertEquals(listOf(nota, quedan), cache.recibido(autor)?.estados)

        val nueva = antigua.copy(versionGlobal = 5L, secciones = mapOf(tipo.name to SeccionHeader(5L, "nuevo", 10)))
        assertTrue(cache.guardarManifiestoRecibido(nueva))
        assertTrue(cache().recibido(autor)!!.estados.isEmpty())
        assertFalse(cache.guardarManifiestoRecibido(antigua))
        val datosNuevos = Json.encodeToString(SeccionBitacoraDatos.serializer(), SeccionBitacoraDatos(listOf(quedan)))
        cache.guardarSeccionRecibida(autor, tipo, datosNuevos, nueva.secciones.getValue(tipo.name))
        assertEquals(listOf(quedan), cache().recibido(autor)?.estados)
    }

    @Test fun `las copias recibidas no cruzan cuentas ni reaparecen desde la cache compartida`() = runTest {
        val peer = "vecino"
        cache().guardarRecibido(recibido(peer).copy(nombre = "Copia sin cuenta"))
        var cuenta: String? = "cuenta-a"
        val aislada = CachePerfilLocal(prefs, reloj = { ahora }, cuentaRecibidosProveedor = { cuenta })
        assertNull(aislada.recibido(peer))
        val perfilA = recibido(peer).copy(estados = listOf(EstadoPerfilSnapshot("nota", "Para A", ahora)))
        assertTrue(aislada.guardarRecibido(perfilA, "cuenta-a"))
        val observadorA = aislada.observarRecibido(peer)
        assertEquals("Para A", observadorA.first()?.estados?.single()?.texto)

        cuenta = "cuenta-b"
        assertNull(aislada.recibido(peer))
        assertFalse(aislada.guardarRecibido(perfilA, "cuenta-a"))
        val perfilB = perfilA.copy(estados = listOf(EstadoPerfilSnapshot("nota", "Para B", ahora)))
        assertTrue(aislada.guardarRecibido(perfilB, "cuenta-b"))
        assertNull(observadorA.first())
        assertEquals("Para B", aislada.recibido(peer)?.estados?.single()?.texto)
        aislada.limpiarRecibidos("cuenta-b")

        cuenta = null
        assertNull(aislada.recibido(peer))
        assertFalse(aislada.guardarRecibido(perfilA, "cuenta-a"))
        cuenta = "cuenta-a"
        val reabierta = CachePerfilLocal(prefs, reloj = { ahora }, cuentaRecibidosProveedor = { cuenta })
        assertEquals("Para A", reabierta.recibido(peer)?.estados?.single()?.texto)
    }

    @Test fun `una copia antigua se depura antes de anunciarse y queda saneada al reabrir`() {
        val propio = PublicacionPerfil(
            id = "propia", usuarioId = "yo", tipo = TipoPublicacionPerfil.TEXTO_RETRO,
            contenido = "Nota original", timestamp = ahora
        )
        val ajeno = propio.copy(id = "ajena", usuarioId = "vecino", contenido = "Nota ajena")
        val antigua = SnapshotPerfil(
            usuarioId = "yo", nombre = "Ana", perfilVer = 3L, actualizadoEn = ahora,
            estados = listOf(
                EstadoPerfilSnapshot("propia", "Contenido distinto al original", ahora),
                EstadoPerfilSnapshot("ajena", "Nota ajena", ahora),
                EstadoPerfilSnapshot("sin-autor", "Sin publicación local", ahora)
            )
        )
        prefs.edit().putString("mio_yo", Json.encodeToString(SnapshotPerfil.serializer(), antigua)).apply()
        val c = CachePerfilLocal(prefs, reloj = { ahora }, publicacionesLegadas = { listOf(propio, ajeno) })

        assertEquals(4L, c.miManifiesto("yo", esAmigo = false)?.versionGlobal)
        val saneada = c.miSnapshot("yo")!!
        assertEquals(listOf(EstadoPerfilSnapshot("propia", "Nota original", ahora)), saneada.estados)
        assertEquals(saneada, cache().miSnapshot("yo"))
    }

    @Test fun `mi snapshot junta perfil estados y obras`() {
        val c = cache()
        c.actualizarMiPerfil("yo", "Ana", "desc", privado = true)
        c.actualizarMisEstados(
            "yo",
            listOf(
                PublicacionPerfil(id = "t", usuarioId = "yo", tipo = TipoPublicacionPerfil.TEXTO_RETRO, contenido = "hola", timestamp = ahora),
                PublicacionPerfil(id = "recibida", usuarioId = "otra", tipo = TipoPublicacionPerfil.TEXTO_RETRO, contenido = "nota ajena", timestamp = ahora),
                PublicacionPerfil(id = "f", usuarioId = "yo", tipo = TipoPublicacionPerfil.FOTO_MATRIX, contenido = "data:...", timestamp = ahora)
            )
        )
        c.actualizarMisObras("yo", listOf(ObraLibreria("o", "yo", TipoObra.CUENTO, "T", "texto", null, null, null, ahora)))
        val s = c.miSnapshot("yo")!!
        assertTrue(s.privado)
        assertEquals("Ana", s.nombre)
        assertEquals(listOf("t"), s.estados.map { it.id })
        assertEquals(listOf("o"), s.obras.map { it.id })
    }

    @Test fun `editar el perfil con Keystore caido conserva la bitacora para revalidarla`() {
        val nota = PublicacionPerfil(
            id = "propia", usuarioId = "yo", tipo = TipoPublicacionPerfil.TEXTO_RETRO,
            contenido = "Nota original", timestamp = ahora
        )
        val antigua = SnapshotPerfil(
            usuarioId = "yo", nombre = "Ana", perfilVer = 3L, actualizadoEn = ahora,
            estados = listOf(
                EstadoPerfilSnapshot("propia", "Nota original", ahora),
                EstadoPerfilSnapshot("ajena", "Nota ajena", ahora)
            )
        )
        prefs.edit().putString("mio_yo", Json.encodeToString(SnapshotPerfil.serializer(), antigua)).apply()
        var disponible = false
        fun abrir() = CachePerfilLocal(prefs, reloj = { ahora }, publicacionesLegadas = {
            if (!disponible) throw java.io.IOException("Keystore no disponible")
            listOf(nota, nota.copy(id = "ajena", usuarioId = "otra"))
        })

        val inicial = abrir()
        assertTrue(inicial.miSnapshot("yo")!!.estados.isEmpty())
        assertTrue(inicial.actualizarMiPerfil("yo", "Ana editada", "", privado = true))
        val reabierta = abrir()
        val sinBitacora = reabierta.miManifiesto("yo", esAmigo = true)!!
        assertFalse(TipoSeccionPerfil.BITACORA.name in sinBitacora.secciones)

        disponible = true
        val recuperada = reabierta.miSnapshot("yo")!!
        assertEquals("Ana editada", recuperada.nombre)
        assertEquals(listOf(EstadoPerfilSnapshot("propia", "Nota original", ahora)), recuperada.estados)
        assertEquals(sinBitacora.versionGlobal + 1, recuperada.perfilVer)
    }

    @Test fun `cambiar la privacidad se refleja de inmediato`() {
        val c = cache()
        c.actualizarMiPerfil("yo", "Ana", "", privado = true)
        c.actualizarMiPerfil("yo", "Ana", "", privado = false)
        assertFalse(c.miSnapshot("yo")!!.privado)
    }

    @Test fun `lo recibido se guarda con la hora local y sobrevive a reiniciar`() {
        cache().guardarRecibido(recibido("otra").copy(actualizadoEn = 5L))
        val reabierta = cache()
        assertEquals(ahora, reabierta.recibido("otra")!!.actualizadoEn)
    }

    @Test fun `lo recibido de un bloqueado no se sirve y la purga elimina alias de todos los ambitos`() {
        val c = CachePerfilLocal(prefs, reloj = { ahora }, esUsuarioBloqueado = { it == "bloqueado" })
        assertTrue(c.guardarRecibido(recibido("bloqueado")))
        assertNull(c.recibido("bloqueado"))

        val guardable = CachePerfilLocal(prefs, reloj = { ahora })
        assertTrue(guardable.guardarRecibido(recibido("alias-a")))
        assertTrue(guardable.guardarRecibido(recibido("alias-b")))
        assertTrue(guardable.guardarRecibido(recibido("persona-real")))
        assertTrue(guardable.guardarRecibido(recibido("otra")))
        guardable.purgarRecibidos { it == "alias-a" || it == "alias-b" || it == "persona-real" }
        assertNull(guardable.recibido("alias-a"))
        assertNull(guardable.recibido("alias-b"))
        assertNull(guardable.recibido("persona-real"))
        assertNotNull(guardable.recibido("otra"))
        assertNull(CachePerfilLocal(prefs, reloj = { ahora }).recibido("alias-a"))
    }

    @Test fun `lo recibido vence a los siete dias`() {
        val c = cache()
        c.guardarRecibido(recibido("otra"))
        ahora += CachePerfilLocal.VIGENCIA_RECIBIDO_MS + 1
        assertNull(c.recibido("otra"))
        assertNull(cache().recibido("otra"))
    }

    @Test fun `al cargar una cuenta se retiran de preferencias solo sus copias caducadas`() {
        var cuenta = "cuenta-a"
        fun abrir() = CachePerfilLocal(prefs, reloj = { ahora }, cuentaRecibidosProveedor = { cuenta })
        val cache = abrir()
        assertTrue(cache.guardarRecibido(recibido("caducada-a"), cuenta))
        val claveA = prefs.all.keys.single()

        cuenta = "cuenta-b"
        assertTrue(cache.guardarRecibido(recibido("caducada-b"), cuenta))
        val claveB = (prefs.all.keys - claveA).single()

        ahora += 10
        cuenta = "cuenta-a"
        assertTrue(cache.guardarRecibido(recibido("vigente"), cuenta))
        val claveVigente = (prefs.all.keys - setOf(claveA, claveB)).single()
        assertTrue(cache.actualizarMiPerfil(cuenta, "Ana", "", privado = true))
        val clavesPropias = prefs.all.keys - setOf(claveA, claveB, claveVigente)

        ahora += CachePerfilLocal.VIGENCIA_RECIBIDO_MS - 5
        val reabierta = abrir()
        assertNull(reabierta.recibido("caducada-a"))
        assertEquals("vigente", reabierta.recibido("vigente")?.nombre)
        assertEquals("Ana", reabierta.miSnapshot(cuenta)?.nombre)
        assertEquals(clavesPropias + setOf(claveB, claveVigente), prefs.all.keys)

        cuenta = "cuenta-b"
        assertNull(reabierta.recibido("caducada-b"))
        assertEquals(clavesPropias + claveVigente, prefs.all.keys)
    }

    @Test fun `se conservan como maximo los mas recientes`() {
        val c = cache()
        for (i in 1..(CachePerfilLocal.MAX_RECIBIDOS + 5)) {
            ahora += 1
            c.guardarRecibido(recibido("p$i"))
        }
        assertNull(c.recibido("p1"))
        assertNotNull(c.recibido("p${CachePerfilLocal.MAX_RECIBIDOS + 5}"))
    }

    // ── Fase 4.1: Sección GUSTOS ───────────────────────────────────────────────

    @Test fun `guardarSeccionRecibida GUSTOS persiste los intereses en el snapshot`() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val c = cache()
        c.guardarRecibido(recibido("otro").copy(privado = false))
        val gustosJson = json.encodeToString(
            SeccionGustosDatos.serializer(),
            SeccionGustosDatos(intereses = listOf("libros", "tecnologia"), categorias = listOf("libros"))
        )
        c.guardarSeccionRecibida("otro", TipoSeccionPerfil.GUSTOS, gustosJson)
        val s = c.recibido("otro")!!
        assertNotNull(s.intereses)
        assertTrue(s.intereses!!.contains("libros"))
        assertTrue(s.intereses!!.contains("tecnologia"))
    }

    @Test fun `obtenerDatosSeccion GUSTOS devuelve null si no hay proveedor`() {
        val c = cache() // sin interesesProveedor
        c.actualizarMiPerfil("yo", "Ana", "desc", privado = false)
        assertNull(c.obtenerDatosSeccion("yo", TipoSeccionPerfil.GUSTOS))
    }

    @Test fun `obtenerDatosSeccion GUSTOS usa el proveedor cuando esta disponible`() {
        val intereses = PerfilIntereses(
            categoriasSeleccionadas = setOf("libros"),
            gustosPersonalizados = listOf("poesia", "manga")
        )
        val c = CachePerfilLocal(prefs, { ahora }, interesesProveedor = { intereses })
        c.actualizarMiPerfil("yo", "Ana", "desc", privado = false)
        val jsonGustos = c.obtenerDatosSeccion("yo", TipoSeccionPerfil.GUSTOS)
        assertNotNull(jsonGustos)
        assertTrue(jsonGustos!!.contains("libros"))
        assertTrue(jsonGustos.contains("poesia"))
    }

    @Test fun `manifiesto amigo incluye seccion GUSTOS cuando hay intereses`() {
        val intereses = PerfilIntereses(categoriasSeleccionadas = setOf("arte"))
        val c = CachePerfilLocal(prefs, { ahora }, interesesProveedor = { intereses })
        c.actualizarMiPerfil("yo", "Ana", "desc artística", privado = false)
        val manifiesto = c.miManifiesto("yo", esAmigo = true)!!
        assertTrue(manifiesto.secciones.containsKey(TipoSeccionPerfil.GUSTOS.name))
    }

    @Test fun `manifiesto desconocido no incluye secciones`() {
        val intereses = PerfilIntereses(categoriasSeleccionadas = setOf("arte"))
        val c = CachePerfilLocal(prefs, { ahora }, interesesProveedor = { intereses })
        c.actualizarMiPerfil("yo", "Ana", "desc", privado = true)
        val manifiesto = c.miManifiesto("yo", esAmigo = false)!!
        assertTrue(manifiesto.secciones.isEmpty())
        assertTrue(manifiesto.esPrivado)
    }

    @Test fun `snapshot recibido elimina intereses cuando el nuevo manifiesto ya no los anuncia`() {
        val c = cache()
        // 1. Guardar snap con intereses
        c.guardarRecibido(recibido("otro").copy(privado = false, intereses = listOf("deporte")))
        // 2. Llega un manifiesto nuevo (sin sección GUSTOS en esta ronda)
        c.guardarManifiestoRecibido(
            com.renea.arete_social.domain.model.ManifiestoPerfil(
                usuarioId = "otro", nombre = "Otro", esPrivado = false
            )
        )
        val s = c.recibido("otro")!!
        assertNull(s.intereses)
    }

    @Test fun `actualizarRutaMedia ignora rutas tardias sin hash esperado y revocarRecibido limpia copia`() {
        val c = cache()
        c.guardarRecibido(
            recibido("otro").copy(
                privado = false,
                descripcion = "Bio",
                foto = null,
                fotoHash = null,
                portada = null,
                portadaHash = null,
                intereses = listOf("arte")
            )
        )
        c.actualizarRutaMedia("otro", "hash-viejo", "/ruta/obsoleta.jpg")
        assertNull(c.recibido("otro")!!.foto)

        c.revocarRecibido("otro", mantenerNombre = true)
        val revocado = c.recibido("otro")!!
        assertTrue(revocado.privado)
        assertEquals("otro", revocado.nombre)
        assertEquals("", revocado.descripcion)
        assertTrue(revocado.estados.isEmpty())
        assertNull(revocado.intereses)
    }
}
