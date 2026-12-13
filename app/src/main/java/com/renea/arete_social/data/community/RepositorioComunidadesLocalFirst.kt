package com.renea.arete_social.data.community

import com.renea.arete_social.data.identity.DeviceKeyManager
import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.local.room.entity.CommunityEntity
import com.renea.arete_social.domain.model.Comunidad
import com.renea.arete_social.domain.model.esTipoComunidadAbierta
import com.renea.arete_social.domain.repository.RepositorioComunidades
import com.renea.arete_social.feature.comunidades.ArchivoComunidad
import com.renea.arete_social.feature.comunidades.PublicacionMuro
import com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades
import com.renea.arete_social.data.protocol.OwnerSpine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import com.renea.arete_social.domain.util.toHex
import com.renea.arete_social.domain.util.hexToByteArray

/**
 * Implementación híbrida de [RepositorioComunidades] bajo la arquitectura Local-First (Auditoría v3).
 *
 * Cuando [featureFlagP2p] está activo:
 * - Las comunidades creadas se registran de forma soberana en el ledger local ([CommunityRepositoryLocal])
 *   con su operación Génesis, par de claves y persistencia Room.
 * - [listarComunidades] combina las comunidades locales soberanas con las comunidades remotas existentes.
 * - Las consultas para comunidades locales se resuelven sin requerir conexión a internet ni servidores centrales.
 */
