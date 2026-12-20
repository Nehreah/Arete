package com.renea.arete_social.data.community

import android.content.Context
import com.renea.arete_social.data.identity.DeviceKeyManager
import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.local.room.entity.CommunityEntity
import com.renea.arete_social.data.mesh.sync.CommunityMeshSyncManager
import com.renea.arete_social.data.mesh.sync.MiniaturaPublicacionMuro
import com.renea.arete_social.data.protocol.OperationEnvelope
import com.renea.arete_social.data.protocol.OwnerSpine
import com.renea.arete_social.domain.model.Comunidad
import com.renea.arete_social.domain.repository.RepositorioComunidades
import com.renea.arete_social.domain.util.toHex
import com.renea.arete_social.domain.model.ArchivoComunidad
import com.renea.arete_social.domain.model.CambioFotoPublicacion
import com.renea.arete_social.domain.model.PublicacionMuro
import com.renea.arete_social.data.local.mural.GestorMuroComunidades
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RepositorioComunidadesLocalFirstTest {
    @get:Rule val archivosTemporales = TemporaryFolder()

    private lateinit var localRepo: CommunityRepositoryLocal
    private lateinit var remoteRepo: RepositorioComunidades
    private lateinit var identityManager: IdentityManager
    private lateinit var deviceKeyManager: DeviceKeyManager
    private lateinit var repository: RepositorioComunidadesLocalFirst

    private val testWords = listOf(
        "abandon", "ability", "able", "about", "above", "absent",
        "absorb", "abstract", "absurd", "abuse", "access", "accident"
    )

    @Before
    fun setUp() {
        localRepo = mockk(relaxed = true)
        remoteRepo = mockk(relaxed = true)
        identityManager = IdentityManager().apply { loadFromPhrase(testWords) }
        deviceKeyManager = DeviceKeyManager(keyStoreProvider = "CustomNonAndroidProvider")

        repository = RepositorioComunidadesLocalFirst(
            localRepo = localRepo,
            remoteRepo = remoteRepo,
            identityManager = identityManager,
            deviceKeyManager = deviceKeyManager,
            featureFlagP2p = true
        )
    }

    @Test
    fun testCrearComunidadLocalFirst() = runBlocking {
        coEvery {
            localRepo.createCommunity(any(), any(), any(), any(), any(), any(), "ABIERTA", null, "Arte")
        } returns Pair("comm_id_local_1234", mockk(relaxed = true))

        val creada = repository.crearComunidadConCategoria(
            nombre = "Cripto Comuna Cali",
            descripcion = "Comunidad soberana P2P",
            tipo = "ABIERTA",
            categoria = "Arte",
            fotoBytes = null,
            extension = "jpg"
        )

        assertNotNull(creada)
        assertEquals("comm_id_local_1234", creada.id)
        assertEquals("Cripto Comuna Cali", creada.nombre)
        assertEquals("ABIERTA", creada.tipo)
        assertEquals("Arte", creada.categoria)

        // Verificamos que se llamó al repositorio local soberano y NUNCA al remoto
        coVerify(exactly = 1) {
            localRepo.createCommunity("Cripto Comuna Cali", "Comunidad soberana P2P", any(), any(), any(), any(), "ABIERTA", null, "Arte")
        }
        coVerify(exactly = 0) { remoteRepo.crearComunidad(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `lider y administrador no preparan archivos de avatar`() = runBlocking {
        val propietarioAjeno = "ab".repeat(65)
        val comunidad = CommunityEntity("comunidad", "Nombre", "Descripción", propietarioAjeno, leaderIkHex = null)
        coEvery { localRepo.getCommunity("comunidad") } returns comunidad
        mockkObject(AlmacenMediaPerfil)
        try {
            val repositorio = repositorioConMedia()
            for (rol in listOf("LEADER", "ADMIN")) {
                coEvery { localRepo.getCommunity("comunidad") } returns comunidad.copy(
                    leaderIkHex = identityManager.ikPublicBytes.toHex().takeIf { rol == "LEADER" }
                )
                val fallo = runCatching {
                    repositorio.subirAvatarComunidad("comunidad", byteArrayOf(1), "jpg")
                }.exceptionOrNull()
                assertEquals("Solo el dueño puede cambiar los datos de la comunidad.", fallo?.message)
            }
            verify(exactly = 0) { AlmacenMediaPerfil.guardarAvatarComunidad(any()) }
            coVerify(exactly = 0) { localRepo.updateCommunity(any()) }
        } finally {
            unmockkObject(AlmacenMediaPerfil)
        }
    }

    @Test
    fun `el duenio firma el hash de la variante que se aplica con la operacion`() = runBlocking {
        val id = "ab".repeat(32)
        val duenio = identityManager.ikPublicBytes
        val comunidad = CommunityEntity(id, "Nombre", "Descripción", duenio.toHex(), leaderIkHex = null,
            currentEpochIdHex = "00".repeat(32), tipo = "ABIERTA")
        coEvery { localRepo.getCommunity(id) } returns comunidad
        coEvery { localRepo.getLedger(id) } returns CommunityLedger(ByteArray(32) { 0xab.toByte() }, duenio)
        val ruta = "/ruta/miniatura.jpg"
        val foto = byteArrayOf(1, 2, 3)
        val miniatura = byteArrayOf(4, 5)
        val hash = AlmacenMediaPerfil.calcularHashSha256(miniatura)
        val operacion = slot<OperationEnvelope>()
        coEvery {
            localRepo.applyOperation(id, capture(operacion), localPhotoUrl = ruta)
        } returns OwnerSpine.EvaluationStatus.CONFIRMED
        mockkObject(AlmacenMediaPerfil)
        mockkObject(MiniaturaPublicacionMuro)
        try {
            every { MiniaturaPublicacionMuro.generarJpeg(foto, 4_000) } returns miniatura
            every { AlmacenMediaPerfil.guardarAvatarComunidad(miniatura) } returns java.io.File(ruta)
            every { AlmacenMediaPerfil.leerImagenLocal(ruta, CommunityLedger.AvatarComunidad.MAX_BYTES) } returns miniatura
            val repositorio = repositorioConMedia()

            assertEquals(ruta, repositorio.subirAvatarComunidad(id, foto))
            coVerify(exactly = 0) { localRepo.updateCommunity(any()) }
            coVerify(exactly = 0) { localRepo.applyOperation(any(), any(), localPhotoUrl = any()) }
            repositorio.actualizarComunidad(id, "Nombre", "Descripción", "ABIERTA", ruta)

            val firmada = operacion.captured
            assertTrue(firmada.signatureBytes.isNotEmpty())
            val cuerpo = Json.decodeFromString<CommunityLedger.RuleChangeBody>(firmada.bodyBytes.toString(Charsets.UTF_8))
            assertEquals(CommunityLedger.AvatarComunidad(hash, miniatura.size), cuerpo.avatar)
            assertEquals(null, cuerpo.fotoUrl)
            coVerify(exactly = 0) { localRepo.updateCommunity(any()) }
        } finally {
            unmockkObject(MiniaturaPublicacionMuro)
            unmockkObject(AlmacenMediaPerfil)
        }
    }

    private fun repositorioConMedia() = RepositorioComunidadesLocalFirst(
        localRepo = localRepo,
        remoteRepo = remoteRepo,
        identityManager = identityManager,
        deviceKeyManager = deviceKeyManager,
        almacenMedia = AlmacenMediaPerfil,
        featureFlagP2p = true
    )

    @Test
    fun reemplazarAdjuntoConfirmaLaRevisionAntesDeEmitir() = runBlocking {
        val comunidadId = "ab".repeat(32)
        val autor = identityManager.ikPublicBytes.toHex()
        val anterior = PublicacionMuro(id = "post", autorId = autor, texto = "Post", imagenUri = "/original", firmaAutor = "firma")
        val fotoNueva = byteArrayOf(4, 5, 6)
        val sync = mockk<CommunityMeshSyncManager>()
        val repo = RepositorioComunidadesLocalFirst(
            localRepo = localRepo, remoteRepo = null, identityManager = identityManager,
            deviceKeyManager = deviceKeyManager, context = mockk<Context>(),
            almacenMedia = AlmacenMediaPerfil, syncManagerProveedor = { sync }, featureFlagP2p = true
        )
        coEvery { localRepo.getCommunity(comunidadId) } returns CommunityEntity(comunidadId, "Nombre", "", autor, tipo = "ABIERTA")
        every { sync.prepararPublicacionNueva(comunidadId, true, any(), fotoNueva) } answers {
            thirdArg<PublicacionMuro>().copy(imagenUri = null, miniaturaFirmada = "miniatura nueva")
        }
        every { sync.emitirPublicacion(comunidadId, any()) } returns Unit
        val guardada = slot<PublicacionMuro>()
        var discoDisponible = false
        mockkObject(AlmacenMediaPerfil)
        mockkObject(GestorMuroComunidades)
        try {
            every { AlmacenMediaPerfil.guardarFotoMural(fotoNueva) } returns "/reemplazo"
            every { AlmacenMediaPerfil.borrarFotoMural("/reemplazo") } returns Unit
            every { GestorMuroComunidades.inicializar(any()) } returns Unit
            every { GestorMuroComunidades.obtenerPublicaciones(comunidadId) } returns listOf(anterior)
            every { GestorMuroComunidades.guardarPublicacion(comunidadId, capture(guardada), confirmarEscritura = true) } answers {
                discoDisponible
            }
            val cambio = CambioFotoPublicacion.Reemplazar(fotoNueva)
            val fallo = runCatching { repo.editarPublicacionMuro(comunidadId, anterior.id, autor, anterior.texto, cambio) }
            assertTrue(fallo.isFailure)
            verify(exactly = 1) { AlmacenMediaPerfil.borrarFotoMural("/reemplazo") }
            verify(exactly = 0) { AlmacenMediaPerfil.borrarFotoMural("/original") }
            verify(exactly = 0) { sync.emitirPublicacion(any(), any()) }

            discoDisponible = true
            val editada = repo.editarPublicacionMuro(comunidadId, anterior.id, autor, anterior.texto, cambio)
            assertEquals(editada, guardada.captured)
            assertEquals(1L, editada.revision)
            assertEquals("/reemplazo", editada.imagenUri)
            assertTrue(editada.pendiente)
            verify(exactly = 1) {
                sync.emitirPublicacion(comunidadId, editada.copy(imagenUri = null, pendiente = false))
            }
        } finally {
            unmockkObject(GestorMuroComunidades)
            unmockkObject(AlmacenMediaPerfil)
        }
    }

    @Test
    fun `el archivo debe existir antes de anunciarlo y se limpia si no se publica`() = runBlocking {
        val comunidadId = "ab".repeat(32)
        val dueño = identityManager.ikPublicBytes.toHex()
        coEvery { localRepo.getCommunity(comunidadId) } returns
            CommunityEntity(comunidadId, "Nombre", "", dueño, tipo = "ABIERTA")
        val contexto = mockk<Context>()
        every { contexto.filesDir } returns archivosTemporales.root
        val repositorio = RepositorioComunidadesLocalFirst(
            localRepo, remoteRepo, identityManager, deviceKeyManager, context = contexto, featureFlagP2p = true
        )
        val bytes = byteArrayOf(3, 1, 4)
        val publicados = mutableListOf<ArchivoComunidad>()
        mockkObject(GestorMuroComunidades)
        try {
            every { GestorMuroComunidades.inicializar(contexto) } returns Unit
            every { GestorMuroComunidades.guardarArchivo(comunidadId, any(), confirmarEscritura = true) } answers {
                val archivo = secondArg<ArchivoComunidad>()
                assertArrayEquals(bytes, java.io.File(archivo.url).readBytes())
                if (archivo.nombre == "fallo.pdf") throw java.io.IOException("No se pudo guardar el inventario")
                publicados += archivo
            }

            val publicado = repositorio.subirArchivoComunidad(comunidadId, dueño, "Ana", "correcto.pdf", bytes, "application/pdf")
            val fallo = runCatching {
                repositorio.subirArchivoComunidad(comunidadId, dueño, "Ana", "fallo.pdf", bytes, "application/pdf")
            }.exceptionOrNull()
            assertTrue(fallo is java.io.IOException)
            assertEquals(listOf(publicado), publicados)
            assertEquals(listOf("${publicado.id}.dat"), java.io.File(publicado.url).parentFile?.list()?.toList())
        } finally {
            unmockkObject(GestorMuroComunidades)
        }
    }

    @Test
    fun `una migracion legada solo retira el original despues de confirmar el inventario`() = runBlocking {
        val comunidadId = "ab".repeat(32)
        val dueño = identityManager.ikPublicBytes.toHex()
        coEvery { localRepo.getCommunity(comunidadId) } returns
            CommunityEntity(comunidadId, "Nombre", "", dueño, tipo = "ABIERTA")
        val contexto = mockk<Context>()
        val almacen = mockk<com.renea.arete_social.data.local.media.AlmacenArchivosComunidad>()
        val directorio = archivosTemporales.newFolder()
        val original = java.io.File(directorio, "archivo.dat")
        val bytes = byteArrayOf(3, 1, 4)
        original.writeBytes(bytes)
        val archivo = DescriptorArchivoComunitario(identityManager).firmar(
            ArchivoComunidad(
                id = "archivo", comunidadId = comunidadId, nombre = "archivo.bin",
                url = original.path, tamanoBytes = bytes.size.toLong()
            ),
            bytes
        )
        val destino = java.io.File(directorio, "archivo.dat.cif")
        val protegida = archivo.copy(url = destino.path)
        val repo = RepositorioComunidadesLocalFirst(
            localRepo, remoteRepo, identityManager, deviceKeyManager, context = contexto, almacenArchivos = almacen
        )
        every { almacen.rutaLocal(archivo) } returns original
        every { almacen.rutaLocal(protegida) } returns destino
        every { almacen.preparar(destino, any(), archivo.tamanoBytes, checkNotNull(archivo.descriptor).sha256) } answers {
            assertArrayEquals(bytes, secondArg<java.io.InputStream>().readBytes())
            java.io.File.createTempFile("protegido-", ".tmp", directorio).apply { writeText("copia cifrada") }
        }
        var inventario = archivo
        var confirmar = false
        mockkObject(GestorMuroComunidades)
        try {
            every { GestorMuroComunidades.inicializar(contexto) } returns Unit
            every { GestorMuroComunidades.obtenerArchivos(comunidadId) } answers { listOf(inventario) }
            every { GestorMuroComunidades.guardarArchivo(comunidadId, protegida, confirmarEscritura = true) } answers {
                assertTrue(original.isFile && destino.isFile)
                if (!confirmar) throw java.io.IOException("Escritura de prueba fallida")
                inventario = protegida
            }
            assertEquals(archivo, repo.prepararArchivoParaAbrir(comunidadId, archivo.id))
            assertArrayEquals(bytes, original.readBytes())

            confirmar = true
            assertEquals(protegida, repo.prepararArchivoParaAbrir(comunidadId, archivo.id))
            assertTrue(!original.exists() && destino.isFile)
            assertEquals(protegida, repo.prepararArchivoParaAbrir(comunidadId, archivo.id))
        } finally {
            unmockkObject(GestorMuroComunidades)
        }
    }

    @Test
    fun testListarComunidadesCombinesLocalesAndRemotas() = runBlocking {
        val remota = Comunidad(
            id = "remota-1",
            nombre = "Pública Remota",
            descripcion = "En servidor",
            tipo = "PUBLICA",
            chatId = "remota-1"
        )
        val local = CommunityEntity(
            communityIdHex = "local-1",
            name = "Abierta Local",
            description = "En Room",
            ownerIkHex = "aabb",
            leaderIkHex = null,
            tipo = "ABIERTA"
        )

        coEvery { remoteRepo.listarComunidades() } returns listOf(remota)
        coEvery { localRepo.getAllCommunities() } returns listOf(local)

        val lista = repository.listarComunidades()
        assertEquals(2, lista.size)
        assertTrue(lista.any { it.id == "remota-1" })
        assertTrue(lista.any { it.id == "local-1" })
    }

    @Test
    fun testListarComunidadesOfflineGracefulDegradation() = runBlocking {
        val local = CommunityEntity(
            communityIdHex = "local-1",
            name = "Abierta Local Offline",
            description = "En Room",
            ownerIkHex = "aabb",
            leaderIkHex = null,
            tipo = "ABIERTA"
        )

        // Simular fallo de red hacia remoto
        coEvery { remoteRepo.listarComunidades() } throws RuntimeException("Sin conexión")
        coEvery { localRepo.getAllCommunities() } returns listOf(local)

        val lista = repository.listarComunidades()
        assertEquals(1, lista.size)
        assertEquals("local-1", lista[0].id)
        assertEquals("Abierta Local Offline", lista[0].nombre)
    }

    @Test
    fun testObtenerComunidadLocalPrecedence() = runBlocking {
        val local = CommunityEntity(
            communityIdHex = "local-target",
            name = "Comunidad Encontrada Local",
            description = "Room",
            ownerIkHex = "aabb",
            leaderIkHex = null,
            tipo = "ABIERTA"
        )

        coEvery { localRepo.getCommunity("local-target") } returns local

        val encontrada = repository.obtenerComunidad("local-target")
        assertNotNull(encontrada)
        assertEquals("local-target", encontrada?.id)
        assertEquals("Comunidad Encontrada Local", encontrada?.nombre)

        // No debe consultar al repositorio remoto si ya existe en el almacenamiento local
        coVerify(exactly = 0) { remoteRepo.obtenerComunidad("local-target") }
    }

    @Test
    fun testListarComunidadesExcluyeDisueltas() = runBlocking {
        val activa = CommunityEntity(
            communityIdHex = "comm-activa",
            name = "Activa",
            description = "Desc",
            ownerIkHex = "aabb",
            isDissolved = false,
            tipo = "ABIERTA"
        )
        val disuelta = CommunityEntity(
            communityIdHex = "comm-disuelta",
            name = "Disuelta",
            description = "Desc",
            ownerIkHex = "aabb",
            isDissolved = true
        )
        coEvery { remoteRepo.listarComunidades() } returns emptyList()
        coEvery { localRepo.getAllCommunities() } returns listOf(activa, disuelta)
        coEvery { localRepo.getCommunity("comm-disuelta") } returns disuelta

        val lista = repository.listarComunidades()
        assertEquals(1, lista.size)
        assertEquals("comm-activa", lista[0].id)
        assertEquals(null, repository.obtenerComunidad("comm-disuelta"))
    }

    @Test
    fun testListarMiembrosYRolesTraducenIkAUsuarioYNormalizanModerador() = runBlocking {
        val ikHex = "04" + "a".repeat(128)
        val uuidUsuario = "usuario-sesion-1"
        val resolver = mockk<com.renea.arete_social.domain.repository.ResolverIdentidad> {
            io.mockk.every { usuarioDe(ikHex) } returns uuidUsuario
            io.mockk.every { ikDe(uuidUsuario) } returns ikHex
            io.mockk.every { mismoUsuario(any(), any()) } answers {
                val a = firstArg<String>()
                val b = secondArg<String>()
                a == b || (setOf(a, b) == setOf(ikHex, uuidUsuario))
            }
            io.mockk.every { esMio(any()) } returns false
        }
        val repoConResolver = RepositorioComunidadesLocalFirst(
            localRepo = localRepo,
            remoteRepo = remoteRepo,
            identityManager = identityManager,
            deviceKeyManager = deviceKeyManager,
            featureFlagP2p = true,
            resolverIdentidad = resolver
        )
        val comm = CommunityEntity(
            communityIdHex = "aa".repeat(32),
            name = "Comuna",
            description = "Desc",
            ownerIkHex = ikHex,
            leaderIkHex = null,
            tipo = "ABIERTA"
        )
        coEvery { localRepo.getCommunity(comm.communityIdHex) } returns comm
        coEvery { localRepo.getActiveMembers(comm.communityIdHex) } returns listOf(
            com.renea.arete_social.data.local.room.entity.CommunityMemberEntity(
                communityIdHex = comm.communityIdHex,
                authorIkHex = ikHex,
                role = "OWNER",
                status = "ACTIVE",
                joinedAtOwnerSeq = 1L
            )
        )
        coEvery { localRepo.getLedger(comm.communityIdHex) } throws IllegalStateException("sin ledger")

        val ids = repoConResolver.listarMiembrosIds(comm.communityIdHex)
        assertEquals(listOf(uuidUsuario), ids)
        assertEquals("OWNER", repoConResolver.obtenerRolMiembro(comm.communityIdHex, uuidUsuario))
        assertTrue(repoConResolver.esMiembro(comm.communityIdHex, uuidUsuario))

        val cambioAjeno = runCatching {
            repoConResolver.actualizarComunidad(comm.communityIdHex, "Comuna 2", "Nueva desc", comm.tipo, null)
        }
        assertTrue(cambioAjeno.exceptionOrNull() is IllegalStateException)
        coVerify(exactly = 0) { localRepo.updateCommunity(any()) }
    }
}
