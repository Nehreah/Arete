package com.renea.arete_social.data.local.perfil

import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.local.room.dao.PeerProfileDao
import com.renea.arete_social.data.local.room.dao.PeerSectionDao
import com.renea.arete_social.data.local.room.entity.PeerBitacoraEntity
import com.renea.arete_social.data.local.room.entity.PeerGustosEntity
import com.renea.arete_social.data.local.room.entity.PeerLibreriaEntity
import com.renea.arete_social.data.local.room.entity.PeerProfileEntity
import com.renea.arete_social.domain.model.EstadoPerfilSnapshot
import com.renea.arete_social.domain.model.ManifiestoPerfil
import com.renea.arete_social.domain.model.ObraPerfilSnapshot
import com.renea.arete_social.domain.model.SnapshotPerfil
import com.renea.arete_social.domain.model.VIGENCIA_BITACORA_MS
import com.renea.arete_social.domain.repository.ResolverPerfiles
import com.renea.arete_social.testutils.FakeSharedPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ResolverPerfilesTest {

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun alCargarCuentaRetiraNotasRoomCaducadasSoloDeEsaCuenta() = runTest {
        val ahora = 1_000_000_000_000L
        val limite = ahora - VIGENCIA_BITACORA_MS
        val vencida = PeerBitacoraEntity("vencida", "vecino", "Vencida", fecha = limite, cuentaLocal = "a")
        val vigente = vencida.copy(estadoId = "vigente", fecha = limite + 1)
        val deOtraCuenta = vencida.copy(cuentaLocal = "b")
        fakeSectionDao.insertOrUpdateBitacora(listOf(vencida, vigente, deOtraCuenta))

        var cuenta = "a"
        val cache = CachePerfilLocal(
            FakeSharedPreferences(), reloj = { ahora }, peerSectionDao = fakeSectionDao,
            scope = this, cuentaRecibidosProveedor = { cuenta }
        )
        runCurrent()
        assertEquals(listOf(vigente), fakeSectionDao.getBitacora("vecino", "a"))
        assertEquals(listOf(deOtraCuenta), fakeSectionDao.getBitacora("vecino", "b"))

        cuenta = "b"
        cache.actualizarCuentaRecibidos()
        runCurrent()
        assertTrue(fakeSectionDao.getBitacora("vecino", "b").isEmpty())
        assertEquals(listOf(vigente), fakeSectionDao.getBitacora("vecino", "a"))
    }

    private class FakePeerProfileDao : PeerProfileDao {
        val peers = mutableMapOf<String, PeerProfileEntity>()
        val flow = MutableStateFlow<Map<String, PeerProfileEntity>>(emptyMap())

        override suspend fun getPeer(usuarioId: String): PeerProfileEntity? = peers[usuarioId]

        override fun observePeer(usuarioId: String): Flow<PeerProfileEntity?> =
            flow.map { it[usuarioId] }

        override fun observeAllPeers(): Flow<List<PeerProfileEntity>> =
            flow.map { it.values.toList() }

        override suspend fun insertOrUpdate(peer: PeerProfileEntity) {
            peers[peer.usuarioId] = peer
            flow.value = peers.toMap()
        }

        override suspend fun updateLastSeen(usuarioId: String, timestamp: Long) {
            peers[usuarioId]?.let {
                val updated = it.copy(ultimaVezVisto = timestamp)
                peers[usuarioId] = updated
                flow.value = peers.toMap()
            }
        }

        override suspend fun deletePeer(usuarioId: String) {
            peers.remove(usuarioId)
            flow.value = peers.toMap()
        }

        override suspend fun podarDesconocidosAntiguos(limiteTimestamp: Long) {
            peers.entries.removeIf { !it.value.esAmigo && it.value.ultimaVezVisto < limiteTimestamp }
            flow.value = peers.toMap()
        }

        override suspend fun getAllPeers(): List<PeerProfileEntity> = peers.values.toList()

        override suspend fun getRecentPeers(limiteTimestamp: Long): List<PeerProfileEntity> =
            peers.values.filter { it.ultimaVezVisto >= limiteTimestamp }
    }

    private class FakePeerSectionDao : PeerSectionDao {
        val gustos = mutableMapOf<String, PeerGustosEntity>()
        val bitacora = mutableMapOf<Pair<String, String>, MutableList<PeerBitacoraEntity>>()
        val libreria = mutableMapOf<String, MutableList<PeerLibreriaEntity>>()

        override suspend fun getGustos(usuarioId: String): PeerGustosEntity? = gustos[usuarioId]
        override fun observeGustos(usuarioId: String): Flow<PeerGustosEntity?> = MutableStateFlow(gustos[usuarioId])
        override suspend fun insertOrUpdateGustos(gustos: PeerGustosEntity) {
            this.gustos[gustos.usuarioId] = gustos
        }

        override suspend fun getBitacora(usuarioId: String, cuentaLocal: String): List<PeerBitacoraEntity> =
            bitacora[cuentaLocal to usuarioId].orEmpty()
        override fun observeBitacora(usuarioId: String, cuentaLocal: String): Flow<List<PeerBitacoraEntity>> =
            MutableStateFlow(bitacora[cuentaLocal to usuarioId].orEmpty())
        override suspend fun insertOrUpdateBitacora(estados: List<PeerBitacoraEntity>) {
            estados.forEach { est ->
                bitacora.getOrPut(est.cuentaLocal to est.usuarioId) { mutableListOf() }.apply {
                    removeAll { it.estadoId == est.estadoId }
                    add(est)
                }
            }
        }
        override suspend fun clearBitacora(usuarioId: String, cuentaLocal: String) {
            bitacora.remove(cuentaLocal to usuarioId)
        }

        override suspend fun clearBitacoraCuenta(cuentaLocal: String) {
            bitacora.keys.removeAll { it.first == cuentaLocal }
        }

        override suspend fun retirarBitacoraCaducada(cuentaLocal: String, limite: Long) {
            for ((clave, estados) in bitacora) {
                if (clave.first == cuentaLocal) estados.removeAll { it.fecha <= limite }
            }
        }

        override suspend fun getLibreria(usuarioId: String): List<PeerLibreriaEntity> = libreria[usuarioId].orEmpty()
        override fun observeLibreria(usuarioId: String): Flow<List<PeerLibreriaEntity>> = MutableStateFlow(libreria[usuarioId].orEmpty())
        override suspend fun getObra(obraId: String): PeerLibreriaEntity? = libreria.values.flatten().firstOrNull { it.obraId == obraId }
        override suspend fun insertOrUpdateLibreria(obras: List<PeerLibreriaEntity>) {
            obras.forEach { o ->
                libreria.getOrPut(o.usuarioId) { mutableListOf() }.apply {
                    removeAll { it.obraId == o.obraId }
                    add(o)
                }
            }
        }
        override suspend fun updateContenidoObra(obraId: String, contenido: String) = Unit
        override suspend fun deleteGustos(usuarioId: String) { gustos.remove(usuarioId) }
        override suspend fun deleteLibreria(usuarioId: String) { libreria.remove(usuarioId) }
    }

    private lateinit var fakeDao: FakePeerProfileDao
    private lateinit var fakeSectionDao: FakePeerSectionDao
    private lateinit var cacheUsuarios: CacheUsuariosLocal
    private lateinit var cachePerfil: CachePerfilLocal
    private lateinit var resolver: ResolverPerfilesLocal
    private var amigos = mutableSetOf<String>()

    @Before
    fun setUp() {
        fakeDao = FakePeerProfileDao()
        fakeSectionDao = FakePeerSectionDao()
        amigos.clear()
        val prefsUsuarios = FakeSharedPreferences()
        val prefsPerfil = FakeSharedPreferences()
        cacheUsuarios = CacheUsuariosLocal(prefsUsuarios)
        cachePerfil = CachePerfilLocal(prefsPerfil, peerSectionDao = fakeSectionDao)
        resolver = ResolverPerfilesLocal(
            peerProfileDao = fakeDao,
            cacheUsuariosLocal = cacheUsuarios,
            cachePerfilLocal = cachePerfil,
            peerSectionDao = fakeSectionDao,
            esAmigoProveedor = { it in amigos }
        )
    }

    @Test
    fun `resuelve Alguien si el usuario no existe`() = runBlocking {
        assertEquals("Alguien", resolver.resolverNombre("desconocido"))
        assertNull(resolver.resolverFoto("desconocido"))
    }

    @Test
    fun `registra par descubierto y resuelve su nombre`() = runBlocking {
        resolver.registrarParDescubierto("u1", "Carlos")
        assertEquals("Carlos", resolver.resolverNombre("u1"))
        val peer = resolver.obtenerPerfil("u1")
        assertNotNull(peer)
        assertEquals("Carlos", peer?.nombre)
    }

    @Test
    fun `no pisa un nombre completo con un nombre provisional mas corto o cargando`() = runBlocking {
        resolver.registrarParDescubierto("u2", "Sebastián Pérez")
        resolver.registrarParDescubierto("u2", "Sebastián P")
        assertEquals("Sebastián Pérez", resolver.resolverNombre("u2"))

        resolver.registrarParDescubierto("u2", "Cargando…")
        assertEquals("Sebastián Pérez", resolver.resolverNombre("u2"))
    }

    @Test
    fun `registra perfil recibido por BLE y actualiza foto y descripcion`() = runBlocking {
        val snapshot = SnapshotPerfil(
            usuarioId = "u3",
            nombre = "María Gómez",
            descripcion = "Investigadora Mesh",
            foto = "/local/path/avatar_u3.jpg",
            portada = "/local/path/portada_u3.jpg",
            fotoHash = "hash123",
            privado = false
        )
        resolver.registrarPerfilRecibido(snapshot)

        assertEquals("María Gómez", resolver.resolverNombre("u3"))
        assertEquals("/local/path/avatar_u3.jpg", resolver.resolverFoto("u3"))
        val perfil = resolver.obtenerPerfil("u3")
        assertEquals("Investigadora Mesh", perfil?.descripcion)
    }

    @Test
    fun `interaccion de mensaje actualiza par en Room`() = runBlocking {
        resolver.registrarInteraccionMensaje("u4", "Lucas", "/avatar_lucas.jpg")
        assertEquals("Lucas", resolver.resolverNombre("u4"))
        assertEquals("/avatar_lucas.jpg", resolver.resolverFoto("u4"))
    }

    @Test
    fun `publico a privado y eliminacion de avatar revocan copias en todos los almacenes`() = runBlocking {
        val tempDir = Files.createTempDirectory("arete_media_rev_1").toFile()
        try {
            AlmacenMediaPerfil.inicializarConDirectorio(tempDir)
            val archivoAvatar = File(tempDir, "thumb_h1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val uid = "u5"

            val snapPublico = SnapshotPerfil(
                usuarioId = uid,
                nombre = "Mía",
                descripcion = "Bio pública",
                foto = archivoAvatar.absolutePath,
                fotoHash = "h1",
                portada = "/tmp/portada_u5.jpg",
                portadaHash = "h2",
                privado = false,
                estados = listOf(EstadoPerfilSnapshot("e1", "Hola", 10L)),
                obras = listOf(ObraPerfilSnapshot("o1", "CUENTO", "Cuento", "Texto", false, 10L)),
                intereses = listOf("música"),
                hobby = "Lectura"
            )
            cachePerfil.guardarRecibido(snapPublico)
            fakeSectionDao.insertOrUpdateGustos(PeerGustosEntity(uid, "[\"música\"]"))
            fakeSectionDao.insertOrUpdateBitacora(listOf(PeerBitacoraEntity("e1", uid, "Hola")))
            fakeSectionDao.insertOrUpdateLibreria(listOf(PeerLibreriaEntity("o1", uid, "Cuento")))
            resolver.registrarPerfilRecibido(snapPublico)

            assertEquals(archivoAvatar.absolutePath, resolver.resolverFoto(uid))
            assertTrue(archivoAvatar.exists())

            // El dueño quita avatar, portada y secciones mientras sigue público
            val manSinDatos = ManifiestoPerfil(
                usuarioId = uid,
                nombre = "Mía",
                versionGlobal = 2L,
                fotoHash = null,
                portadaHash = null,
                secciones = emptyMap(),
                esPrivado = false
            )
            cachePerfil.guardarManifiestoRecibido(manSinDatos)
            resolver.registrarPerfilRecibido(cachePerfil.recibido(uid)!!)

            assertNull("Avatar eliminado no debe resolverse desde cachés viejas", resolver.resolverFoto(uid))
            assertEquals("", resolver.obtenerPerfil(uid)?.descripcion)
            assertNull(resolver.obtenerPerfil(uid)?.portada)
            assertNull(cacheUsuarios.obtener(uid)?.foto)
            assertTrue(fakeSectionDao.getBitacora(uid, "").isEmpty())
            assertTrue(fakeSectionDao.getLibreria(uid).isEmpty())
            assertNull(fakeSectionDao.getGustos(uid))
            assertFalse("Media huérfana removida del almacén de disco", archivoAvatar.exists())

            // Una respuesta tardía de media NO debe volver a asociar la foto eliminada
            resolver.actualizarRutaMediaPar(uid, "h1", "/tardia/avatar.jpg")
            assertNull(resolver.resolverFoto(uid))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `fin de amistad revoca copias privadas en Room preferencias y disco conservando nombre`() = runBlocking {
        val tempDir = Files.createTempDirectory("arete_media_rev_2").toFile()
        try {
            AlmacenMediaPerfil.inicializarConDirectorio(tempDir)
            val archivoAvatar = File(tempDir, "thumb_amigo.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
            val uid = "u6"
            amigos.add(uid)

            val snapPrivadoAmigo = SnapshotPerfil(
                usuarioId = uid,
                nombre = "Sofía",
                descripcion = "Solo amigos",
                foto = archivoAvatar.absolutePath,
                fotoHash = "hs1",
                privado = true,
                estados = listOf(EstadoPerfilSnapshot("e2", "Privado", 20L)),
                intereses = listOf("cine"),
                hobby = "Fotografía"
            )
            cachePerfil.guardarRecibido(snapPrivadoAmigo)
            fakeSectionDao.insertOrUpdateGustos(PeerGustosEntity(uid, "[\"cine\"]"))
            fakeSectionDao.insertOrUpdateBitacora(listOf(PeerBitacoraEntity("e2", uid, "Privado")))
            fakeSectionDao.insertOrUpdateLibreria(listOf(PeerLibreriaEntity("o2", uid, "Poema")))
            resolver.registrarPerfilRecibido(snapPrivadoAmigo)

            assertEquals("Solo amigos", resolver.obtenerPerfil(uid)?.descripcion)
            assertEquals(archivoAvatar.absolutePath, resolver.resolverFoto(uid))

            // Termina la amistad -> revocación en todos los almacenes
            amigos.remove(uid)
            resolver.revocarAccesoPerfil(uid, mantenerNombre = true)

            assertEquals("Sofía", resolver.resolverNombre(uid))
            assertNull(resolver.resolverFoto(uid))
            val perfil = resolver.obtenerPerfil(uid)!!
            assertFalse(perfil.esAmigo)
            assertEquals("", perfil.descripcion)
            assertNull(perfil.foto)
            assertNull(perfil.portada)
            assertTrue(fakeSectionDao.getBitacora(uid, "").isEmpty())
            assertTrue(fakeSectionDao.getLibreria(uid).isEmpty())
            assertNull(fakeSectionDao.getGustos(uid))
            assertTrue(cachePerfil.recibido(uid)!!.privado)
            assertNull(cacheUsuarios.obtener(uid)!!.foto)
            assertFalse(archivoAvatar.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `limpiarAlCerrarSesion borra pares secciones y recibidos conservando mi_perfil propio`() = runBlocking {
        cachePerfil.actualizarMiPerfil("cuentaA", "Ana", "Bio propia", privado = false)
        val peerSnap = SnapshotPerfil(
            usuarioId = "amigoA",
            nombre = "Amigo A",
            descripcion = "Bio privada",
            foto = "/tmp/a.jpg",
            fotoHash = "ha",
            privado = true,
            estados = listOf(EstadoPerfilSnapshot("ea", "Texto", 10L)),
            intereses = listOf("música")
        )
        cachePerfil.guardarRecibido(peerSnap)
        fakeSectionDao.insertOrUpdateGustos(PeerGustosEntity("amigoA", "[\"música\"]"))
        fakeSectionDao.insertOrUpdateBitacora(listOf(PeerBitacoraEntity("ea", "amigoA", "Texto")))
        fakeSectionDao.insertOrUpdateLibreria(listOf(PeerLibreriaEntity("oa", "amigoA", "Obra")))
        resolver.registrarPerfilRecibido(peerSnap)

        resolver.limpiarAlCerrarSesion()

        assertTrue(fakeDao.getAllPeers().isEmpty())
        assertTrue(fakeSectionDao.getBitacora("amigoA", "").isEmpty())
        assertTrue(fakeSectionDao.getLibreria("amigoA").isEmpty())
        assertNull(fakeSectionDao.getGustos("amigoA"))
        assertNull(cachePerfil.recibido("amigoA"))
        assertNull(cacheUsuarios.obtener("amigoA"))
        assertEquals("Ana", cachePerfil.miSnapshot("cuentaA")?.nombre)
    }
}
