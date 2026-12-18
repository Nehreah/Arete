package com.renea.arete_social.data.community

import androidx.room.withTransaction
import com.renea.arete_social.data.identity.DeviceCertificate
import com.renea.arete_social.data.identity.SignatureManager
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.local.room.entity.CommunityEntity
import com.renea.arete_social.data.local.room.entity.CommunityDeliveryEntity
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
    private val epochKeyStorageProtector: EpochKeyStorageProtector = EpochKeyStorageProtector(),
    private val ikActiva: (() -> String?)? = null
) {
    private val communityDao = database.communityDao()
    private val ledgerDao = database.ledgerDao()
    private val jsonParser = Json { ignoreUnknownKeys = true }

    private val activeLedgers = ConcurrentHashMap<String, CommunityLedger>()
    private val mutex = Mutex()

    /** El buzón de comunidades solo consulta etiquetas visibles para la cuenta actual. */
    suspend fun getActiveCommunityIds(): List<String> =
        communityDao.getAllCommunities().filter { puedeCargarClaves(it) }.map { it.communityIdHex }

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
        return communityDao.getAllCommunities()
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

    internal suspend fun memberStatus(communityId: String, ik: String): String? =
        communityDao.getMember(communityId, ik)?.status

    internal suspend fun puedePublicarGaceta(communityIdHex: String, autorIk: String): Boolean {
        val estado = getLedger(communityIdHex).getState()
        val miembro = estado.members[autorIk.lowercase()] ?: return false
        return !estado.isDissolved && miembro.status == CommunityMemberState.MemberStatus.ACTIVE &&
            miembro.role in setOf(CommunityAuthority.Role.OWNER, CommunityAuthority.Role.LEADER, CommunityAuthority.Role.ADMIN)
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
            communityId = communityIdHex.hexToByteArray(),
            ownerIk = community.ownerIkHex.hexToByteArray(),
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
        val comunidad = communityDao.getCommunity(communityIdHex) ?: return
        if (!puedeCargarClaves(comunidad)) return
        val storedEpochKeys = ledgerDao.getAllEpochKeys(communityIdHex)
        val ledger = activeLedgers[communityIdHex] ?: loadLedger(communityIdHex)
        val epochActual = ledger.getState().currentEpochId.toHex()
        val communityIdBytes = communityIdHex.hexToByteArray()
        for (entity in storedEpochKeys) {
            try {
                val ke = epochKeyStorageProtector.decryptKe(entity.keHex)
                val epochIdBytes = entity.epochIdHex.hexToByteArray()
                if (ke.size != 32 || !MessageDigest.getInstance("SHA-256").digest(ke).contentEquals(epochIdBytes)) {
                    continue
                }
                epochKeyManager.storeEpochKey(
                    communityId = communityIdBytes,
                    epochId = epochIdBytes,
                    ke = ke,
                    isCanonical = entity.epochIdHex == epochActual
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
        for (comunidad in communityDao.getAllCommunities()) {
            rehydrateEpochKeysLocked(comunidad.communityIdHex)
        }
    }

    private suspend fun puedeCargarClaves(comunidad: CommunityEntity): Boolean {
        if (comunidad.isDissolved) return false
        val proveedor = ikActiva ?: return true
        val ik = proveedor().orEmpty().takeIf(String::isNotBlank) ?: return false
        if (comunidad.tipo.esTipoComunidadAbierta()) return true
        val id = comunidad.communityIdHex
        if (memberStatus(id, ik) != "ACTIVE") return false
        return (activeLedgers[id] ?: loadLedger(id)).getState().members[ik]?.status ==
            CommunityMemberState.MemberStatus.ACTIVE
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
            communityId = communityIdHex.hexToByteArray(),
            epochId = epochIdHex.hexToByteArray(),
            ke = ke,
            isCanonical = isCanonical
        )
    }

    suspend fun clearEpochKeysForCommunity(communityIdHex: String) = mutex.withLock {
        // La misma comunidad puede pertenecer a otra cuenta local. Las claves cifradas
        // siguen en Room y solo una cuenta con membresía activa puede volver a cargarlas.
        if (ikActiva == null) ledgerDao.deleteEpochKeysForCommunity(communityIdHex)
        epochKeyManager.removeCommunityKeys(communityIdHex.hexToByteArray())
    }

    suspend fun getCurrentEpochKeyPair(communityIdHex: String): Pair<ByteArray, ByteArray>? = mutex.withLock {
        val communityIdBytes = communityIdHex.hexToByteArray()
        val comunidad = communityDao.getCommunity(communityIdHex) ?: return@withLock null
        if (!puedeCargarClaves(comunidad)) return@withLock null
        val epochId = getOrCreateLedgerLocked(communityIdHex).getState().currentEpochId
        var ke = epochKeyManager.getEpochKey(communityIdBytes, epochId)
        if (ke == null) {
            rehydrateEpochKeysLocked(communityIdHex)
            ke = epochKeyManager.getEpochKey(communityIdBytes, epochId)
        }
        if (ke == null) return@withLock null
        if (epochKeyManager.getCurrentEpochId(communityIdBytes)?.contentEquals(epochId) != true) {
            epochKeyManager.storeEpochKey(communityIdBytes, epochId, ke)
        }
        epochId.clone() to ke.clone()
    }

    internal suspend fun readDeliveryKey(communityId: String, epochId: String): ByteArray? =
        ledgerDao.getEpochKey(communityId, epochId)?.let { epochKeyStorageProtector.decryptKe(it.keHex) }

    /** Valida el lote completo antes de escribir cualquier operación o cambiar la clave vigente. */
    internal suspend fun acceptDeliveredEpoch(
        communityId: String,
        recipientIk: String,
        epochId: ByteArray,
        key: ByteArray,
        operations: List<OperationEnvelope>
    ): Boolean = mutex.withLock {
        if (ikActiva != null && ikActiva.invoke() != recipientIk) return@withLock false
        if (key.size != 32 || !MessageDigest.getInstance("SHA-256").digest(key).contentEquals(epochId)) {
            return@withLock false
        }
        val current = database.withTransaction {
            val candidate = loadLedger(communityId)
            val confirmations = operations.map { op ->
                if (!op.communityId.contentEquals(communityId.hexToByteArray()) ||
                    candidate.applyOperation(op) != OwnerSpine.EvaluationStatus.CONFIRMED
                ) return@withTransaction null
                op
            }
            val state = candidate.getState()
            if (state.isDissolved || !state.currentEpochId.contentEquals(epochId) ||
                state.members[recipientIk]?.status != CommunityMemberState.MemberStatus.ACTIVE
            ) return@withTransaction null
            for (op in confirmations) persistAppliedOperation(communityId, op, candidate, localPhotoUrl = null)
            persistCanonicalEpoch(communityId, epochId.toHex(), key)
            candidate
        } ?: return@withLock false
        if (ikActiva == null || ikActiva.invoke() == recipientIk) {
            epochKeyManager.storeEpochKey(communityId.hexToByteArray(), epochId, key, isCanonical = true)
        }
        activeLedgers[communityId] = current
        true
    }

    private suspend fun persistCanonicalEpoch(communityId: String, epochId: String, key: ByteArray) {
        ledgerDao.demoteNonCanonicalEpochs(communityId, epochId)
        ledgerDao.upsertEpochKey(EpochKeyEntity(
            communityIdHex = communityId,
            epochIdHex = epochId,
            keHex = epochKeyStorageProtector.encryptKe(key),
            isCanonical = true
        ))
    }

    suspend fun findLatestJoinRequestDkaHex(communityIdHex: String, authorIkHex: String): String? {
        val ops = ledgerDao.getOperationsByType(communityIdHex, OperationEnvelope.TYPE_JOIN_REQUEST.toInt())
        val op = ops.firstOrNull { it.authorIkHex.equals(authorIkHex, ignoreCase = true) } ?: return null
        return runCatching {
            val payload = jsonParser.decodeFromString(
                CommunityJoinRequests.JoinRequestPayload.serializer(),
                String(op.bodyHex.hexToByteArray(), Charsets.UTF_8)
            )
            payload.applicantDkaPublicKeyDerHex.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    suspend fun rotateEpochKey(
        communityIdHex: String,
        authorIk: ByteArray,
        deviceId: UUID,
        authorPrivateKey: PrivateKey,
        expulsion: OperationEnvelope? = null,
        expelledIk: String? = null
    ): Triple<ByteArray, ByteArray, OperationEnvelope>? = mutex.withLock {
        val newKe = epochKeyManager.generateEpochKey()
        val newEpochId = MessageDigest.getInstance("SHA-256").digest(newKe)
        val newEpochIdHex = newEpochId.toHex()
        val communityIdBytes = communityIdHex.hexToByteArray()

        val (ledger, status, signed) = database.withTransaction {
            val candidate = loadLedger(communityIdHex)
            if (expulsion != null && candidate.applyOperation(expulsion) != OwnerSpine.EvaluationStatus.CONFIRMED) {
                return@withTransaction Triple(candidate, OwnerSpine.EvaluationStatus.INVALID_AUTHORITY, expulsion)
            }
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
                bodyBytes = state.currentEpochId,
                signatureBytes = ByteArray(0)
            )
            val signedOp = signatureManager.signOperation(op, authorPrivateKey)
            val res = candidate.applyOperation(signedOp)
            if (res == OwnerSpine.EvaluationStatus.CONFIRMED) {
                if (expulsion != null) persistAppliedOperation(communityIdHex, expulsion, candidate, localPhotoUrl = null)
                persistAppliedOperation(communityIdHex, signedOp, candidate, localPhotoUrl = null)
                persistCanonicalEpoch(communityIdHex, newEpochIdHex, newKe)
                val sender = authorIk.toHex()
                val deliveries = state.members.filterValues { it.status == CommunityMemberState.MemberStatus.ACTIVE }
                    .keys.filter { it != sender }.map { recipient ->
                        CommunityDeliveryEntity(
                            signedOp.calculateOpIdHex(), recipient, communityIdHex, sender,
                            newEpochIdHex, expulsion?.calculateOpIdHex()
                        )
                    }
                val revoke = if (expulsion != null && expelledIk != null) listOf(
                    CommunityDeliveryEntity(expulsion.calculateOpIdHex(), expelledIk, communityIdHex, sender, null, null)
                ) else emptyList()
                ledgerDao.enqueueDeliveries(deliveries + revoke)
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
        categoria: String? = null,
        avatar: CommunityLedger.AvatarComunidad? = null
    ): Pair<String, OperationEnvelope> = mutex.withLock {
        // Generar Ke inicial (32 bytes) y derivar epochId = SHA-256(Ke)
        val initialKe = epochKeyManager.generateEpochKey()
        val initialEpochId = MessageDigest.getInstance("SHA-256").digest(initialKe)
        val initialEpochIdHex = initialEpochId.toHex()

        // Payload génesis
        val genesisBody = CommunityLedger.GenesisBody(
            name = name,
            description = description,
            initialEpochIdHex = initialEpochIdHex,
            tipo = tipo,
            categoria = categoria,
            avatar = avatar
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
        val communityIdHex = communityIdBytes.toHex()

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
            ownerIkHex = ownerIk.toHex(),
            leaderIkHex = null,
            currentHeadSeq = 1L,
            currentHeadHashHex = communityIdHex,
            currentEpochIdHex = initialEpochIdHex,
            rulesVersion = 1,
            isDissolved = false,
            tipo = tipo,
            fotoUrl = fotoUrl,
            fotoHash = avatar?.sha256,
            categoria = categoria
        )
        val memberEntity = CommunityMemberEntity(
            communityIdHex = communityIdHex,
            authorIkHex = ownerIk.toHex(),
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
        localPhotoUrl: String? = null,
        keyRecipientIk: String? = null,
        controls: List<CommunityDeliveryEntity> = emptyList()
    ): OwnerSpine.EvaluationStatus = mutex.withLock {
        if (!envelope.communityId.contentEquals(communityIdHex.hexToByteArray())) {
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
                if (controls.isNotEmpty()) ledgerDao.enqueueDeliveries(controls)
                if (keyRecipientIk != null) {
                    val state = candidate.getState()
                    val epochId = state.currentEpochId.toHex()
                    check(epochId == envelope.epochId.toHex()) { "Cambió la clave vigente. Reintenta la aprobación." }
                    check(ledgerDao.getEpochKey(communityIdHex, epochId) != null) { "Falta la clave vigente de la comunidad." }
                    val opId = envelope.calculateOpIdHex()
                    val sender = envelope.authorIk.toHex()
                    val alta = CommunityDeliveryEntity(opId, keyRecipientIk, communityIdHex, sender, epochId, null)
                    val aviso = com.renea.arete_social.data.mesh.sync.CommunityMeshSyncManager.PREFIX_PRIVATE_MEMBER_OP +
                        envelope.encodeFullOperation().toHex()
                    val avisos = state.members.filterValues { it.status == CommunityMemberState.MemberStatus.ACTIVE }
                        .keys.filter { it != sender && it != keyRecipientIk }.map { ik ->
                            CommunityDeliveryEntity(opId, ik, communityIdHex, sender, null, null, controlPayload = aviso)
                        }
                    ledgerDao.enqueueDeliveries(listOf(alta) + avisos)
                }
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
            ?.toHex()
            ?: actualEntity.currentEpochIdHex
        communityDao.updateCommunity(
            actualEntity.copy(
                name = latestState.name.ifBlank { actualEntity.name },
                description = latestState.description,
                leaderIkHex = latestState.leaderIk?.toHex(),
                currentHeadSeq = latestState.currentHeadSeq,
                currentHeadHashHex = latestState.currentHeadHash.toHex(),
                currentEpochIdHex = epochActualizado,
                rulesVersion = latestState.rulesVersion,
                isDissolved = latestState.isDissolved,
                tipo = ruleBody?.tipo?.takeIf {
                    it.isNotBlank() && it.esTipoComunidadAbierta() == actualEntity.tipo.esTipoComunidadAbierta()
                } ?: actualEntity.tipo,
                 fotoUrl = localPhotoUrl ?: actualEntity.fotoUrl.takeIf {
                     ruleBody?.avatar == null || ruleBody.avatar.sha256 == actualEntity.fotoHash
                 },
                 fotoHash = ruleBody?.avatar?.sha256 ?: actualEntity.fotoHash,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        for (member in latestState.members.values) {
            communityDao.upsertMember(
                CommunityMemberEntity(
                    communityIdHex = communityIdHex,
                    authorIkHex = member.authorIk.toHex(),
                    role = member.role.name,
                    status = member.status.name,
                    joinedAtOwnerSeq = member.joinedAtOwnerSeq,
                    designatedByIkHex = member.designatedByIk?.toHex()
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
            authorIkHex = envelope.authorIk.toHex(),
            deviceId = envelope.deviceId.toString(),
            deviceEpoch = envelope.deviceEpoch,
            deviceSeq = envelope.deviceSeq,
            prevOpHashHex = envelope.prevOpHash.toHex(),
            ownerHeadSeq = envelope.ownerHeadSeq,
            ownerHeadHashHex = envelope.ownerHeadHash.toHex(),
            epochIdHex = envelope.epochId.toHex(),
            timestampMs = envelope.timestamp,
            bodyHex = envelope.bodyBytes.toHex(),
            signatureHex = envelope.signatureBytes.toHex(),
            validationStatus = status
        )
    }

    private fun entityToEnvelope(entity: LedgerOperationEntity): OperationEnvelope {
        return OperationEnvelope(
            version = entity.version.toShort(),
            operationType = entity.operationType.toShort(),
            communityId = if (entity.operationType.toShort() == OperationEnvelope.TYPE_GENESIS) ByteArray(32) else entity.communityIdHex.hexToByteArray(),
            authorIk = entity.authorIkHex.hexToByteArray(),
            deviceId = UUID.fromString(entity.deviceId),
            deviceEpoch = entity.deviceEpoch,
            deviceSeq = entity.deviceSeq,
            prevOpHash = entity.prevOpHashHex.hexToByteArray(),
            ownerHeadSeq = entity.ownerHeadSeq,
            ownerHeadHash = entity.ownerHeadHashHex.hexToByteArray(),
            epochId = entity.epochIdHex.hexToByteArray(),
            timestamp = entity.timestampMs,
            bodyBytes = entity.bodyHex.hexToByteArray(),
            signatureBytes = entity.signatureHex.hexToByteArray()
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
}
