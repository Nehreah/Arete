package com.renea.arete_social.data.community

import android.util.Base64
import androidx.room.withTransaction
import com.renea.arete_social.data.crypto.CifradorE2eeAndroid
import com.renea.arete_social.data.crypto.GestorIdentidadEcdsa
import com.renea.arete_social.data.crypto.PinesIdentidad
import com.renea.arete_social.data.identity.DeviceKeyManager
import com.renea.arete_social.data.identity.GestorResolverIdentidad
import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.data.identity.SignatureManager
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.local.room.dao.CommunityDao
import com.renea.arete_social.data.local.room.dao.LedgerDao
import com.renea.arete_social.data.local.room.dao.PeerProfileDao
import com.renea.arete_social.data.local.room.entity.CommunityEntity
import com.renea.arete_social.data.local.room.entity.CommunityMemberEntity
import com.renea.arete_social.data.local.room.entity.EpochKeyEntity
import com.renea.arete_social.data.local.room.entity.LedgerOperationEntity
import com.renea.arete_social.data.mesh.MessageRouterMesh
import com.renea.arete_social.data.mesh.ProteccionMesh
import com.renea.arete_social.data.mesh.sync.CommunityMeshSyncManager
import com.renea.arete_social.data.mesh.sync.CommunitySyncProtocol
import com.renea.arete_social.data.mesh.sync.PruebasAltaPrivada
import com.renea.arete_social.data.remote.BuzonCiegoCripto
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.util.hexToByteArray
import com.renea.arete_social.domain.util.toHex
import com.renea.arete_social.feature.auth.GestorSesionLocal
import com.renea.arete_social.testutils.FakeSharedPreferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class ComunidadPrivadaFlujoTest {

    private val testDispatcher = StandardTestDispatcher()

    private class NodoPrueba(
        val usuarioId: String,
        words: List<String>,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher
    ) {
        val identityManager = IdentityManager().apply { loadFromPhrase(words) }
        val deviceId: UUID = UUID.nameUUIDFromBytes(usuarioId.toByteArray())
        val deviceKeyManager = DeviceKeyManager(keyStoreProvider = "CustomNonAndroidProvider")
        val signatureManager = SignatureManager()
        val epochKeyManager = EpochKeyManager()
        val protector = EpochKeyStorageProtector(keyStoreProvider = "CustomNonAndroidProvider")
        val cifrador = CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        val gestorIdentidad = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val pines = PinesIdentidad(prefsOverride = FakeSharedPreferences())
        val resolver = GestorResolverIdentidad(identityManager) { usuarioId }

        val communities = linkedMapOf<String, CommunityEntity>()
        val members = linkedMapOf<Pair<String, String>, CommunityMemberEntity>()
        val operations = linkedMapOf<String, LedgerOperationEntity>()
        val epochKeys = linkedMapOf<Pair<String, String>, EpochKeyEntity>()
        val entregas = linkedMapOf<Pair<String, String>, com.renea.arete_social.data.local.room.entity.CommunityDeliveryEntity>()

        val communityDao: CommunityDao = mockk(relaxed = true)
        val ledgerDao: LedgerDao = mockk(relaxed = true)
        val peerProfileDao: PeerProfileDao = mockk(relaxed = true)
        val database: AppLocalDatabase = mockk(relaxed = true)

        val transportQueue = mutableListOf<Pair<String?, PaqueteMesh>>()

        val router = MessageRouterMesh(
            usuarioIdProveedor = { usuarioId },
            gestorIdentidad = gestorIdentidad,
            pinesIdentidad = pines,
            e2eePubProveedor = { cifrador.obtenerClavePublicaPropia(usuarioId) },
            resolverIdentidad = resolver,
            cifradorE2ee = cifrador
        )

        val localRepo: CommunityRepositoryLocal
        val syncManager: CommunityMeshSyncManager
        val repo: RepositorioComunidadesLocalFirst

        init {
            every { database.communityDao() } returns communityDao
            every { database.ledgerDao() } returns ledgerDao
            every { database.peerProfileDao() } returns peerProfileDao
            coEvery { database.withTransaction(any<suspend () -> Any?>()) } coAnswers {
                secondArg<suspend () -> Any?>().invoke()
            }

            coEvery { communityDao.insertCommunity(any()) } answers {
                val c = firstArg<CommunityEntity>()
                communities.putIfAbsent(c.communityIdHex, c)
                Unit
            }
            coEvery { communityDao.updateCommunity(any()) } answers {
                val c = firstArg<CommunityEntity>()
                communities[c.communityIdHex] = c
            }
            coEvery { communityDao.upsertCommunity(any()) } answers {
                val c = firstArg<CommunityEntity>()
                communities[c.communityIdHex] = c
            }
            coEvery { communityDao.getCommunity(any()) } answers { communities[firstArg()] }
            coEvery { communityDao.getAllCommunities() } answers { communities.values.toList() }
            every { communityDao.observeCommunity(any()) } answers { flowOf(communities[firstArg()]) }
            coEvery { communityDao.updateEpoch(any(), any(), any()) } answers {
                val id = firstArg<String>()
                val ep = secondArg<String>()
                communities[id]?.let { communities[id] = it.copy(currentEpochIdHex = ep) }
                Unit
            }
            coEvery { communityDao.upsertMember(any()) } answers {
                val m = firstArg<CommunityMemberEntity>()
                members[m.communityIdHex to m.authorIkHex.lowercase()] = m
            }
            coEvery { communityDao.getActiveMembers(any()) } answers {
                val id = firstArg<String>()
                members.values.filter { it.communityIdHex == id && it.status == "ACTIVE" }
            }
            coEvery { communityDao.getPendingRequests(any()) } answers {
                val id = firstArg<String>()
                members.values.filter { it.communityIdHex == id && it.status == "REQUESTED" }
            }
            coEvery { communityDao.getMember(any(), any()) } answers {
                val id = firstArg<String>()
                val ik = secondArg<String>().lowercase()
                members[id to ik]
            }
            coEvery { communityDao.updateMemberStatus(any(), any(), any(), any()) } answers {
                val id = firstArg<String>()
                val ik = secondArg<String>().lowercase()
                val st = thirdArg<String>()
                members[id to ik]?.let { members[id to ik] = it.copy(status = st) }
                Unit
            }
            coEvery { communityDao.updateMemberRole(any(), any(), any(), any()) } answers {
                val id = firstArg<String>()
                val ik = secondArg<String>().lowercase()
                val rol = thirdArg<String>()
                members[id to ik]?.let { members[id to ik] = it.copy(role = rol) }
                Unit
            }

            coEvery { ledgerDao.insertOperation(any()) } answers {
                val op = firstArg<LedgerOperationEntity>()
                if (operations.containsKey(op.opIdHex)) -1L else {
                    operations[op.opIdHex] = op
                    1L
                }
            }
            coEvery { ledgerDao.getOperation(any()) } answers { operations[firstArg()] }
            coEvery { ledgerDao.operacionesAnterioresAlAlta(any(), any(), any(), any(), any()) } answers {
                val comunidad = firstArg<String>()
                val aprobacion = secondArg<String>()
                val cursor = thirdArg<String?>()
                val tipos = arg<List<Int>>(3)
                val limite = arg<Int>(4)
                operations.values.takeWhile { it.opIdHex != aprobacion }
                    .let { anteriores ->
                        if (cursor == null) anteriores else anteriores.dropWhile { it.opIdHex != cursor }.drop(1)
                    }
                    .filter { it.communityIdHex == comunidad && it.validationStatus == "CONFIRMED" && it.operationType in tipos }
                    .take(limite)
            }
            coEvery { ledgerDao.getOperationsForCommunity(any()) } answers {
                val id = firstArg<String>()
                operations.values.filter { it.communityIdHex == id }
                    .sortedWith(compareBy<LedgerOperationEntity> { it.ownerHeadSeq }.thenBy { it.deviceSeq })
            }
            coEvery { ledgerDao.getOperationsByType(any(), any()) } answers {
                val id = firstArg<String>()
                val type = secondArg<Int>()
                operations.values.filter { it.communityIdHex == id && it.operationType == type }
                    .sortedByDescending { it.storedAtMs }
            }
            coEvery { ledgerDao.getOwnerHead(any()) } answers {
                val id = firstArg<String>()
                operations.values.filter { it.communityIdHex == id }.maxByOrNull { it.ownerHeadSeq }
            }
            coEvery { ledgerDao.getOperationsInRange(any(), any(), any()) } answers {
                val id = firstArg<String>()
                val from = secondArg<Long>()
                val to = thirdArg<Long>()
                operations.values.filter { it.communityIdHex == id && it.ownerHeadSeq in from..to }
                    .sortedBy { it.ownerHeadSeq }
            }
            coEvery { ledgerDao.upsertEpochKey(any()) } answers {
                val e = firstArg<EpochKeyEntity>()
                epochKeys[e.communityIdHex to e.epochIdHex] = e
            }
            coEvery { ledgerDao.getEpochKey(any(), any()) } answers {
                epochKeys[firstArg<String>() to secondArg<String>()]
            }
            coEvery { ledgerDao.enqueueDeliveries(any()) } answers {
                firstArg<List<com.renea.arete_social.data.local.room.entity.CommunityDeliveryEntity>>().forEach {
                    entregas.putIfAbsent(it.opId to it.recipientIk, it)
                }
            }
            coEvery { ledgerDao.pendingDeliveries(any(), any()) } answers {
                val ik = firstArg<String>()
                val ahora = secondArg<Long>()
                entregas.values.filter { it.senderIk == ik && it.nextAttemptMs <= ahora }
            }
            coEvery { ledgerDao.findDeliveries(any(), any(), any()) } answers {
                val opId = firstArg<String>()
                val ik = secondArg<String>()
                val comunidad = thirdArg<String>()
                entregas.values.filter { it.opId == opId && it.senderIk == ik && it.communityId == comunidad }
            }
            coEvery { ledgerDao.deferDelivery(any(), any(), any()) } answers {
                val id = firstArg<String>() to secondArg<String>()
                entregas[id]?.let { entregas[id] = it.copy(nextAttemptMs = thirdArg()) }
                Unit
            }
            coEvery { ledgerDao.confirmDelivery(any(), any(), any(), any()) } answers {
                val id = firstArg<String>() to secondArg<String>()
                val entrega = entregas[id]
                if (entrega?.senderIk == thirdArg<String>() && entrega.communityId == arg<String>(3)) {
                    entregas.remove(id)
                    1
                } else 0
            }
            coEvery { ledgerDao.getAllEpochKeys(any()) } answers {
                val id = firstArg<String>()
                epochKeys.values.filter { it.communityIdHex == id }
            }
            coEvery { ledgerDao.demoteNonCanonicalEpochs(any(), any()) } answers {
                val id = firstArg<String>()
                val canonical = secondArg<String>()
                epochKeys.entries.forEach { (k, v) ->
                    if (k.first == id && k.second != canonical) {
                        epochKeys[k] = v.copy(isCanonical = false)
                    }
                }
            }
            coEvery { ledgerDao.deleteEpochKeysForCommunity(any()) } answers {
                val id = firstArg<String>()
                epochKeys.keys.removeIf { it.first == id }
            }

            localRepo = CommunityRepositoryLocal(database, signatureManager, epochKeyManager, protector)
            syncManager = CommunityMeshSyncManager(
                database = database,
                messageRouter = router,
                miUsuarioIdProveedor = { usuarioId },
                communityRepositoryLocal = localRepo,
                ioDispatcher = dispatcher,
                resolverIdentidad = resolver,
                signatureManager = signatureManager,
                clavesEpoca = epochKeyManager,
                identidadMuro = identityManager,
                deviceKeyManager = deviceKeyManager,
                deviceIdProvider = { deviceId }
            )
            repo = RepositorioComunidadesLocalFirst(
                localRepo = localRepo,
                remoteRepo = null,
                identityManager = identityManager,
                deviceKeyManager = deviceKeyManager,
                featureFlagP2p = true,
                syncManagerProveedor = { syncManager },
                deviceIdProvider = { deviceId },
                resolverIdentidad = resolver
            )
        }

        fun registrarEn(otro: NodoPrueba) {
            otro.cifrador.guardarClavePublicaConocida(usuarioId, cifrador.obtenerClavePublicaPropia(usuarioId), "verificado")
            val pubFirma = gestorIdentidad.obtenerClavePublicaBase64()!!
            otro.pines.fijar(usuarioId, pubFirma, com.renea.arete_social.data.crypto.EstadoVerificacionIdentidad.VERIFICADO)
            val captura = PeerConnectionConCaptura(usuarioId, otro.transportQueue)
            otro.router.registrarPeer(captura)
        }
    }

    private class PeerConnectionConCaptura(
        id: String,
        private val outQueue: MutableList<Pair<String?, PaqueteMesh>>
    ) : PeerConnection {
        override val dispositivo = Dispositivo(
            id = "ble:$id",
            nombre = id,
            señal = -50,
            ultimaConexion = System.currentTimeMillis(),
            usuarioId = id,
            distanciaMetros = 1.0
        )
        override suspend fun conectar(): Boolean = true
        override suspend fun desconectar() = Unit
        override suspend fun enviar(paquete: PaqueteMesh): Boolean {
            outQueue += paquete.destinatarioId to paquete
            return true
        }
        override fun observarPaquetes(): Flow<PaqueteMesh> = emptyFlow()
        override fun estaConectado(): Boolean = true
    }

    @Before
    fun setUp() {
        GestorSesionLocal.inicializarConPrefs(FakeSharedPreferences())
        mockkStatic(Base64::class)
        every { Base64.encodeToString(any(), any()) } answers {
            java.util.Base64.getEncoder().encodeToString(firstArg<ByteArray>())
        }
        every { Base64.decode(any<String>(), any()) } answers {
            java.util.Base64.getDecoder().decode(firstArg<String>())
        }
        mockkStatic("androidx.room.RoomDatabaseKt")
    }

    @After
    fun tearDown() {
        unmockkStatic("androidx.room.RoomDatabaseKt")
        unmockkStatic(Base64::class)
    }

    @Test
    fun flujoCompletoAltaPrivadaInvitacionEntregaClaveYRotacionPorExpulsion() = runTest(testDispatcher) {
        val ana = NodoPrueba("usr-ana", listOf("abandon", "ability", "able", "about", "above", "absent", "absorb", "abstract", "absurd", "abuse", "access", "accident"), testDispatcher)
        val leo = NodoPrueba("usr-leo", listOf("legal", "winner", "thank", "year", "wave", "sausage", "worth", "useful", "legal", "winner", "thank", "yellow"), testDispatcher)
        val carol = NodoPrueba("usr-carol", listOf("zoo", "zoo", "zoo", "zoo", "zoo", "zoo", "zoo", "zoo", "zoo", "zoo", "zoo", "wrong"), testDispatcher)
        val eve = NodoPrueba("usr-eve", listOf("letter", "advice", "cage", "absurd", "amount", "silly", "amount", "acoustic", "allow", "above", "absurd", "actor"), testDispatcher)

        val nodos = mapOf(
            ana.usuarioId to ana,
            leo.usuarioId to leo,
            carol.usuarioId to carol,
            eve.usuarioId to eve
        )
        listOf(ana, leo, carol, eve).forEach { a ->
            listOf(ana, leo, carol, eve).filter { it !== a }.forEach { b -> b.registrarEn(a) }
        }

        val sinConexion = mutableSetOf<String>()
        var paginasParaLeo = 0
        var paginasPerdidas = 0
        suspend fun drenarTodos(espia: MutableList<PaqueteMesh>) {
            var progreso: Boolean
            do {
                progreso = false
                for (n in nodos.values) {
                    if (n.transportQueue.isNotEmpty()) {
                        progreso = true
                        val items = n.transportQueue.toList()
                        n.transportQueue.clear()
                        for ((dest, paq) in items) {
                            espia += paq
                            val destinos = if (dest != null) listOfNotNull(nodos[dest]) else nodos.values.filter { it !== n }
                            for (rec in destinos) {
                                if (rec.usuarioId in sinConexion) continue
                                if (rec === leo && n === ana &&
                                    ProteccionMesh(rec.cifrador).abrir(paq, rec.usuarioId)
                                        ?.contenido?.startsWith(PruebasAltaPrivada.PAGINA) == true
                                ) {
                                    paginasParaLeo++
                                    if (paginasParaLeo == 2) {
                                        paginasPerdidas++
                                        continue
                                    }
                                }
                                rec.router.enrutar(paq, "ble:${n.usuarioId}")
                            }
                        }
                    }
                }
                testScheduler.runCurrent()
            } while (progreso)
        }

        // Suscribir cada CommunityMeshSyncManager al flujo de su MessageRouterMesh
        val jobs = nodos.values.map { nodo ->
            backgroundScope.launch {
                nodo.router.todosLosPaquetesEntrantes().collect { paquete ->
                    if (paquete.chatId.startsWith(CommunityMeshSyncManager.CHAT_PREFIX)) {
                        nodo.syncManager.procesarPaqueteMesh(paquete)
                    }
                }
            }
        }

        // 1. Ana crea una comunidad PRIVADA
        val comunidad = ana.repo.crearComunidad("Círculo Privado", "Solo con invitación", "PRIVADA")
        advanceUntilIdle()
        val espiaRed = mutableListOf<PaqueteMesh>()
        drenarTodos(espiaRed)
        advanceUntilIdle()

        // Ni Leo, ni Carol, ni Eve tienen la comunidad aún (no se filtra por anuncio general)
        assertNull(leo.repo.obtenerComunidad(comunidad.id))
        assertNull(eve.repo.obtenerComunidad(comunidad.id))

        // Un tercero (Eve) no puede leer nada ni inyectar génesis privada por inventario ordinario
        val genesisHex = ana.localRepo.getLedger(comunidad.id).getOperation(comunidad.id)!!.encodeFullOperation().toHex()
        val respMaliciosa = CommunitySyncProtocol.InventoryResponse(comunidad.id, listOf(genesisHex))
        val paqMalicioso = PaqueteMesh(
            id = "mal-1",
            chatId = "${CommunityMeshSyncManager.CHAT_PREFIX}${comunidad.id}",
            remitenteId = eve.usuarioId,
            contenido = CommunityMeshSyncManager.PREFIX_RESP + Base64.encodeToString(CommunitySyncProtocol.serializeResponse(respMaliciosa), Base64.NO_WRAP)
        )
        assertTrue(leo.syncManager.procesarPaqueteMesh(paqMalicioso))
        assertNull("Un génesis privado no debe importarse vía inventario ordinario", leo.repo.obtenerComunidad(comunidad.id))

        // 2. Ana invita a Leo y a Carol por canal dirigido protegido con PRIV:1:
        repeat(8) { indice ->
            ana.repo.actualizarComunidad(comunidad.id, comunidad.nombre, "Regla $indice", "PRIVADA", null)
        }
        assertTrue(ana.repo.invitarMiembro(comunidad.id, leo.usuarioId))
        assertTrue(ana.repo.invitarMiembro(comunidad.id, carol.usuarioId))
        advanceUntilIdle()
        drenarTodos(espiaRed)
        advanceUntilIdle()

        // Verificar que las invitaciones viajaron cifradas con PRIV:1: (ilegibles para un relay/tercero)
        assertTrue(espiaRed.any { it.destinatarioId == leo.usuarioId && it.contenido.startsWith(ProteccionMesh.PREFIJO) })
        assertFalse(espiaRed.any { it.contenido.contains("Círculo Privado") })

        // Leo y Carol ya ven la comunidad localmente, pero todavía NO son miembros ni tienen Ke
        assertNotNull(leo.repo.obtenerComunidad(comunidad.id))
        assertFalse(leo.repo.esMiembro(comunidad.id, leo.usuarioId))
        assertNull(leo.epochKeyManager.getCurrentEpochId(comunidad.id.hexToByteArray()))

        // 3. Leo y Carol solicitan acceso (sin tener Ke ni membresía activa)
        leo.repo.unirseAComunidad(comunidad.id, leo.usuarioId)
        carol.repo.unirseAComunidad(comunidad.id, carol.usuarioId)
        advanceUntilIdle()
        drenarTodos(espiaRed)
        advanceUntilIdle()

        val pendientesAna = ana.repo.listarSolicitudesPendientes(comunidad.id)
        assertEquals(2, pendientesAna.size)
        assertTrue(pendientesAna.any { it.equals(leo.resolver.miIkHex(), ignoreCase = true) })
        assertTrue(pendientesAna.any { it.equals(carol.resolver.miIkHex(), ignoreCase = true) })

        // 4. Ana aprueba a Leo y a Carol -> entrega firmada de TYPE_JOIN_ACCEPT + EpochKeyShare(Ke_0)
        val leoIk = leo.resolver.miIkHex()
        val carolIk = carol.resolver.miIkHex()
        ana.repo.aprobarMiembro(comunidad.id, leoIk)
        ana.repo.aprobarMiembro(comunidad.id, carolIk)
        advanceUntilIdle()
        drenarTodos(espiaRed)
        advanceUntilIdle()
        drenarTodos(espiaRed)
        advanceUntilIdle()

        val entregaLeo = ana.entregas.values.single { it.recipientIk == leoIk && it.epochId != null }
        assertTrue(ana.localRepo.puedePublicarGaceta(comunidad.id, ana.resolver.miIkHex()))
        assertFalse(ana.localRepo.puedePublicarGaceta(comunidad.id, leoIk))
        assertFalse(ana.localRepo.puedePublicarGaceta(comunidad.id, eve.resolver.miIkHex()))
        assertEquals(1, paginasPerdidas)
        assertEquals(5, leo.operations.values.count {
            it.operationType == com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_RULE_CHANGE.toInt()
        })
        assertNull(leo.epochKeyManager.getCurrentEpochId(comunidad.id.hexToByteArray()))
        assertNull(carol.epochKeyManager.getCurrentEpochId(comunidad.id.hexToByteArray()))
        assertFalse(ana.syncManager.procesarPaqueteMesh(PaqueteMesh(
            id = "solicitud-ajena",
            chatId = "${CommunityMeshSyncManager.CHAT_PREFIX}${comunidad.id}",
            remitenteId = eve.usuarioId,
            destinatarioId = ana.usuarioId,
            contenido = "${PruebasAltaPrivada.SOLICITUD}{\"aprobacion\":\"${entregaLeo.opId}\"}"
        )))
        ana.entregas.replaceAll { _, entrega -> entrega.copy(nextAttemptMs = 0) }
        leo.localRepo.clearSessionCache()
        ana.syncManager.reintentarEntregasPrivadas()
        drenarTodos(espiaRed)
        advanceUntilIdle()
        assertNull("El historial no instala la clave que llegó antes de las pruebas",
            leo.epochKeyManager.getCurrentEpochId(comunidad.id.hexToByteArray()))
        ana.entregas.replaceAll { _, entrega -> entrega.copy(nextAttemptMs = 0) }
        ana.syncManager.reintentarEntregasPrivadas()
        drenarTodos(espiaRed)
        advanceUntilIdle()

        assertTrue("Leo debe quedar activo tras aprobarse", leo.repo.esMiembro(comunidad.id, leo.usuarioId))
        assertTrue("Carol debe quedar activa tras aprobarse", carol.repo.esMiembro(comunidad.id, carol.usuarioId))
        assertEquals(8, leo.operations.values.count {
            it.operationType == com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_RULE_CHANGE.toInt()
        })

        val epoch0 = ana.epochKeyManager.getCurrentEpochId(comunidad.id.hexToByteArray())!!
        val ke0Ana = ana.epochKeyManager.getEpochKey(comunidad.id.hexToByteArray(), epoch0)!!
        val ke0Leo = leo.epochKeyManager.getEpochKey(comunidad.id.hexToByteArray(), epoch0)
        val ke0Carol = carol.epochKeyManager.getEpochKey(comunidad.id.hexToByteArray(), epoch0)
        assertNotNull("Leo debe haber recibido Ke_0", ke0Leo)
        assertNotNull("Carol debe haber recibido Ke_0", ke0Carol)
        assertArrayEquals(ke0Ana, ke0Leo)
        assertArrayEquals(ke0Ana, ke0Carol)
        assertNull("Eve no debe tener Ke_0", eve.epochKeyManager.getCurrentEpochId(comunidad.id.hexToByteArray()))

        // 5. Ana expulsa a Leo -> debe rotar Ke_0 -> Ke_1 y entregar Ke_1 solo a Carol (NO a Leo)
        espiaRed.clear()
        sinConexion += carol.usuarioId
        ana.repo.expulsarMiembro(comunidad.id, leoIk)
        advanceUntilIdle()
        drenarTodos(espiaRed)
        advanceUntilIdle()
        drenarTodos(espiaRed)
        advanceUntilIdle()

        assertFalse("Leo no debe seguir siendo miembro en Ana", ana.repo.esMiembro(comunidad.id, leo.usuarioId))
        assertFalse("Leo debe quedar expulsado en su propio dispositivo", leo.repo.esMiembro(comunidad.id, leo.usuarioId))
        assertNull("Leo debe perder las claves locales al ser expulsado", leo.epochKeyManager.getCurrentEpochId(comunidad.id.hexToByteArray()))

        val epoch1 = ana.epochKeyManager.getCurrentEpochId(comunidad.id.hexToByteArray())!!
        assertNotEquals(epoch0.toHex(), epoch1.toHex())
        assertNull(carol.epochKeyManager.getEpochKey(comunidad.id.hexToByteArray(), epoch1))
        assertTrue(ana.entregas.values.any { it.recipientIk == carolIk && it.epochId == epoch1.toHex() })
        ana.localRepo.clearSessionCache()
        sinConexion.clear()
        ana.entregas.replaceAll { _, entrega -> entrega.copy(nextAttemptMs = 0) }
        ana.syncManager.reintentarEntregasPrivadas()
        drenarTodos(espiaRed)
        advanceUntilIdle()
        drenarTodos(espiaRed)
        advanceUntilIdle()
        assertFalse("El recibo confirmado retira la entrega de la cola", ana.entregas.values.any {
            it.recipientIk == carolIk && it.epochId == epoch1.toHex()
        })
        val ke1Ana = ana.epochKeyManager.getEpochKey(comunidad.id.hexToByteArray(), epoch1)!!
        val ke1Carol = carol.epochKeyManager.getEpochKey(comunidad.id.hexToByteArray(), epoch1)
        assertNotNull("Carol (miembro activo) debe recibir la clave rotada Ke_1", ke1Carol)
        assertArrayEquals(ke1Ana, ke1Carol)
        assertNull("Leo (expulsado) NO debe recibir Ke_1", leo.epochKeyManager.getEpochKey(comunidad.id.hexToByteArray(), epoch1))

        // Un mensaje nuevo cifrado bajo Ke_1 es descifrable por Carol pero NO por Leo (ni con Ke_0 guardado aparte)
        val sobreNuevo = BuzonCiegoCripto.envolverSobreV2Comunidad(
            "Contenido exclusivo época 1".toByteArray(Charsets.UTF_8),
            comunidad.id,
            "tag-ep1",
            ana.epochKeyManager
        )!!
        val okCarol = BuzonCiegoCripto.desenvolverSobreV2(
            sobreNuevo, "tag-ep1", emptyList(), listOf(comunidad.id), epochKeyManager = carol.epochKeyManager
        )
        assertTrue(okCarol is BuzonCiegoCripto.ResultadoDesenvolverSobre.Ok)

        // Incluso si Leo conservara Ke_0 en un EpochKeyManager paralelo, no puede descifrar Ke_1
        val epochSoloV0Leo = EpochKeyManager().apply {
            storeEpochKey(comunidad.id.hexToByteArray(), epoch0, ke0Ana)
        }
        val falloLeo = BuzonCiegoCripto.desenvolverSobreV2(
            sobreNuevo, "tag-ep1", emptyList(), listOf(comunidad.id), epochKeyManager = epochSoloV0Leo
        )
        assertFalse(falloLeo is BuzonCiegoCripto.ResultadoDesenvolverSobre.Ok)

        // Una cuenta aprobada después de la rotación necesita sus pruebas, pero no Ke_0.
        assertTrue(ana.repo.invitarMiembro(comunidad.id, eve.usuarioId))
        drenarTodos(espiaRed)
        eve.repo.unirseAComunidad(comunidad.id, eve.usuarioId)
        drenarTodos(espiaRed)
        ana.repo.aprobarMiembro(comunidad.id, eve.resolver.miIkHex())
        drenarTodos(espiaRed)
        assertNull(eve.epochKeyManager.getCurrentEpochId(comunidad.id.hexToByteArray()))
        assertFalse(eve.repo.esMiembro(comunidad.id, eve.usuarioId))
        ana.entregas.replaceAll { _, entrega -> entrega.copy(nextAttemptMs = 0) }
        ana.syncManager.reintentarEntregasPrivadas()
        drenarTodos(espiaRed)
        assertTrue(eve.repo.esMiembro(comunidad.id, eve.usuarioId))
        assertArrayEquals(ke1Ana, eve.epochKeyManager.getEpochKey(comunidad.id.hexToByteArray(), epoch1))
        assertNull(eve.epochKeyManager.getEpochKey(comunidad.id.hexToByteArray(), epoch0))

        jobs.forEach { it.cancel() }
    }
}
