package com.renea.arete_social.data.community

import com.renea.arete_social.data.identity.DeviceKeyManager
import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.data.local.room.entity.CommunityEntity
import com.renea.arete_social.domain.model.Comunidad
import com.renea.arete_social.domain.repository.RepositorioComunidades
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RepositorioComunidadesLocalFirstTest {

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
