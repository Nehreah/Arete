package com.renea.arete_social.data.community

import androidx.room.Room
import com.renea.arete_social.data.identity.DeviceKeyManager
import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.data.identity.SignatureManager
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.protocol.OperationEnvelope
import com.renea.arete_social.data.protocol.OwnerSpine
import com.renea.arete_social.domain.repository.ResolverIdentidad
import com.renea.arete_social.domain.util.hexToByteArray
import com.renea.arete_social.domain.util.toHex
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class CommunityRepositoryLocalTest {

    private lateinit var db: AppLocalDatabase
    private lateinit var ownerIdentity: IdentityManager
    private lateinit var intruderIdentity: IdentityManager
    private lateinit var memberIdentity: IdentityManager
    private lateinit var epochKeyManager: EpochKeyManager
    private lateinit var protector: EpochKeyStorageProtector
    private lateinit var signatureManager: SignatureManager
    private lateinit var localRepo: CommunityRepositoryLocal

    @Before
    fun setUp() {
        val ctx = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(ctx, AppLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        ownerIdentity = IdentityManager().apply {
            loadFromPhrase(
                listOf("abandon", "ability", "able", "about", "above", "absent", "absorb", "abstract", "absurd", "abuse", "access", "accident")
            )
        }
        intruderIdentity = IdentityManager().apply {
            loadFromPhrase(
                listOf("zoo", "zero", "zone", "yield", "year", "yard", "wrap", "world", "word", "wood", "woman", "wolf")
            )
        }
        memberIdentity = IdentityManager().apply {
            loadFromPhrase(
                listOf("letter", "advice", "cage", "absurd", "amount", "above", "abuse", "acid", "acoustic", "acquire", "across", "act")
            )
        }

        epochKeyManager = EpochKeyManager()
        protector = EpochKeyStorageProtector(keyStoreProvider = "CustomNonAndroidProvider")
        signatureManager = SignatureManager()
        localRepo = CommunityRepositoryLocal(db, signatureManager, epochKeyManager, protector)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `la segunda cuenta no consulta ni rehidrata claves privadas de la primera`() = runBlocking {
        val ownerIk = ownerIdentity.ikPublicBytes.toHex()
        var cuenta = ownerIk
        val repo = CommunityRepositoryLocal(db, signatureManager, epochKeyManager, protector) { cuenta }
        val (id, _) = repo.createCommunity(
            name = "Privada",
            description = "",
            ownerIk = ownerIdentity.ikPublicBytes,
            deviceId = ownerIdentity.getOrLoadDeviceId(),
            deviceEpoch = 1,
            dksPrivateKey = ownerIdentity.ikPrivateKey,
            tipo = "PRIVADA"
        )
        val clave = repo.getCurrentEpochKeyPair(id)!!.second
        cuenta = intruderIdentity.ikPublicBytes.toHex()
        repo.clearEpochKeysForCommunity(id)
        assertTrue(repo.getActiveCommunityIds().isEmpty())
        assertNull(repo.getCurrentEpochKeyPair(id))
        repo.rehydrateAllEpochKeys()
        assertNull(epochKeyManager.getCurrentEpochId(id.hexToByteArray()))

        cuenta = ownerIk
        assertEquals(listOf(id), repo.getActiveCommunityIds())
        assertArrayEquals(clave, repo.getCurrentEpochKeyPair(id)!!.second)
    }

    @Test
    fun `limpiar sesion y rehidratar sin reiniciar proceso reconstruye ledger y claves desde Room`() = runBlocking {
        val repoOwner = RepositorioComunidadesLocalFirst(
            localRepo = localRepo,
            identityManager = ownerIdentity,
            deviceKeyManager = DeviceKeyManager(keyStoreProvider = "CustomNonAndroidProvider"),
            featureFlagP2p = true
        )

        val creada = repoOwner.crearComunidad("Comuna Soberana", "Desc", "PRIVADA", null, "jpg")
        val commBytes = creada.id.hexToByteArray()
        val parOriginal = localRepo.getCurrentEpochKeyPair(creada.id)!!

        // Unirse otro miembro (simula aprobación en ledger + Room)
        val memberIkHex = memberIdentity.ikPublicBytes.toHex()
        val statePre = localRepo.getLedger(creada.id).getState()
        val acceptBody = kotlinx.serialization.json.Json.encodeToString(
            CommunityLedger.RoleDesignateBody.serializer(),
            CommunityLedger.RoleDesignateBody(targetIkHex = memberIkHex, role = "MEMBER")
        ).toByteArray(Charsets.UTF_8)
        val acceptOp = signatureManager.signOperation(
            OperationEnvelope(
                version = 1,
                operationType = OperationEnvelope.TYPE_JOIN_ACCEPT,
                communityId = commBytes,
                authorIk = ownerIdentity.ikPublicBytes,
                deviceId = ownerIdentity.getOrLoadDeviceId(),
                deviceEpoch = 1,
                deviceSeq = statePre.currentHeadSeq + 1,
                prevOpHash = statePre.currentHeadHash,
                ownerHeadSeq = statePre.currentHeadSeq,
                ownerHeadHash = statePre.currentHeadHash,
                epochId = parOriginal.first,
                timestamp = System.currentTimeMillis(),
                bodyBytes = acceptBody
            ),
            ownerIdentity.ikPrivateKey
        )
        assertEquals(OwnerSpine.EvaluationStatus.CONFIRMED, localRepo.applyOperation(creada.id, acceptOp))
        assertTrue(repoOwner.esMiembro(creada.id, memberIkHex))

        // Cerrar sesión: limpia claves y ledgers en RAM sin destruir Room ni reiniciar proceso
        localRepo.clearSessionCache()
        assertNull(epochKeyManager.getCurrentEpochId(commBytes))

        // Reabrir sesión sin reiniciar proceso: rehydrateAllEpochKeys + getLedger reconstruyen todo
        localRepo.rehydrateAllEpochKeys()
        val epochRehidratado = epochKeyManager.getCurrentEpochId(commBytes)
        assertNotNull(epochRehidratado)
        assertArrayEquals(parOriginal.first, epochRehidratado)
        assertArrayEquals(parOriginal.second, epochKeyManager.getEpochKey(commBytes, epochRehidratado!!))

        val ledgerRehidratado = localRepo.getLedger(creada.id)
        assertEquals(2, ledgerRehidratado.getState().members.count { it.value.status == CommunityMemberState.MemberStatus.ACTIVE })
        assertTrue(repoOwner.esMiembro(creada.id, memberIkHex))
    }

    @Test
    fun `mutaciones no autorizadas o sin IK no divergen Room del ledger y disolver preserva head`() = runBlocking {
        val memberIkHex = memberIdentity.ikPublicBytes.toHex()
        val resolver = object : ResolverIdentidad {
            override fun miUsuarioId(): String = "usr-owner"
            override fun miIkHex(): String = ownerIdentity.ikPublicBytes.toHex()
            override fun usuarioDe(ikHex: String): String? =
                if (ikHex.equals(memberIkHex, true)) "usr-miembro" else null
            override fun ikDe(usuarioId: String): String? =
                if (usuarioId == "usr-miembro") memberIkHex else null
            override fun registrarVinculo(usuarioId: String, ikHex: String) = Unit
            override fun mismoUsuario(a: String?, b: String?): Boolean =
                a != null && b != null && (a.equals(b, true) || setOf(a.lowercase(), b.lowercase()) == setOf(memberIkHex, "usr-miembro"))
            override fun esMio(identificador: String?): Boolean =
                identificador != null && identificador.equals(intruderIdentity.ikPublicBytes.toHex(), true)
        }

        val repoOwner = RepositorioComunidadesLocalFirst(
            localRepo = localRepo,
            identityManager = ownerIdentity,
            deviceKeyManager = DeviceKeyManager(keyStoreProvider = "CustomNonAndroidProvider"),
            featureFlagP2p = true,
            resolverIdentidad = resolver
        )
        val repoIntruder = RepositorioComunidadesLocalFirst(
            localRepo = localRepo,
            identityManager = intruderIdentity,
            deviceKeyManager = DeviceKeyManager(keyStoreProvider = "CustomNonAndroidProvider"),
            featureFlagP2p = true,
            resolverIdentidad = resolver
        )

        val creada = repoOwner.crearComunidad("Comuna Atomic", "Base", "PRIVADA", null, "jpg")

        // Aprobar miembro válidamente
        val state0 = localRepo.getLedger(creada.id).getState()
        val kpg = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
        val dkaHex = kpg.generateKeyPair().public.encoded.toHex()
        val joinBody = kotlinx.serialization.json.Json.encodeToString(
            CommunityJoinRequests.JoinRequestPayload.serializer(),
            CommunityJoinRequests.JoinRequestPayload(memberIkHex, dkaHex, "Miembro", "", System.currentTimeMillis())
        ).toByteArray(Charsets.UTF_8)
        val reqOp = signatureManager.signOperation(
            OperationEnvelope(
                version = 1,
                operationType = OperationEnvelope.TYPE_JOIN_REQUEST,
                communityId = creada.id.hexToByteArray(),
                authorIk = memberIdentity.ikPublicBytes,
                deviceId = memberIdentity.getOrLoadDeviceId(),
                deviceEpoch = 1,
                deviceSeq = 1L,
                prevOpHash = ByteArray(32),
                ownerHeadSeq = state0.currentHeadSeq,
                ownerHeadHash = state0.currentHeadHash,
                epochId = localRepo.getCurrentEpochKeyPair(creada.id)!!.first,
                timestamp = System.currentTimeMillis(),
                bodyBytes = joinBody
            ),
            memberIdentity.ikPrivateKey
        )
        assertEquals(OwnerSpine.EvaluationStatus.CONFIRMED, localRepo.applyOperation(creada.id, reqOp))
        assertEquals(listOf(memberIkHex), repoOwner.listarSolicitudesPendientes(creada.id))

        repoOwner.aprobarMiembro(creada.id, "usr-miembro")
        assertTrue(repoOwner.listarSolicitudesPendientes(creada.id).isEmpty())
        assertEquals("MEMBER", repoOwner.obtenerRolMiembro(creada.id, "usr-miembro"))

        // Intruso intenta expulsar, asignar rol o transferir liderazgo -> ni Room ni Ledger cambian
        assertTrue(runCatching { repoIntruder.expulsarMiembro(creada.id, "usr-miembro") }.isFailure)
        repoIntruder.asignarRol(creada.id, "usr-miembro", "ADMIN")
        repoIntruder.transferirLiderazgo(creada.id, "usr-miembro")
        // Objetivo sin IK conocida tampoco muta Room
        repoOwner.expulsarMiembro(creada.id, "id-desconocido-sin-ik")
        repoOwner.asignarRol(creada.id, "id-desconocido-sin-ik", "ADMIN")

        assertTrue(repoOwner.esMiembro(creada.id, "usr-miembro"))
        assertEquals("MEMBER", repoOwner.obtenerRolMiembro(creada.id, "usr-miembro"))
        assertNull(localRepo.getCommunity(creada.id)?.leaderIkHex)

        // Dueño no puede salir por salirDeComunidad; solo disuelve
        repoOwner.salirDeComunidad(creada.id, ownerIdentity.ikPublicBytes.toHex())
        assertTrue(repoOwner.esMiembro(creada.id, ownerIdentity.ikPublicBytes.toHex()))

        // Dueño disuelve -> Room refleja isDissolved = true y conserva currentHeadSeq avanzado (no pisado)
        val seqAntesDisolver = localRepo.getCommunity(creada.id)!!.currentHeadSeq
        repoOwner.eliminarComunidad(creada.id)
        val disuelta = localRepo.getCommunity(creada.id)!!
        assertTrue(disuelta.isDissolved)
        assertEquals(seqAntesDisolver + 1, disuelta.currentHeadSeq)
        assertNull(repoOwner.obtenerComunidad(creada.id))
    }
}
