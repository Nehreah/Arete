package com.renea.arete_social.data.community

import androidx.room.withTransaction
import com.renea.arete_social.data.identity.DeviceCertificate
import com.renea.arete_social.data.identity.SignatureManager
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.local.room.entity.CommunityEntity
import com.renea.arete_social.data.local.room.entity.CommunityMemberEntity
import com.renea.arete_social.data.local.room.entity.EpochKeyEntity
import com.renea.arete_social.data.local.room.entity.LedgerOperationEntity
import com.renea.arete_social.data.protocol.OperationEnvelope
import com.renea.arete_social.data.protocol.OwnerSpine
import com.renea.arete_social.domain.model.esTipoComunidadAbierta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import com.renea.arete_social.domain.util.toHex
import com.renea.arete_social.domain.util.hexToByteArray
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import android.util.Log
import java.math.BigInteger
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Repositorio local para la gestión de comunidades en arquitectura Local-First.
 * Coordina la base de datos Room (persistencia) con los `CommunityLedger` en memoria.
 */
class CommunityRepositoryLocal(
    private val database: AppLocalDatabase,
    private val signatureManager: SignatureManager,
    private val epochKeyManager: EpochKeyManager,
    private val epochKeyStorageProtector: EpochKeyStorageProtector = EpochKeyStorageProtector()
) {
    private val communityDao = database.communityDao()
    private val ledgerDao = database.ledgerDao()
    private val jsonParser = Json { ignoreUnknownKeys = true }

    private val activeLedgers = ConcurrentHashMap<String, CommunityLedger>()
    private val cachedCommunityIds = ConcurrentHashMap.newKeySet<String>()
    private val mutex = Mutex()

    /** Devuelve los IDs de comunidades activas conocidos en memoria o Room para consulta de relay. */
    fun getActiveCommunityIdsSync(): List<String> {
        val combinados = LinkedHashSet<String>()
        combinados.addAll(activeLedgers.keys)
        combinados.addAll(cachedCommunityIds)
        if (combinados.isEmpty()) {
            runCatching {
                kotlinx.coroutines.runBlocking {
                    communityDao.getAllCommunities().forEach {
                        cachedCommunityIds.add(it.communityIdHex)
                        combinados.add(it.communityIdHex)
                    }
                }
            }
        }
        return combinados.toList()
    }

    /**
     * Observa la lista de comunidades locales activas.
     */
    fun observeCommunities(): Flow<List<CommunityEntity>> {
        return communityDao.observeActiveCommunities()
    }

    fun observeCommunity(communityIdHex: String): Flow<CommunityEntity?> =
        communityDao.observeCommunity(communityIdHex)

    fun clearSessionCache() {
        activeLedgers.clear()
        cachedCommunityIds.clear()
        epochKeyManager.clear()
    }

    /**
     * Observa los miembros de una comunidad.
     */
    fun observeMembers(communityIdHex: String): Flow<List<CommunityMemberEntity>> {
        return communityDao.observeMembers(communityIdHex)
    }

    /**
     * Obtiene los metadatos de una comunidad persistida.
     */
    suspend fun getCommunity(communityIdHex: String): CommunityEntity? {
        return communityDao.getCommunity(communityIdHex)
    }

    /**
     * Obtiene todas las comunidades locales persistidas en Room.
     */
    suspend fun getAllCommunities(): List<CommunityEntity> {
        return communityDao.getAllCommunities().also { list ->
            list.forEach { cachedCommunityIds.add(it.communityIdHex) }
        }
    }

    /**
     * Actualiza una comunidad local existente en Room.
     */
    suspend fun updateCommunity(community: CommunityEntity) {
        communityDao.updateCommunity(community)
    }

    suspend fun addLocalMember(communityIdHex: String, authorIkHex: String, role: String = "MEMBER", status: String = "ACTIVE") {
        communityDao.upsertMember(
            com.renea.arete_social.data.local.room.entity.CommunityMemberEntity(
                communityIdHex = communityIdHex,
                authorIkHex = authorIkHex,
                role = role,
                status = status,
                joinedAtOwnerSeq = 0L
            )
        )
    }

    suspend fun removeLocalMember(communityIdHex: String, authorIkHex: String) {
        communityDao.updateMemberStatus(
            communityIdHex = communityIdHex,
            authorIkHex = authorIkHex,
            status = "INACTIVE"
        )
    }

    suspend fun updateLeader(communityIdHex: String, leaderIkHex: String?) {
        communityDao.updateLeader(communityIdHex, leaderIkHex)
    }

    suspend fun updateMemberRole(communityIdHex: String, authorIkHex: String, role: String) {
        communityDao.updateMemberRole(communityIdHex, authorIkHex, role)
    }

    suspend fun getActiveMembers(communityIdHex: String): List<com.renea.arete_social.data.local.room.entity.CommunityMemberEntity> {
        return communityDao.getActiveMembers(communityIdHex)
    }

    /** Devuelve miembros en estado REQUESTED (pendientes de aprobación). */
    suspend fun getPendingRequests(communityIdHex: String): List<com.renea.arete_social.data.local.room.entity.CommunityMemberEntity> {
        return communityDao.getPendingRequests(communityIdHex)
    }

    /**
     * Obtiene o rehidrata el `CommunityLedger` en memoria desde Room.
     */
    suspend fun getLedger(communityIdHex: String): CommunityLedger = mutex.withLock {
        getOrCreateLedgerLocked(communityIdHex)
    }

    private suspend fun getOrCreateLedgerLocked(communityIdHex: String): CommunityLedger {
        return activeLedgers.getOrPut(communityIdHex) {
            val ledger = loadLedger(communityIdHex)
            rehydrateEpochKeysLocked(communityIdHex)
            ledger
        }
    }

    private suspend fun loadLedger(communityIdHex: String): CommunityLedger {
        val community = communityDao.getCommunity(communityIdHex)
            ?: error("Comunidad no encontrada: $communityIdHex")
        val ledger = CommunityLedger(
            communityId = hexToBytes(communityIdHex),
            ownerIk = hexToBytes(community.ownerIkHex),
            initialName = community.name,
            initialDescription = community.description
        )
        ledgerDao.getOperationsForCommunity(communityIdHex).forEach { ledger.applyOperation(entityToEnvelope(it)) }
        return ledger
    }

    /**
     * Rehidrata las claves de época almacenadas en Room hacia el EpochKeyManager en memoria (ARETE-FUNC-001).
     */
    private suspend fun rehydrateEpochKeysLocked(communityIdHex: String) {
        val storedEpochKeys = ledgerDao.getAllEpochKeys(communityIdHex)
        val communityIdBytes = hexToBytes(communityIdHex)
        for (entity in storedEpochKeys) {
            try {
                val ke = epochKeyStorageProtector.decryptKe(entity.keHex)
                val epochIdBytes = hexToBytes(entity.epochIdHex)
                if (ke.size != 32 || !MessageDigest.getInstance("SHA-256").digest(ke).contentEquals(epochIdBytes)) {
                    continue
                }
                epochKeyManager.storeEpochKey(
                    communityId = communityIdBytes,
                    epochId = epochIdBytes,
                    ke = ke,
                    isCanonical = entity.isCanonical
                )
                if (!epochKeyStorageProtector.isEncrypted(entity.keHex)) {
                    ledgerDao.upsertEpochKey(entity.copy(keHex = epochKeyStorageProtector.encryptKe(ke)))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("CommunityRepository", "No se pudo recuperar o migrar una clave de comunidad", e)
            }
        }
    }

    suspend fun rehydrateEpochKeys(communityIdHex: String) = mutex.withLock {
        rehydrateEpochKeysLocked(communityIdHex)
    }

    /** Rehidrata en memoria las claves de época de todas las comunidades activas persistidas en Room. */
    suspend fun rehydrateAllEpochKeys() = mutex.withLock {
        val comunidades = communityDao.getAllCommunities()
        for (comunidad in comunidades) {
            cachedCommunityIds.add(comunidad.communityIdHex)
            if (!comunidad.isDissolved) {
                rehydrateEpochKeysLocked(comunidad.communityIdHex)
            }
        }
    }

    /**
     * Almacena de forma segura, atómica y cifrada una clave de época recibida (ARETE-SEC-001).
     */
    suspend fun storeEpochKey(
        communityIdHex: String,
        epochIdHex: String,
        ke: ByteArray,
        isCanonical: Boolean = true
    ) = mutex.withLock {
        val encryptedKe = epochKeyStorageProtector.encryptKe(ke)
        val entity = EpochKeyEntity(
            communityIdHex = communityIdHex,
            epochIdHex = epochIdHex,
            keHex = encryptedKe,
            isCanonical = isCanonical
        )
        database.withTransaction {
            ledgerDao.upsertEpochKey(entity)
            if (isCanonical) {
                ledgerDao.demoteNonCanonicalEpochs(communityIdHex, epochIdHex)
            }
        }
        epochKeyManager.storeEpochKey(
            communityId = hexToBytes(communityIdHex),
            epochId = hexToBytes(epochIdHex),
            ke = ke,
            isCanonical = isCanonical
        )
    }

    suspend fun clearEpochKeysForCommunity(communityIdHex: String) = mutex.withLock {
        ledgerDao.deleteEpochKeysForCommunity(communityIdHex)
        epochKeyManager.removeCommunityKeys(hexToBytes(communityIdHex))
    }

    suspend fun getCurrentEpochKeyPair(communityIdHex: String): Pair<ByteArray, ByteArray>? = mutex.withLock {
        val communityIdBytes = hexToBytes(communityIdHex)
        var epochId = epochKeyManager.getCurrentEpochId(communityIdBytes)
        var ke = epochId?.let { epochKeyManager.getEpochKey(communityIdBytes, it) }
        if (epochId == null || ke == null) {
            rehydrateEpochKeysLocked(communityIdHex)
            epochId = epochKeyManager.getCurrentEpochId(communityIdBytes)
            ke = epochId?.let { epochKeyManager.getEpochKey(communityIdBytes, it) }
        }
        if (epochId == null || ke == null) null else epochId to ke.clone()
    }

    suspend fun findLatestJoinRequestDkaHex(communityIdHex: String, authorIkHex: String): String? {
        val ops = ledgerDao.getOperationsByType(communityIdHex, OperationEnvelope.TYPE_JOIN_REQUEST.toInt())
        val op = ops.firstOrNull { it.authorIkHex.equals(authorIkHex, ignoreCase = true) } ?: return null
        return runCatching {
            val payload = jsonParser.decodeFromString(
                CommunityJoinRequests.JoinRequestPayload.serializer(),
                String(hexToBytes(op.bodyHex), Charsets.UTF_8)
            )
            payload.applicantDkaPublicKeyDerHex.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    suspend fun rotateEpochKey(
        communityIdHex: String,
        authorIk: ByteArray,
        deviceId: UUID,
        authorPrivateKey: PrivateKey
    ): Triple<ByteArray, ByteArray, OperationEnvelope>? = mutex.withLock {
        val newKe = epochKeyManager.generateEpochKey()
        val newEpochId = MessageDigest.getInstance("SHA-256").digest(newKe)
        val newEpochIdHex = bytesToHex(newEpochId)
        val communityIdBytes = hexToBytes(communityIdHex)

        val (ledger, status, signed) = database.withTransaction {
            val candidate = loadLedger(communityIdHex)
            val state = candidate.getState()
            val op = OperationEnvelope(
                version = 1,
                operationType = OperationEnvelope.TYPE_EPOCH_ROTATE,
                communityId = communityIdBytes,
                authorIk = authorIk,
                deviceId = deviceId,
                deviceEpoch = 1,
                deviceSeq = state.currentHeadSeq + 1,
                prevOpHash = state.currentHeadHash,
                ownerHeadSeq = state.currentHeadSeq,
                ownerHeadHash = state.currentHeadHash,
                epochId = newEpochId,
                timestamp = System.currentTimeMillis(),
                bodyBytes = ByteArray(0),
                signatureBytes = ByteArray(0)
            )
            val signedOp = signatureManager.signOperation(op, authorPrivateKey)
            val res = candidate.applyOperation(signedOp)
            if (res == OwnerSpine.EvaluationStatus.CONFIRMED) {
                persistAppliedOperation(communityIdHex, signedOp, candidate, localPhotoUrl = null)
                val encryptedKe = epochKeyStorageProtector.encryptKe(newKe)
                ledgerDao.demoteNonCanonicalEpochs(communityIdHex, newEpochIdHex)
                ledgerDao.upsertEpochKey(
                    EpochKeyEntity(
                        communityIdHex = communityIdHex,
                        epochIdHex = newEpochIdHex,
                        keHex = encryptedKe,
                        isCanonical = true
                    )
                )
            }
            Triple(candidate, res, signedOp)
        }
        if (status != OwnerSpine.EvaluationStatus.CONFIRMED) return@withLock null
        epochKeyManager.storeEpochKey(communityIdBytes, newEpochId, newKe, isCanonical = true)
        activeLedgers[communityIdHex] = ledger
        Triple(newEpochId, newKe, signed)
    }

    /**
     * Crea una nueva comunidad local donde el usuario local es el Creador/Dueño.
     * Genera la operación génesis y la clave de época inicial Ke_0.
     */
    suspend fun createCommunity(
        name: String,
        description: String,
        ownerIk: ByteArray,
        deviceId: UUID,
        deviceEpoch: Int,
        dksPrivateKey: PrivateKey,
        tipo: String = "PRIVADA",
        fotoUrl: String? = null,
        categoria: String? = null
    ): Pair<String, OperationEnvelope> = mutex.withLock {
        // Generar Ke inicial (32 bytes) y derivar epochId = SHA-256(Ke)
        val initialKe = epochKeyManager.generateEpochKey()
        val initialEpochId = MessageDigest.getInstance("SHA-256").digest(initialKe)
        val initialEpochIdHex = bytesToHex(initialEpochId)

        // Payload génesis
        val genesisBody = CommunityLedger.GenesisBody(
            name = name,
            description = description,
            initialEpochIdHex = initialEpochIdHex,
            tipo = tipo,
            categoria = categoria
        )
        val bodyBytes = Json.encodeToString(CommunityLedger.GenesisBody.serializer(), genesisBody).toByteArray(Charsets.UTF_8)

        // El ID de comunidad inicial es un placeholder temporal de 32 bytes para firmar
        val genesisOp = OperationEnvelope(
            version = 1,
            operationType = OperationEnvelope.TYPE_GENESIS,
            communityId = ByteArray(32),
            authorIk = ownerIk,
            deviceId = deviceId,
            deviceEpoch = deviceEpoch,
            deviceSeq = 1L,
            prevOpHash = ByteArray(32),
            ownerHeadSeq = 0L,
            ownerHeadHash = ByteArray(32),
            epochId = initialEpochId,
            timestamp = System.currentTimeMillis(),
            bodyBytes = bodyBytes,
            signatureBytes = ByteArray(0)
        )

        val signedGenesis = signatureManager.signOperation(genesisOp, dksPrivateKey)
        val communityIdBytes = signedGenesis.calculateOpId()
        val communityIdHex = bytesToHex(communityIdBytes)

        // Preparar y cifrar Ke e instanciar ledger antes de escribir en Room para evitar estados parciales
        val encryptedKe = epochKeyStorageProtector.encryptKe(initialKe)
        val ledger = CommunityLedger(
            communityId = communityIdBytes,
            ownerIk = ownerIk,
            initialName = name,
            initialDescription = description
        )
        ledger.applyOperation(signedGenesis)

        val communityEntity = CommunityEntity(
            communityIdHex = communityIdHex,
            name = name,
            description = description,
            ownerIkHex = bytesToHex(ownerIk),
            leaderIkHex = null,
            currentHeadSeq = 1L,
            currentHeadHashHex = communityIdHex,
            currentEpochIdHex = initialEpochIdHex,
            rulesVersion = 1,
            isDissolved = false,
            tipo = tipo,
            fotoUrl = fotoUrl,
            categoria = categoria
        )
        val memberEntity = CommunityMemberEntity(
            communityIdHex = communityIdHex,
            authorIkHex = bytesToHex(ownerIk),
            role = CommunityAuthority.Role.OWNER.name,
            status = "ACTIVE",
            joinedAtOwnerSeq = 1L
        )
        val opEntity = envelopeToEntity(communityIdHex, signedGenesis, OwnerSpine.EvaluationStatus.CONFIRMED.name)

        val epochEntity = EpochKeyEntity(
            communityIdHex = communityIdHex,
            epochIdHex = initialEpochIdHex,
            keHex = encryptedKe,
            isCanonical = true
        )

        database.withTransaction {
            communityDao.insertCommunity(communityEntity)
            communityDao.upsertMember(memberEntity)
            ledgerDao.insertOperation(opEntity)
            ledgerDao.upsertEpochKey(epochEntity)
        }
        epochKeyManager.storeEpochKey(communityIdBytes, initialEpochId, initialKe, isCanonical = true)
        activeLedgers[communityIdHex] = ledger
        cachedCommunityIds.add(communityIdHex)

        Pair(communityIdHex, signedGenesis)
    }

    /**
     * Recibe y aplica una operación remota o local (sobre firmado) a una comunidad.
     */
    suspend fun applyOperation(
        communityIdHex: String,
        envelope: OperationEnvelope,
        certificate: DeviceCertificate? = null,
        authorIkPublicKey: PublicKey? = null,
        localPhotoUrl: String? = null
    ): OwnerSpine.EvaluationStatus = mutex.withLock {
        if (!envelope.communityId.contentEquals(hexToBytes(communityIdHex))) {
            return@withLock OwnerSpine.EvaluationStatus.INVALID_AUTHORITY
        }
        if (certificate != null) {
            val ikPub = authorIkPublicKey ?: reconstructPublicKey(certificate.authorIk)
            if (ikPub != null) {
                signatureManager.registerCertificate(certificate, ikPub)
            }
        }

        val (ledger, status) = database.withTransaction {
            val candidate = loadLedger(communityIdHex)
            val result = candidate.applyOperation(envelope)
            if (result == OwnerSpine.EvaluationStatus.CONFIRMED) {
                persistAppliedOperation(communityIdHex, envelope, candidate, localPhotoUrl)
            }
            candidate to result
        }
        if (status == OwnerSpine.EvaluationStatus.CONFIRMED) {
            if (!activeLedgers.containsKey(communityIdHex)) rehydrateEpochKeysLocked(communityIdHex)
            activeLedgers[communityIdHex] = ledger
        }
        status
    }

    private suspend fun persistAppliedOperation(
        communityIdHex: String,
        envelope: OperationEnvelope,
        ledger: CommunityLedger,
        localPhotoUrl: String?
    ) {
        val entity = envelopeToEntity(communityIdHex, envelope, OwnerSpine.EvaluationStatus.CONFIRMED.name)
        if (ledgerDao.insertOperation(entity) == -1L) return

        val latestState = ledger.getState()
        val actualEntity = checkNotNull(communityDao.getCommunity(communityIdHex))
        val ruleBody = if (envelope.operationType == OperationEnvelope.TYPE_RULE_CHANGE) {
            jsonParser.decodeFromString<CommunityLedger.RuleChangeBody>(
                String(envelope.bodyBytes, Charsets.UTF_8)
            )
        } else null
        val epochActualizado = latestState.currentEpochId
            .takeIf { it.any { b -> b != 0.toByte() } }
            ?.let(::bytesToHex)
            ?: actualEntity.currentEpochIdHex
        communityDao.updateCommunity(
            actualEntity.copy(
                name = latestState.name.ifBlank { actualEntity.name },
                description = latestState.description,
                leaderIkHex = latestState.leaderIk?.let(::bytesToHex),
                currentHeadSeq = latestState.currentHeadSeq,
                currentHeadHashHex = bytesToHex(latestState.currentHeadHash),
                currentEpochIdHex = epochActualizado,
                rulesVersion = latestState.rulesVersion,
                isDissolved = latestState.isDissolved,
                tipo = ruleBody?.tipo?.takeIf {
                    it.isNotBlank() && it.esTipoComunidadAbierta() == actualEntity.tipo.esTipoComunidadAbierta()
                } ?: actualEntity.tipo,
                fotoUrl = localPhotoUrl ?: actualEntity.fotoUrl,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        for (member in latestState.members.values) {
            communityDao.upsertMember(
                CommunityMemberEntity(
                    communityIdHex = communityIdHex,
                    authorIkHex = bytesToHex(member.authorIk),
                    role = member.role.name,
                    status = member.status.name,
                    joinedAtOwnerSeq = member.joinedAtOwnerSeq,
                    designatedByIkHex = member.designatedByIk?.let(::bytesToHex)
                )
            )
        }
    }

    // ─── Métodos auxiliares de conversión ───

    private fun envelopeToEntity(
        communityIdHex: String,
        envelope: OperationEnvelope,
        status: String
    ): LedgerOperationEntity {
        return LedgerOperationEntity(
            opIdHex = envelope.calculateOpIdHex(),
            communityIdHex = communityIdHex,
            version = envelope.version.toInt(),
            operationType = envelope.operationType.toInt(),
            authorIkHex = bytesToHex(envelope.authorIk),
            deviceId = envelope.deviceId.toString(),
            deviceEpoch = envelope.deviceEpoch,
            deviceSeq = envelope.deviceSeq,
            prevOpHashHex = bytesToHex(envelope.prevOpHash),
            ownerHeadSeq = envelope.ownerHeadSeq,
            ownerHeadHashHex = bytesToHex(envelope.ownerHeadHash),
            epochIdHex = bytesToHex(envelope.epochId),
            timestampMs = envelope.timestamp,
            bodyHex = bytesToHex(envelope.bodyBytes),
            signatureHex = bytesToHex(envelope.signatureBytes),
            validationStatus = status
        )
    }

    private fun entityToEnvelope(entity: LedgerOperationEntity): OperationEnvelope {
        return OperationEnvelope(
            version = entity.version.toShort(),
            operationType = entity.operationType.toShort(),
            communityId = if (entity.operationType.toShort() == OperationEnvelope.TYPE_GENESIS) ByteArray(32) else hexToBytes(entity.communityIdHex),
            authorIk = hexToBytes(entity.authorIkHex),
            deviceId = UUID.fromString(entity.deviceId),
            deviceEpoch = entity.deviceEpoch,
            deviceSeq = entity.deviceSeq,
            prevOpHash = hexToBytes(entity.prevOpHashHex),
            ownerHeadSeq = entity.ownerHeadSeq,
            ownerHeadHash = hexToBytes(entity.ownerHeadHashHex),
            epochId = hexToBytes(entity.epochIdHex),
            timestamp = entity.timestampMs,
            bodyBytes = hexToBytes(entity.bodyHex),
            signatureBytes = hexToBytes(entity.signatureHex)
        )
    }

    private fun reconstructPublicKey(raw: ByteArray): PublicKey? {
        return try {
            if (raw.size != 65 || raw[0] != 0x04.toByte()) return null
            val x = BigInteger(1, raw.copyOfRange(1, 33))
            val y = BigInteger(1, raw.copyOfRange(33, 65))
            val ecSpec = java.security.AlgorithmParameters.getInstance("EC").also {
                it.init(ECGenParameterSpec("secp256r1"))
            }.getParameterSpec(java.security.spec.ECParameterSpec::class.java)
            val kf = KeyFactory.getInstance("EC")
            kf.generatePublic(ECPublicKeySpec(ECPoint(x, y), ecSpec))
        } catch (_: Exception) {
            null
        }
    }

    private fun bytesToHex(bytes: ByteArray): String = bytes.toHex()

    private fun hexToBytes(hex: String): ByteArray = hex.hexToByteArray()
}