class RepositorioComunidadesLocalFirst(
    private val localRepo: CommunityRepositoryLocal,
    private val remoteRepo: RepositorioComunidades? = null,
    private val identityManager: IdentityManager,
    private val deviceKeyManager: DeviceKeyManager,
    private val featureFlagP2p: Boolean = true,
    private val syncManagerProveedor: (() -> com.renea.arete_social.data.mesh.sync.CommunityMeshSyncManager?)? = null,
    private val deviceIdProvider: (() -> UUID) = { identityManager.getOrLoadDeviceId() },
    private val almacenMedia: AlmacenMediaPerfil? = null,
    private val context: android.content.Context? = null,
    private val gestorArchivosLanProveedor: (() -> com.renea.arete_social.data.network.wifi.GestorArchivosLan?)? = null,
    private val resolverIdentidad: com.renea.arete_social.domain.repository.ResolverIdentidad? = null,
    private val cambiosCuenta: Flow<Unit> = flowOf(Unit)
) : RepositorioComunidades {


    private val localDeviceId: UUID get() = deviceIdProvider()

    private fun ikActiva(): String? = if (resolverIdentidad != null) {
        resolverIdentidad.miUsuarioId()?.let { resolverIdentidad.miIkHex().takeIf(String::isNotBlank) }
    } else identityManager.takeIf { it.isLoaded }?.ikPublicBytes?.toHex()

    private suspend fun puedeLeer(comunidad: CommunityEntity, verInvitacion: Boolean = false): Boolean {
        if (comunidad.isDissolved) return false
        if (comunidad.tipo.esTipoComunidadAbierta()) return true
        val ik = ikActiva() ?: return false
        val estado = localRepo.memberStatus(comunidad.communityIdHex, ik)
        if (verInvitacion && estado in setOf("INVITED", "REQUESTED")) return true
        return estado == "ACTIVE" && localRepo.getLedger(comunidad.communityIdHex).getState()
            .members[ik]?.status == CommunityMemberState.MemberStatus.ACTIVE
    }

    internal suspend fun puedeLeerContenido(id: String): Boolean =
        localRepo.getCommunity(id)?.let { puedeLeer(it) } == true

    override suspend fun crearComunidad(
        nombre: String,
        descripcion: String,
        tipo: String,
        fotoBytes: ByteArray?,
        extension: String
    ): Comunidad = crearComunidadConCategoria(nombre, descripcion, tipo, "", fotoBytes, extension)

    override suspend fun crearComunidadConCategoria(
        nombre: String,
        descripcion: String,
        tipo: String,
        categoria: String,
        fotoBytes: ByteArray?,
        extension: String
    ): Comunidad {
        if (!featureFlagP2p && remoteRepo != null) {
            return remoteRepo.crearComunidad(nombre, descripcion, tipo, fotoBytes, extension)
        }

        // Si la IK no está cargada, la inicializamos (o usamos un fallback temporal)
        if (!identityManager.isLoaded) {
            identityManager.generateAndLoad()
        }

        val ownerIk = identityManager.ikPublicBytes
        val devId = localDeviceId
        val categoriaEfectiva = categoria.trim().take(64).ifBlank { null }

        val fotoGuardada = if (fotoBytes != null && fotoBytes.isNotEmpty() && almacenMedia != null) {
            almacenMedia.guardarImagen(fotoBytes, esAvatar = true, extension = extension.ifBlank { "jpg" })
        } else null
        val fotoGuardadaPath = fotoGuardada?.let { it.rutaMiniatura.ifBlank { it.rutaArchivo } }

        // Crear soberanamente en el ledger local
        val (communityIdHex, _) = localRepo.createCommunity(
            name = nombre,
            description = descripcion,
            ownerIk = ownerIk,
            deviceId = devId,
            deviceEpoch = 1,
            dksPrivateKey = identityManager.ikPrivateKey,
            tipo = tipo.ifBlank { "ABIERTA" },
            fotoUrl = fotoGuardadaPath,
            categoria = categoriaEfectiva
        )

        // Emitir resumen de inventario al mesh para propagación inmediata a pares cercanos
        runCatching {
            syncManagerProveedor?.invoke()?.emitirResumenInventario(hexToBytes(communityIdHex))
            syncManagerProveedor?.invoke()?.emitirTodosLosMiembros(communityIdHex)
        }

        return Comunidad(
            id = communityIdHex,
            nombre = nombre,
            descripcion = descripcion,
            tipo = tipo.ifBlank { "ABIERTA" },
            fotoUrl = fotoGuardadaPath,
            chatId = communityIdHex,
            liderId = bytesToHex(ownerIk),
            miembrosCount = 1,
            categoria = categoriaEfectiva
        )
    }

    override suspend fun listarComunidades(): List<Comunidad> {
        val entidadesLocales = if (featureFlagP2p) {
            localRepo.getAllCommunities().filter { puedeLeer(it, verInvitacion = true) }
        } else {
            emptyList()
        }
        val mappedLocales = entidadesLocales.map { entityToDomain(it) }

        // Sincronizar proactivamente con pares mesh conocidos
        if (featureFlagP2p) {
            runCatching {
                val syncMgr = syncManagerProveedor?.invoke()
                if (syncMgr != null) {
                    if (entidadesLocales.isNotEmpty()) {
                        syncMgr.anunciarTodasLasComunidades()
                    } else {
                        syncMgr.solicitarDescubrimientoComunidades()
                    }
                }
            }
        }

        // Intento remoto opcional con timeout corto
        val remotas = runCatching {
            remoteRepo?.let { withTimeoutOrNull(1000.milliseconds) { it.listarComunidades() } }
        }.getOrNull() ?: emptyList()

        if (!featureFlagP2p) return remotas

        // Combinamos garantizando que las comunidades locales soberanas tengan precedencia
        val map = linkedMapOf<String, Comunidad>()
        for (remota in remotas) {
            map[remota.id] = remota
        }
        for (local in mappedLocales) {
            map[local.id] = local
        }
        return map.values.toList()
    }

    override suspend fun obtenerComunidad(id: String): Comunidad? {
        if (featureFlagP2p) {
            val local = localRepo.getCommunity(id)
            if (local != null) {
                return local.takeIf { puedeLeer(it, verInvitacion = true) }?.let { entityToDomain(it) }
            }
        }
        return runCatching {
            remoteRepo?.let { withTimeoutOrNull(1000.milliseconds) { it.obtenerComunidad(id) } }
        }.getOrNull()
    }

    override fun observarComunidad(id: String): Flow<Comunidad?> = flow {
        if (featureFlagP2p) {
            if (remoteRepo == null || localRepo.getCommunity(id) != null) {
                emitAll(combine(localRepo.observeCommunity(id), localRepo.observeMembers(id), cambiosCuenta) { local, _, _ ->
                    local?.takeIf { puedeLeer(it, verInvitacion = true) }?.let { entityToDomain(it) }
                })
                return@flow
            }
        }
        remoteRepo?.observarComunidad(id)?.collect { emit(it) }
    }

    private fun esHexValido65Bytes(valor: String): Boolean =
        valor.length == 130 && valor.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    private fun resolverIkHex(idOIk: String): String? {
        if (esHexValido65Bytes(idOIk)) return idOIk.lowercase()
        resolverIdentidad?.ikDe(idOIk)?.takeIf(::esHexValido65Bytes)?.let { return it.lowercase() }
        if (resolverIdentidad?.esMio(idOIk) == true && identityManager.isLoaded) {
            return bytesToHex(identityManager.ikPublicBytes).lowercase()
        }
        return null
    }

    private fun idsCoinciden(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        if (a.equals(b, ignoreCase = true)) return true
        return resolverIdentidad?.mismoUsuario(a, b) == true
    }

    private fun normalizarRolLedger(rol: String): String = when (rol.trim().uppercase()) {
        "OWNER", "CREADOR", "PROPIETARIO", "DUENO", "DUEÑO" -> "OWNER"
        "LEADER", "LIDER", "LÍDER" -> "LEADER"
        "ADMIN", "ADMINISTRADOR", "ADMIN DELEGADO", "ADMIN_DELEGADO" -> "ADMIN"
        "MODERATOR", "MODERADOR" -> "MODERATOR"
        else -> "MEMBER"
    }

    override suspend fun invitarMiembro(comunidadId: String, usuarioId: String): Boolean {
        if (!featureFlagP2p) return false
        return runCatching {
            syncManagerProveedor?.invoke()?.invitarMiembroPrivado(comunidadId, usuarioId) ?: false
        }.getOrDefault(false)
    }

    override suspend fun unirseAComunidad(comunidadId: String, usuarioId: String) {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            check(!local.isDissolved) { "La comunidad está disuelta." }
            val esPrivada = !local.tipo.esTipoComunidadAbierta()
            check(!esPrivada || puedeLeer(local, verInvitacion = true)) { "Falta una invitación para esta cuenta." }
            check(resolverIdentidad?.esMio(usuarioId) != false) { "La solicitud debe salir de la cuenta activa." }
            val status = if (esPrivada) "REQUESTED" else "ACTIVE"
            if (esPrivada && !identityManager.isLoaded) identityManager.generateAndLoad()
            val idEfectivo = resolverIkHex(usuarioId)
                ?: if (esPrivada) bytesToHex(identityManager.ikPublicBytes).lowercase() else usuarioId
            val actual = localRepo.getActiveMembers(comunidadId).any { idsCoinciden(it.authorIkHex, idEfectivo) }
            if (actual) return
            val miNombre = runCatching { com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimoNombre() }.getOrNull()

            if (esPrivada) {
                val myIk = identityManager.ikPublicBytes
                val devId = localDeviceId
                val dkaPubHex = deviceKeyManager.getOrCreateDkaKeyPair(devId.toString()).public.encoded.toHex()
                val state = localRepo.getLedger(comunidadId).getState()
                val joinBody = CommunityJoinRequests.JoinRequestPayload(
                    applicantIkHex = bytesToHex(myIk).lowercase(),
                    applicantDkaPublicKeyDerHex = dkaPubHex,
                    displayName = miNombre.orEmpty(),
                    introMessage = "",
                    requestedAtMs = System.currentTimeMillis(),
                    applicantUsuarioId = resolverIdentidad?.miUsuarioId() ?: usuarioId
                )
                val bodyBytes = kotlinx.serialization.json.Json.encodeToString(
                    CommunityJoinRequests.JoinRequestPayload.serializer(),
                    joinBody
                ).toByteArray(Charsets.UTF_8)
                val joinOp = com.renea.arete_social.data.protocol.OperationEnvelope(
                    version = 1,
                    operationType = com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_JOIN_REQUEST,
                    communityId = hexToBytes(comunidadId),
                    authorIk = myIk,
                    deviceId = devId,
                    deviceEpoch = 1,
                    deviceSeq = 1L,
                    prevOpHash = ByteArray(32),
                    ownerHeadSeq = state.currentHeadSeq,
                    ownerHeadHash = state.currentHeadHash,
                    epochId = hexToBytes(local.currentEpochIdHex),
                    timestamp = System.currentTimeMillis(),
                    bodyBytes = bodyBytes,
                    signatureBytes = ByteArray(0)
                )
                val signedJoin = com.renea.arete_social.data.identity.SignatureManager()
                    .signOperation(joinOp, identityManager.ikPrivateKey)
                val sync = checkNotNull(syncManagerProveedor?.invoke()) { "La sincronización no está disponible." }
                val entregas = sync.prepararSolicitudIngresoPrivada(comunidadId, signedJoin)
                check(entregas.isNotEmpty()) { "Falta un destinatario validado para la solicitud." }
                val resJoin = localRepo.applyOperation(comunidadId, signedJoin, controls = entregas)
                check(resJoin == OwnerSpine.EvaluationStatus.CONFIRMED) {
                    "No se pudo confirmar la solicitud de ingreso en el registro local."
                }
                if (idEfectivo != usuarioId) {
                    runCatching { localRepo.removeLocalMember(comunidadId, usuarioId) }
                }
                runCatching {
                    sync.reintentarEntregasPrivadas()
                }
                return
            }

            localRepo.addLocalMember(comunidadId, idEfectivo, role = "MEMBER", status = status)
            if (idEfectivo != usuarioId) {
                runCatching { localRepo.removeLocalMember(comunidadId, usuarioId) }
            }
            runCatching {
                syncManagerProveedor?.invoke()?.emitirUnionMiembro(
                    communityIdHex = comunidadId,
                    authorIkHex = idEfectivo,
                    role = "MEMBER",
                    status = status,
                    nombre = miNombre
                )
            }
            return
        }
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.unirseAComunidad(comunidadId, usuarioId) } } }
    }

    override suspend fun salirDeComunidad(comunidadId: String, usuarioId: String) {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            if (idsCoinciden(local.ownerIkHex, usuarioId)) return
            val targetIk = resolverIkHex(usuarioId)
            val esCuentaLocal = resolverIdentidad?.esMio(usuarioId) == true ||
                (targetIk != null && resolverIdentidad?.esMio(targetIk) == true)
            if (esCuentaLocal) {
                if (!identityManager.isLoaded) identityManager.generateAndLoad()
                val myIk = identityManager.ikPublicBytes
                val ledger = runCatching { localRepo.getLedger(comunidadId) }.getOrNull()
                val enLedger = ledger?.getState()?.getMember(myIk)
                if (enLedger != null && enLedger.status == CommunityMemberState.MemberStatus.ACTIVE) {
                    val state = ledger.getState()
                    val signedLeave = firmarOperacionLocal(
                        comunidadId = comunidadId,
                        operationType = com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_LEAVE,
                        authorIk = myIk,
                        epochIdHex = local.currentEpochIdHex,
                        headSeq = state.currentHeadSeq,
                        headHash = state.currentHeadHash,
                        bodyBytes = ByteArray(0)
                    )
                    val sync = syncManagerProveedor?.invoke()
                    val privada = !local.tipo.esTipoComunidadAbierta()
                    val avisos = if (privada) sync?.prepararBajaPrivada(signedLeave, state).orEmpty() else emptyList()
                    val res = localRepo.applyOperation(comunidadId, signedLeave, controls = avisos)
                    if (res != OwnerSpine.EvaluationStatus.CONFIRMED) return
                    if (privada) {
                        localRepo.clearEpochKeysForCommunity(comunidadId)
                        sync?.reintentarEntregasPrivadas()
                        return
                    }
                }
            }
            if (!local.tipo.esTipoComunidadAbierta()) return
            localRepo.removeLocalMember(comunidadId, usuarioId)
            if (targetIk != null && !targetIk.equals(usuarioId, ignoreCase = true)) {
                localRepo.removeLocalMember(comunidadId, targetIk)
            }
            if (esCuentaLocal) {
                runCatching { localRepo.clearEpochKeysForCommunity(comunidadId) }
            }
            val idParaRed = targetIk ?: usuarioId
            runCatching {
                syncManagerProveedor?.invoke()?.emitirSalidaMiembro(comunidadId, idParaRed)
            }
            return
        }
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.salirDeComunidad(comunidadId, usuarioId) } } }
    }

    private fun firmarOperacionLocal(
        comunidadId: String,
        operationType: Short,
        authorIk: ByteArray,
        epochIdHex: String,
        headSeq: Long,
        headHash: ByteArray,
        bodyBytes: ByteArray
    ): com.renea.arete_social.data.protocol.OperationEnvelope {
        val op = com.renea.arete_social.data.protocol.OperationEnvelope(
            version = 1,
            operationType = operationType,
            communityId = hexToBytes(comunidadId),
            authorIk = authorIk,
            deviceId = localDeviceId,
            deviceEpoch = 1,
            deviceSeq = headSeq + 1,
            prevOpHash = headHash,
            ownerHeadSeq = headSeq,
            ownerHeadHash = headHash,
            epochId = hexToBytes(epochIdHex),
            timestamp = System.currentTimeMillis(),
            bodyBytes = bodyBytes,
            signatureBytes = ByteArray(0)
        )
        return com.renea.arete_social.data.identity.SignatureManager().signOperation(op, identityManager.ikPrivateKey)
    }

    override suspend fun expulsarMiembro(comunidadId: String, usuarioId: String) {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            if (!identityManager.isLoaded) identityManager.generateAndLoad()
            val myIk = identityManager.ikPublicBytes
            val devId = localDeviceId
            val targetIk = resolverIkHex(usuarioId) ?: return
            val ledger = runCatching { localRepo.getLedger(comunidadId) }.getOrNull() ?: return
            val state = ledger.getState()
            val body = CommunityLedger.ExpelBody(targetIkHex = targetIk)
            val bodyBytes = kotlinx.serialization.json.Json.encodeToString(
                CommunityLedger.ExpelBody.serializer(), body
            ).toByteArray(Charsets.UTF_8)
            val op = com.renea.arete_social.data.protocol.OperationEnvelope(
                version = 1,
                operationType = com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_EXPEL,
                communityId = hexToBytes(comunidadId),
                authorIk = myIk,
                deviceId = devId,
                deviceEpoch = 1,
                deviceSeq = state.currentHeadSeq + 1,
                prevOpHash = state.currentHeadHash,
                ownerHeadSeq = state.currentHeadSeq,
                ownerHeadHash = state.currentHeadHash,
                epochId = hexToBytes(local.currentEpochIdHex),
                timestamp = System.currentTimeMillis(),
                bodyBytes = bodyBytes,
                signatureBytes = ByteArray(0)
            )
            val signedExpel = com.renea.arete_social.data.identity.SignatureManager()
                .signOperation(op, identityManager.ikPrivateKey)
            if (local.tipo.esTipoComunidadAbierta()) {
                check(localRepo.applyOperation(comunidadId, signedExpel) == OwnerSpine.EvaluationStatus.CONFIRMED) {
                    "No se pudo confirmar la expulsión."
                }
            } else {
                checkNotNull(localRepo.rotateEpochKey(comunidadId, myIk, devId, identityManager.ikPrivateKey, signedExpel, targetIk)) {
                    "No se pudo confirmar la expulsión y la nueva clave."
                }
                syncManagerProveedor?.invoke()?.reintentarEntregasPrivadas()
            }
            if (!targetIk.equals(usuarioId, ignoreCase = true)) {
                localRepo.removeLocalMember(comunidadId, usuarioId)
            }
            runCatching {
                syncManagerProveedor?.invoke()?.emitirResumenInventario(hexToBytes(comunidadId))
                syncManagerProveedor?.invoke()?.emitirSalidaMiembro(comunidadId, targetIk)
            }
            return
        }
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.expulsarMiembro(comunidadId, usuarioId) } } }
    }

    override suspend fun transferirLiderazgo(comunidadId: String, nuevoLiderId: String) {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            if (!identityManager.isLoaded) identityManager.generateAndLoad()
            val myIk = identityManager.ikPublicBytes
            val myIkHex = bytesToHex(myIk)
            if (!local.ownerIkHex.equals(myIkHex, ignoreCase = true)) return

            val targetIk = resolverIkHex(nuevoLiderId) ?: return
            val devId = localDeviceId
            val ledger = runCatching { localRepo.getLedger(comunidadId) }.getOrNull() ?: return
            val state = ledger.getState()
            val body = CommunityLedger.RoleDesignateBody(targetIkHex = targetIk, role = "LEADER")
            val bodyBytes = kotlinx.serialization.json.Json.encodeToString(
                CommunityLedger.RoleDesignateBody.serializer(), body
            ).toByteArray(Charsets.UTF_8)

            val op = com.renea.arete_social.data.protocol.OperationEnvelope(
                version = 1,
                operationType = com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_LEADER_DESIGNATE,
                communityId = hexToBytes(comunidadId),
                authorIk = myIk,
                deviceId = devId,
                deviceEpoch = 1,
                deviceSeq = state.currentHeadSeq + 1,
                prevOpHash = state.currentHeadHash,
                ownerHeadSeq = state.currentHeadSeq,
                ownerHeadHash = state.currentHeadHash,
                epochId = hexToBytes(local.currentEpochIdHex),
                timestamp = System.currentTimeMillis(),
                bodyBytes = bodyBytes,
                signatureBytes = ByteArray(0)
            )

            val signed = com.renea.arete_social.data.identity.SignatureManager()
                .signOperation(op, identityManager.ikPrivateKey)
            val resultado = localRepo.applyOperation(comunidadId, signed)
            if (resultado != OwnerSpine.EvaluationStatus.CONFIRMED) return

            if (!targetIk.equals(nuevoLiderId, ignoreCase = true)) {
                localRepo.updateMemberRole(comunidadId, nuevoLiderId, "LEADER")
            }

            runCatching {
                syncManagerProveedor?.invoke()?.emitirResumenInventario(hexToBytes(comunidadId))
                syncManagerProveedor?.invoke()?.emitirTodosLosMiembros(comunidadId)
            }
            return
        }
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.transferirLiderazgo(comunidadId, nuevoLiderId) } } }
    }

    override suspend fun asignarRol(comunidadId: String, usuarioId: String, rol: String) {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            if (!identityManager.isLoaded) identityManager.generateAndLoad()
            val myIk = identityManager.ikPublicBytes
            val devId = localDeviceId
            val rolNormalizado = normalizarRolLedger(rol)
            val targetIk = resolverIkHex(usuarioId) ?: return
            val ledger = runCatching { localRepo.getLedger(comunidadId) }.getOrNull() ?: return
            val state = ledger.getState()

            val opType = when (rolNormalizado) {
                "ADMIN" -> com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_ADMIN_DESIGNATE
                "MODERATOR" -> com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_MODERATOR_DESIGNATE
                else -> com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_ROLE_REVOKE
            }

            val body = CommunityLedger.RoleDesignateBody(targetIkHex = targetIk, role = rolNormalizado)
            val bodyBytes = kotlinx.serialization.json.Json.encodeToString(
                CommunityLedger.RoleDesignateBody.serializer(), body
            ).toByteArray(Charsets.UTF_8)

            val op = com.renea.arete_social.data.protocol.OperationEnvelope(
                version = 1,
                operationType = opType,
                communityId = hexToBytes(comunidadId),
                authorIk = myIk,
                deviceId = devId,
                deviceEpoch = 1,
                deviceSeq = state.currentHeadSeq + 1,
                prevOpHash = state.currentHeadHash,
                ownerHeadSeq = state.currentHeadSeq,
                ownerHeadHash = state.currentHeadHash,
                epochId = hexToBytes(local.currentEpochIdHex),
                timestamp = System.currentTimeMillis(),
                bodyBytes = bodyBytes,
                signatureBytes = ByteArray(0)
            )

            val signed = com.renea.arete_social.data.identity.SignatureManager()
                .signOperation(op, identityManager.ikPrivateKey)
            val resultado = localRepo.applyOperation(comunidadId, signed)
            if (resultado != OwnerSpine.EvaluationStatus.CONFIRMED) return
            if (!targetIk.equals(usuarioId, ignoreCase = true)) {
                localRepo.updateMemberRole(comunidadId, usuarioId, rolNormalizado)
            }

            runCatching {
                syncManagerProveedor?.invoke()?.emitirResumenInventario(hexToBytes(comunidadId))
                syncManagerProveedor?.invoke()?.emitirTodosLosMiembros(comunidadId)
            }
            return
        }
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.asignarRol(comunidadId, usuarioId, rol) } } }
    }

    override suspend fun obtenerRolMiembro(comunidadId: String, usuarioId: String): String? {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            if (idsCoinciden(local.ownerIkHex, usuarioId)) return "OWNER"
            if (idsCoinciden(local.leaderIkHex, usuarioId)) return "LEADER"
            val roomMember = localRepo.getActiveMembers(comunidadId).firstOrNull {
                idsCoinciden(it.authorIkHex, usuarioId)
            }
            if (roomMember != null) return roomMember.role
            val ledger = runCatching { localRepo.getLedger(comunidadId) }.getOrNull()
            val member = ledger?.getState()?.members?.values?.firstOrNull {
                it.status == CommunityMemberState.MemberStatus.ACTIVE &&
                    idsCoinciden(bytesToHex(it.authorIk), usuarioId)
            }
            return member?.role?.name
        }
        return remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.obtenerRolMiembro(comunidadId, usuarioId) } }.getOrNull() }
    }

    override suspend fun listarMiembrosConRoles(comunidadId: String): Map<String, String> {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            if (!puedeLeer(local)) return emptyMap()
            val rolesRoom = localRepo.getActiveMembers(comunidadId).associate { m ->
                val id = resolverIdentidad?.usuarioDe(m.authorIkHex) ?: m.authorIkHex
                id to m.role
            }
            val ledger = runCatching { localRepo.getLedger(comunidadId) }.getOrNull()
            val rolesLedger = ledger?.getState()?.members?.values
                ?.filter { it.status == CommunityMemberState.MemberStatus.ACTIVE }
                ?.associate { m ->
                    val ikHex = bytesToHex(m.authorIk)
                    val id = resolverIdentidad?.usuarioDe(ikHex) ?: ikHex
                    id to m.role.name
                } ?: emptyMap()
            return rolesLedger + rolesRoom
        }
        return remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.listarMiembrosConRoles(comunidadId) } }.getOrNull() } ?: emptyMap()
    }

    override suspend fun actualizarComunidad(id: String, nombre: String, descripcion: String, tipo: String, fotoUrl: String?) {
        val local = localRepo.getCommunity(id)
        if (local != null) {
            val tipoEfectivo = tipo.ifBlank { local.tipo }
            check(!local.isDissolved) { "La comunidad está disuelta." }
            require(tipoEfectivo.esTipoComunidadAbierta() == local.tipo.esTipoComunidadAbierta()) {
                "No se puede cambiar la audiencia de una comunidad existente."
            }
            if (!identityManager.isLoaded) identityManager.generateAndLoad()
            val myIk = identityManager.ikPublicBytes
            check(local.ownerIkHex.equals(bytesToHex(myIk), ignoreCase = true)) {
                "Solo el dueño puede cambiar los datos de la comunidad."
            }
            val state = localRepo.getLedger(id).getState()
            val body = CommunityLedger.RuleChangeBody(name = nombre, description = descripcion, tipo = tipoEfectivo)
            val bodyBytes = kotlinx.serialization.json.Json.encodeToString(
                CommunityLedger.RuleChangeBody.serializer(), body
            ).toByteArray(Charsets.UTF_8)
            val op = com.renea.arete_social.data.protocol.OperationEnvelope(
                version = 1,
                operationType = com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_RULE_CHANGE,
                communityId = hexToBytes(id),
                authorIk = myIk,
                deviceId = localDeviceId,
                deviceEpoch = 1,
                deviceSeq = state.currentHeadSeq + 1,
                prevOpHash = state.currentHeadHash,
                ownerHeadSeq = state.currentHeadSeq,
                ownerHeadHash = state.currentHeadHash,
                epochId = hexToBytes(local.currentEpochIdHex),
                timestamp = System.currentTimeMillis(),
                bodyBytes = bodyBytes,
                signatureBytes = ByteArray(0)
            )
            val signed = com.renea.arete_social.data.identity.SignatureManager()
                .signOperation(op, identityManager.ikPrivateKey)
            val resultado = localRepo.applyOperation(id, signed, localPhotoUrl = fotoUrl?.takeIf(String::isNotBlank))
            check(resultado == OwnerSpine.EvaluationStatus.CONFIRMED) {
                "No se pudo confirmar el cambio de la comunidad. Vuelve a intentarlo."
            }
            syncManagerProveedor?.invoke()?.emitirResumenInventario(hexToBytes(id))
            return
        }
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.actualizarComunidad(id, nombre, descripcion, tipo, fotoUrl) } } }
    }

    override suspend fun eliminarComunidad(comunidadId: String) {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            // Operación DISSOLVE en el ledger local
            if (!identityManager.isLoaded) identityManager.generateAndLoad()
            val myIk = identityManager.ikPublicBytes
            val myIkHex = bytesToHex(myIk)
            if (!local.ownerIkHex.equals(myIkHex, ignoreCase = true)) return

            val devId = localDeviceId
            val ledger = runCatching { localRepo.getLedger(comunidadId) }.getOrNull() ?: return
            val state = ledger.getState()

            val op = com.renea.arete_social.data.protocol.OperationEnvelope(
                version = 1,
                operationType = com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_DISSOLVE,
                communityId = hexToBytes(comunidadId),
                authorIk = myIk,
                deviceId = devId,
                deviceEpoch = 1,
                deviceSeq = state.currentHeadSeq + 1,
                prevOpHash = state.currentHeadHash,
                ownerHeadSeq = state.currentHeadSeq,
                ownerHeadHash = state.currentHeadHash,
                epochId = hexToBytes(local.currentEpochIdHex),
                timestamp = System.currentTimeMillis(),
                bodyBytes = ByteArray(0),
                signatureBytes = ByteArray(0)
            )

            val signed = com.renea.arete_social.data.identity.SignatureManager().signOperation(op, identityManager.ikPrivateKey)
            val resultado = localRepo.applyOperation(comunidadId, signed)
            if (resultado != OwnerSpine.EvaluationStatus.CONFIRMED) return

            runCatching {
                syncManagerProveedor?.invoke()?.emitirResumenInventario(hexToBytes(comunidadId))
            }
            return
        }
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.eliminarComunidad(comunidadId) } } }
    }

    override suspend fun subirAvatarComunidad(comunidadId: String, bytes: ByteArray, extension: String): String {
        // Local-first: save via AlmacenMediaPerfil and persist path+hash in Room
        val media = almacenMedia
        if (media != null && bytes.isNotEmpty()) {
            val resultado = runCatching {
                media.guardarImagen(bytes, esAvatar = true, extension = extension.ifBlank { "jpg" })
            }.getOrNull()
            if (resultado != null) {
                val ruta = resultado.rutaMiniatura.ifBlank { resultado.rutaArchivo }
                val hash = resultado.hashSha256
                if (ruta.isNotBlank()) {
                    val local = localRepo.getCommunity(comunidadId)
                    if (local != null) {
                        localRepo.updateCommunity(
                            local.copy(
                                fotoUrl = ruta,
                                fotoHash = hash.ifBlank { local.fotoHash },
                                updatedAtMs = System.currentTimeMillis()
                            )
                        )
                    }
                    return ruta
                }
            }
        }
        return remoteRepo?.let { runCatching { withTimeoutOrNull(2000.milliseconds) { it.subirAvatarComunidad(comunidadId, bytes, extension) } }.getOrNull() } ?: ""
    }

    override suspend fun esMiembro(comunidadId: String, usuarioId: String): Boolean {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            if (idsCoinciden(local.ownerIkHex, usuarioId) || idsCoinciden(local.leaderIkHex, usuarioId)) {
                return true
            }
            val miembrosRoom = localRepo.getActiveMembers(comunidadId)
            if (miembrosRoom.any { m -> idsCoinciden(m.authorIkHex, usuarioId) }) {
                return true
            }
            val ledger = runCatching { localRepo.getLedger(comunidadId) }.getOrNull()
            return ledger?.getState()?.members?.values?.any { m ->
                idsCoinciden(bytesToHex(m.authorIk), usuarioId) &&
                    m.status == CommunityMemberState.MemberStatus.ACTIVE
            } ?: false
        }
        return runCatching { withTimeoutOrNull(1000.milliseconds) { remoteRepo?.esMiembro(comunidadId, usuarioId) } }.getOrNull() ?: false
    }

    override suspend fun listarMiembrosIds(comunidadId: String): List<String> {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            if (!puedeLeer(local)) return emptyList()
            val miembrosRoom = localRepo.getActiveMembers(comunidadId).map { m ->
                resolverIdentidad?.usuarioDe(m.authorIkHex) ?: m.authorIkHex
            }
            val ledger = runCatching { localRepo.getLedger(comunidadId) }.getOrNull()
            val miembrosLedger = ledger?.getState()?.members?.values
                ?.filter { it.status == CommunityMemberState.MemberStatus.ACTIVE }
                ?.map { m ->
                    val ikHex = bytesToHex(m.authorIk)
                    resolverIdentidad?.usuarioDe(ikHex) ?: ikHex
                } ?: emptyList()
            return (miembrosRoom + miembrosLedger).distinct()
        }
        return runCatching { withTimeoutOrNull(1000.milliseconds) { remoteRepo?.listarMiembrosIds(comunidadId) } }.getOrNull() ?: emptyList()
    }

    override suspend fun crearPublicacionMuro(
        comunidadId: String,
        autorId: String,
        autorNombre: String,
        contenido: String,
        imagenBytes: ByteArray?,
        extension: String,
        categoria: String
    ): PublicacionMuro {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            check(puedeLeer(local) && esMiembro(comunidadId, autorId)) { "Solo los miembros activos pueden publicar." }
            check(resolverIdentidad?.esMio(autorId) != false) { "No puedes publicar en nombre de otra persona." }
            var fotoGuardadaPath: String? = null
            val media = almacenMedia
            if (imagenBytes != null && imagenBytes.isNotEmpty() && media != null) {
                val guardado = media.guardarImagen(imagenBytes, esAvatar = false, extension = extension.ifBlank { "jpg" })
                fotoGuardadaPath = guardado.rutaMiniatura.ifBlank { guardado.rutaArchivo }
            }

            val borrador = PublicacionMuro(
                id = UUID.randomUUID().toString(),
                autorId = autorId,
                autor = autorNombre,
                tiempo = "Ahora",
                texto = contenido,
                imagenUri = fotoGuardadaPath,
                categoria = categoria,
                likes = 0,
                likedPorMi = false
            )
            val syncManager = syncManagerProveedor?.invoke()
            val pub = if (local.tipo.esTipoComunidadAbierta() && syncManager != null) {
                syncManager.firmarPublicacionAbierta(comunidadId, borrador)
            } else borrador
            context?.let { ctx ->
                GestorMuroComunidades.inicializar(ctx)
                GestorMuroComunidades.guardarPublicacion(comunidadId, pub)
            }
            syncManager?.emitirPublicacion(comunidadId, pub)
            return pub
        }
        return remoteRepo?.crearPublicacionMuro(
            comunidadId, autorId, autorNombre, contenido, imagenBytes, extension, categoria
        ) ?: PublicacionMuro(
            id = UUID.randomUUID().toString(),
            autorId = autorId,
            autor = autorNombre,
            tiempo = "Ahora",
            texto = contenido,
            imagenUri = null,
            categoria = categoria,
            likes = 0,
            likedPorMi = false
        )
    }

    override suspend fun listarPublicacionesMuro(comunidadId: String): List<PublicacionMuro> {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            if (!puedeLeer(local)) return emptyList()
            context?.let { ctx ->
                GestorMuroComunidades.inicializar(ctx)
                val lista = GestorMuroComunidades.obtenerPublicaciones(comunidadId)
                if (lista.isNotEmpty()) return lista
            }
            return emptyList()
        }
        return runCatching {
            remoteRepo?.let { withTimeoutOrNull(1000.milliseconds) { it.listarPublicacionesMuro(comunidadId) } }
        }.getOrNull() ?: emptyList()
    }

    override suspend fun toggleLikePublicacion(comunidadId: String, publicacionId: String, usuarioId: String): PublicacionMuro? {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            if (!puedeLeer(local) || resolverIdentidad?.esMio(usuarioId) == false) return null
            context?.let { ctx ->
                GestorMuroComunidades.inicializar(ctx)
                val actualizado = GestorMuroComunidades.toggleLike(comunidadId, publicacionId, usuarioId)
                if (actualizado != null) {
                    syncManagerProveedor?.invoke()?.emitirLikePublicacion(comunidadId, publicacionId, usuarioId)
                }
                return actualizado
            }
            return null
        }
        return remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.toggleLikePublicacion(comunidadId, publicacionId, usuarioId) } }.getOrNull() }
    }

    override suspend fun subirArchivoComunidad(
        comunidadId: String,
        autorId: String,
        autorNombre: String,
        nombreArchivo: String,
        bytes: ByteArray,
        tipoMime: String
    ): ArchivoComunidad {
        check(puedeLeerContenido(comunidadId) && esMiembro(comunidadId, autorId) &&
            resolverIdentidad?.esMio(autorId) != false
        ) { "Solo los miembros activos pueden subir archivos." }
        val fileId = UUID.randomUUID().toString()
        var rutaArchivo = ""
        context?.let { ctx ->
            runCatching {
                val dir = java.io.File(ctx.filesDir, "media/comunidades/$comunidadId")
                if (!dir.exists()) dir.mkdirs()
                val destFile = java.io.File(dir, "$fileId.dat")
                destFile.writeBytes(bytes)
                rutaArchivo = destFile.absolutePath
            }
        }
        val archivo = ArchivoComunidad(
            id = fileId,
            comunidadId = comunidadId,
            nombre = nombreArchivo,
            url = rutaArchivo,
            tipoMime = tipoMime,
            tamanoBytes = bytes.size.toLong(),
            autorNombre = autorNombre
        )
        context?.let { ctx ->
            com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades.inicializar(ctx)
            com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades.guardarArchivo(comunidadId, archivo)
        }
        return archivo
    }

    override suspend fun listarArchivosComunidad(comunidadId: String): List<ArchivoComunidad> {
        if (!puedeLeerContenido(comunidadId)) return emptyList()
        context?.let { ctx ->
            com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades.inicializar(ctx)
            val archivos = com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades.obtenerArchivos(comunidadId)
            if (archivos.isNotEmpty()) return archivos
        }
        return emptyList()
    }

    override fun solicitarArchivosLan(comunidadId: String, destinoPeerId: String) {
        gestorArchivosLanProveedor?.invoke()?.solicitarListaArchivos(comunidadId, destinoPeerId)
    }

    override fun descargarArchivoLan(comunidadId: String, archivoId: String, destinoPeerId: String) {
        gestorArchivosLanProveedor?.invoke()?.descargarArchivo(comunidadId, archivoId, destinoPeerId)
    }

    // ─── Bandeja de aprobación ───

    override suspend fun listarSolicitudesPendientes(comunidadId: String): List<String> {
        if (!featureFlagP2p) return emptyList()
        val comunidad = localRepo.getCommunity(comunidadId) ?: return emptyList()
        val ik = ikActiva() ?: return emptyList()
        if (!puedeLeer(comunidad, verInvitacion = true)) return emptyList()
        val rol = localRepo.getLedger(comunidadId).getState().members[ik]?.role
        return if (rol != null && CommunityAuthority.hasPermission(rol, CommunityAuthority.Permission.APPROVE_JOIN)) {
            localRepo.getPendingRequests(comunidadId).map { it.authorIkHex }
        } else listOf(ik).filter { localRepo.memberStatus(comunidadId, it) == "REQUESTED" }
    }

    override suspend fun aprobarMiembro(comunidadId: String, solicitanteId: String) {
        if (!featureFlagP2p) return
        val local = checkNotNull(localRepo.getCommunity(comunidadId)) { "La comunidad no existe." }
        check(!local.isDissolved) { "La comunidad está disuelta." }
        check(localRepo.getPendingRequests(comunidadId).any { idsCoinciden(it.authorIkHex, solicitanteId) }) {
            "La solicitud ya no está pendiente."
        }

        // Necesitamos la clave IK del aprobador (líder/admin local)
        if (!identityManager.isLoaded) identityManager.generateAndLoad()
        val approverIk = identityManager.ikPublicBytes
        val devId = localDeviceId

        val targetIk = checkNotNull(resolverIkHex(solicitanteId)) { "Falta verificar la identidad del solicitante." }

        // Obtener el head actual del ledger para encadenar la operación si tenemos IK hex válida
        val ledger = localRepo.getLedger(comunidadId)
        run {
            val state = ledger.getState()
            val communityIdBytes = hexToBytes(comunidadId)
            val epochIdBytes = hexToBytes(local.currentEpochIdHex)

            // Cuerpo: RoleDesignateBody para que el CommunityLedger decodifique la membresía correctamente
            val body = CommunityLedger.RoleDesignateBody(
                targetIkHex = targetIk, role = "MEMBER",
                targetUsuarioId = resolverIdentidad?.usuarioDe(targetIk)?.takeIf { it != targetIk }
            )
            val bodyBytes = kotlinx.serialization.json.Json.encodeToString(CommunityLedger.RoleDesignateBody.serializer(), body).toByteArray(Charsets.UTF_8)

            val op = com.renea.arete_social.data.protocol.OperationEnvelope(
                version = 1,
                operationType = com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_JOIN_ACCEPT,
                communityId = communityIdBytes,
                authorIk = approverIk,
                deviceId = devId,
                deviceEpoch = 1,
                deviceSeq = state.currentHeadSeq + 1,
                prevOpHash = state.currentHeadHash,
                ownerHeadSeq = state.currentHeadSeq,
                ownerHeadHash = state.currentHeadHash,
                epochId = epochIdBytes,
                timestamp = System.currentTimeMillis(),
                bodyBytes = bodyBytes,
                signatureBytes = ByteArray(0)
            )

            val signed = com.renea.arete_social.data.identity.SignatureManager().signOperation(op, identityManager.ikPrivateKey)
            val resultado = localRepo.applyOperation(
                comunidadId, signed,
                keyRecipientIk = targetIk.takeUnless { local.tipo.esTipoComunidadAbierta() }
            )
            check(resultado == OwnerSpine.EvaluationStatus.CONFIRMED) {
                "No se pudo confirmar la aprobación en el registro de la comunidad."
            }
        }
        if (!targetIk.equals(solicitanteId, ignoreCase = true)) {
            runCatching { localRepo.removeLocalMember(comunidadId, solicitanteId) }
        }

        if (!local.tipo.esTipoComunidadAbierta()) syncManagerProveedor?.invoke()?.reintentarEntregasPrivadas()

        // Emitir sincronización y membrecía al mesh para que el miembro aprobado se entere
        runCatching {
            syncManagerProveedor?.invoke()?.emitirResumenInventario(hexToBytes(comunidadId))
            syncManagerProveedor?.invoke()?.emitirUnionMiembro(comunidadId, targetIk, role = "MEMBER", status = "ACTIVE")
            syncManagerProveedor?.invoke()?.emitirTodosLosMiembros(comunidadId)
        }
    }

    private suspend fun entityToDomain(entity: CommunityEntity): Comunidad {
        val miembrosCount = runCatching { localRepo.getActiveMembers(entity.communityIdHex).size }.getOrDefault(1)
        return Comunidad(
            id = entity.communityIdHex,
            nombre = entity.name,
            descripcion = entity.description,
            tipo = entity.tipo,
            fotoUrl = entity.fotoUrl,
            chatId = entity.communityIdHex,
            liderId = entity.leaderIkHex ?: entity.ownerIkHex,
            miembrosCount = miembrosCount,
            categoria = entity.categoria
        )
    }

    private fun bytesToHex(bytes: ByteArray): String = bytes.toHex()

    private fun hexToBytes(hex: String): ByteArray = hex.hexToByteArray()
}

