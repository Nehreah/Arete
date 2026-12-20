package com.renea.arete_social.data.community

import com.renea.arete_social.domain.model.CambioFotoPublicacion

import com.renea.arete_social.data.identity.DeviceKeyManager
import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.mesh.sync.MiniaturaPublicacionMuro
import com.renea.arete_social.data.local.room.entity.CommunityEntity
import com.renea.arete_social.domain.model.Comunidad
import com.renea.arete_social.domain.model.esTipoComunidadAbierta
import com.renea.arete_social.domain.repository.RepositorioComunidades
import com.renea.arete_social.domain.model.ArchivoComunidad
import com.renea.arete_social.domain.model.PublicacionMuro
import com.renea.arete_social.data.local.mural.GestorMuroComunidades
import com.renea.arete_social.data.protocol.OwnerSpine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    private val cambiosCuenta: Flow<Unit> = flowOf(Unit),
    private val esUsuarioBloqueado: (String) -> Boolean = { false },
    private val almacenArchivos: com.renea.arete_social.data.local.media.AlmacenArchivosComunidad? = null
) : RepositorioComunidades {


    private val localDeviceId: UUID get() = deviceIdProvider()

    private fun bloqueado(usuarioId: String?): Boolean {
        if (usuarioId.isNullOrBlank()) return false
        if (runCatching { esUsuarioBloqueado(usuarioId) }.getOrDefault(false)) return true
        val alt = runCatching { resolverIdentidad?.usuarioDe(usuarioId) }.getOrNull()
        return alt != null && alt != usuarioId &&
            runCatching { esUsuarioBloqueado(alt) }.getOrDefault(false)
    }

    private fun comunidadBloqueada(comunidad: Comunidad): Boolean =
        bloqueado(comunidad.liderId) || bloqueado(comunidad.id)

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

        val fotoGuardadaPath = fotoBytes?.let { bytes ->
            withContext(Dispatchers.IO) { prepararArchivoAvatar(bytes) }
        }
        val avatar = fotoGuardadaPath?.let { ruta ->
            withContext(Dispatchers.IO) { describirAvatar(ruta) }
        }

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
            categoria = categoriaEfectiva,
            avatar = avatar
        )

        // Emitir resumen de inventario al mesh para propagación inmediata a pares cercanos
        runCatching {
            syncManagerProveedor?.invoke()?.emitirResumenInventario(communityIdHex.hexToByteArray())
            syncManagerProveedor?.invoke()?.emitirTodosLosMiembros(communityIdHex)
        }

        return Comunidad(
            id = communityIdHex,
            nombre = nombre,
            descripcion = descripcion,
            tipo = tipo.ifBlank { "ABIERTA" },
            fotoUrl = fotoGuardadaPath,
            chatId = communityIdHex,
            liderId = ownerIk.toHex(),
            miembrosCount = 1,
            categoria = categoriaEfectiva
        )
    }

    override suspend fun listarComunidades(): List<Comunidad> {
        val entidadesLocales = if (featureFlagP2p) {
            localRepo.getAllCommunities().filter {
                puedeLeer(it, verInvitacion = true) &&
                    !bloqueado(it.ownerIkHex) && !bloqueado(it.leaderIkHex)
            }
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
            if (!comunidadBloqueada(remota)) map[remota.id] = remota
        }
        for (local in mappedLocales) {
            if (!comunidadBloqueada(local)) map[local.id] = local
        }
        return map.values.toList()
    }

    override suspend fun obtenerComunidad(id: String): Comunidad? {
        if (featureFlagP2p) {
            val local = localRepo.getCommunity(id)
            if (local != null) {
                if (bloqueado(local.ownerIkHex) || bloqueado(local.leaderIkHex)) return null
                return local.takeIf { puedeLeer(it, verInvitacion = true) }?.let { entityToDomain(it) }?.takeUnless(::comunidadBloqueada)
            }
        }
        return runCatching {
            remoteRepo?.let { withTimeoutOrNull(1000.milliseconds) { it.obtenerComunidad(id) } }
        }.getOrNull()?.takeUnless(::comunidadBloqueada)
    }

    override fun observarComunidad(id: String): Flow<Comunidad?> = flow {
        if (featureFlagP2p) {
            if (remoteRepo == null || localRepo.getCommunity(id) != null) {
                emitAll(combine(localRepo.observeCommunity(id), localRepo.observeMembers(id), cambiosCuenta) { local, _, _ ->
                    local?.takeIf { puedeLeer(it, verInvitacion = true) }
                        ?.takeUnless { bloqueado(it.ownerIkHex) || bloqueado(it.leaderIkHex) }
                        ?.let { entityToDomain(it) }
                        ?.takeUnless(::comunidadBloqueada)
                })
                return@flow
            }
        }
        remoteRepo?.observarComunidad(id)?.collect { emit(it?.takeUnless(::comunidadBloqueada)) }
    }

    private fun esHexValido65Bytes(valor: String): Boolean =
        valor.length == 130 && valor.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    private fun resolverIkHex(idOIk: String): String? {
        if (esHexValido65Bytes(idOIk)) return idOIk.lowercase()
        resolverIdentidad?.ikDe(idOIk)?.takeIf(::esHexValido65Bytes)?.let { return it.lowercase() }
        if (resolverIdentidad?.esMio(idOIk) == true && identityManager.isLoaded) {
            return identityManager.ikPublicBytes.toHex().lowercase()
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
        if (!featureFlagP2p || bloqueado(usuarioId)) return false
        return runCatching {
            syncManagerProveedor?.invoke()?.invitarMiembroPrivado(comunidadId, usuarioId) ?: false
        }.getOrDefault(false)
    }

    override suspend fun unirseAComunidad(comunidadId: String, usuarioId: String) {
        require(!bloqueado(usuarioId)) { "Esta cuenta está bloqueada en este dispositivo." }
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            check(!local.isDissolved) { "La comunidad está disuelta." }
            val esPrivada = !local.tipo.esTipoComunidadAbierta()
            check(!esPrivada || puedeLeer(local, verInvitacion = true)) { "Falta una invitación para esta cuenta." }
            check(resolverIdentidad?.esMio(usuarioId) != false) { "La solicitud debe salir de la cuenta activa." }
            val status = if (esPrivada) "REQUESTED" else "ACTIVE"
            if (esPrivada && !identityManager.isLoaded) identityManager.generateAndLoad()
            val idEfectivo = resolverIkHex(usuarioId)
                ?: if (esPrivada) identityManager.ikPublicBytes.toHex().lowercase() else usuarioId
            val actual = localRepo.getActiveMembers(comunidadId).any { idsCoinciden(it.authorIkHex, idEfectivo) }
            if (actual) return
            val miNombre = runCatching { com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerUltimoNombre() }.getOrNull()

            if (esPrivada) {
                val myIk = identityManager.ikPublicBytes
                val devId = localDeviceId
                val dkaPubHex = deviceKeyManager.getOrCreateDkaKeyPair(devId.toString()).public.encoded.toHex()
                val state = localRepo.getLedger(comunidadId).getState()
                val joinBody = CommunityJoinRequests.JoinRequestPayload(
                    applicantIkHex = myIk.toHex().lowercase(),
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
                    communityId = comunidadId.hexToByteArray(),
                    authorIk = myIk,
                    deviceId = devId,
                    deviceEpoch = 1,
                    deviceSeq = 1L,
                    prevOpHash = ByteArray(32),
                    ownerHeadSeq = state.currentHeadSeq,
                    ownerHeadHash = state.currentHeadHash,
                    epochId = local.currentEpochIdHex.hexToByteArray(),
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
            communityId = comunidadId.hexToByteArray(),
            authorIk = authorIk,
            deviceId = localDeviceId,
            deviceEpoch = 1,
            deviceSeq = headSeq + 1,
            prevOpHash = headHash,
            ownerHeadSeq = headSeq,
            ownerHeadHash = headHash,
            epochId = epochIdHex.hexToByteArray(),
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
                communityId = comunidadId.hexToByteArray(),
                authorIk = myIk,
                deviceId = devId,
                deviceEpoch = 1,
                deviceSeq = state.currentHeadSeq + 1,
                prevOpHash = state.currentHeadHash,
                ownerHeadSeq = state.currentHeadSeq,
                ownerHeadHash = state.currentHeadHash,
                epochId = local.currentEpochIdHex.hexToByteArray(),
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
                syncManagerProveedor?.invoke()?.emitirResumenInventario(comunidadId.hexToByteArray())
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
            val myIkHex = myIk.toHex()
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
                communityId = comunidadId.hexToByteArray(),
                authorIk = myIk,
                deviceId = devId,
                deviceEpoch = 1,
                deviceSeq = state.currentHeadSeq + 1,
                prevOpHash = state.currentHeadHash,
                ownerHeadSeq = state.currentHeadSeq,
                ownerHeadHash = state.currentHeadHash,
                epochId = local.currentEpochIdHex.hexToByteArray(),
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
                syncManagerProveedor?.invoke()?.emitirResumenInventario(comunidadId.hexToByteArray())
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
                communityId = comunidadId.hexToByteArray(),
                authorIk = myIk,
                deviceId = devId,
                deviceEpoch = 1,
                deviceSeq = state.currentHeadSeq + 1,
                prevOpHash = state.currentHeadHash,
                ownerHeadSeq = state.currentHeadSeq,
                ownerHeadHash = state.currentHeadHash,
                epochId = local.currentEpochIdHex.hexToByteArray(),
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
                syncManagerProveedor?.invoke()?.emitirResumenInventario(comunidadId.hexToByteArray())
                syncManagerProveedor?.invoke()?.emitirTodosLosMiembros(comunidadId)
            }
            return
        }
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.asignarRol(comunidadId, usuarioId, rol) } } }
    }

    override suspend fun obtenerRolMiembro(comunidadId: String, usuarioId: String): String? {
        if (bloqueado(usuarioId)) return null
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
                    idsCoinciden(it.authorIk.toHex(), usuarioId)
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
            }.filterKeys { !bloqueado(it) }
            val ledger = runCatching { localRepo.getLedger(comunidadId) }.getOrNull()
            val rolesLedger = ledger?.getState()?.members?.values
                ?.filter { it.status == CommunityMemberState.MemberStatus.ACTIVE }
                ?.associate { m ->
                    val ikHex = m.authorIk.toHex()
                    val id = resolverIdentidad?.usuarioDe(ikHex) ?: ikHex
                    id to m.role.name
                }?.filterKeys { !bloqueado(it) } ?: emptyMap()
            return rolesLedger + rolesRoom
        }
        return remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.listarMiembrosConRoles(comunidadId) } }.getOrNull() } ?: emptyMap()
    }

    override suspend fun actualizarComunidad(
        id: String, nombre: String, descripcion: String, tipo: String, fotoUrl: String?
    ): Unit = withContext(Dispatchers.IO) {
        val local = localRepo.getCommunity(id)
        if (local != null) {
            val tipoEfectivo = tipo.ifBlank { local.tipo }
            val myIk = verificarPropietarioEditable(local)
            require(tipoEfectivo.esTipoComunidadAbierta() == local.tipo.esTipoComunidadAbierta()) {
                "No se puede cambiar la audiencia de una comunidad existente."
            }
            val rutaNueva = fotoUrl?.takeIf(String::isNotBlank)
            val avatar = rutaNueva?.let(::describirAvatar)
            val state = localRepo.getLedger(id).getState()
            val body = CommunityLedger.RuleChangeBody(
                name = nombre, description = descripcion, tipo = tipoEfectivo, avatar = avatar
            )
            val bodyBytes = kotlinx.serialization.json.Json.encodeToString(
                CommunityLedger.RuleChangeBody.serializer(), body
            ).toByteArray(Charsets.UTF_8)
            val op = com.renea.arete_social.data.protocol.OperationEnvelope(
                version = 1,
                operationType = com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_RULE_CHANGE,
                communityId = id.hexToByteArray(),
                authorIk = myIk,
                deviceId = localDeviceId,
                deviceEpoch = 1,
                deviceSeq = state.currentHeadSeq + 1,
                prevOpHash = state.currentHeadHash,
                ownerHeadSeq = state.currentHeadSeq,
                ownerHeadHash = state.currentHeadHash,
                epochId = local.currentEpochIdHex.hexToByteArray(),
                timestamp = System.currentTimeMillis(),
                bodyBytes = bodyBytes,
                signatureBytes = ByteArray(0)
            )
            val signed = com.renea.arete_social.data.identity.SignatureManager()
                .signOperation(op, identityManager.ikPrivateKey)
            val resultado = localRepo.applyOperation(id, signed, localPhotoUrl = rutaNueva)
            check(resultado == OwnerSpine.EvaluationStatus.CONFIRMED) {
                "No se pudo confirmar el cambio de la comunidad. Vuelve a intentarlo."
            }
            syncManagerProveedor?.invoke()?.emitirResumenInventario(id.hexToByteArray())
            return@withContext
        }
        val remoto = checkNotNull(remoteRepo) { "La comunidad no está disponible." }
        check(withTimeoutOrNull(1000.milliseconds) {
            remoto.actualizarComunidad(id, nombre, descripcion, tipo, fotoUrl)
        } != null) { "No se pudo confirmar el cambio de la comunidad." }
    }

    override suspend fun eliminarComunidad(comunidadId: String) {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            // Operación DISSOLVE en el ledger local
            if (!identityManager.isLoaded) identityManager.generateAndLoad()
            val myIk = identityManager.ikPublicBytes
            val myIkHex = myIk.toHex()
            if (!local.ownerIkHex.equals(myIkHex, ignoreCase = true)) return

            val devId = localDeviceId
            val ledger = runCatching { localRepo.getLedger(comunidadId) }.getOrNull() ?: return
            val state = ledger.getState()

            val op = com.renea.arete_social.data.protocol.OperationEnvelope(
                version = 1,
                operationType = com.renea.arete_social.data.protocol.OperationEnvelope.TYPE_DISSOLVE,
                communityId = comunidadId.hexToByteArray(),
                authorIk = myIk,
                deviceId = devId,
                deviceEpoch = 1,
                deviceSeq = state.currentHeadSeq + 1,
                prevOpHash = state.currentHeadHash,
                ownerHeadSeq = state.currentHeadSeq,
                ownerHeadHash = state.currentHeadHash,
                epochId = local.currentEpochIdHex.hexToByteArray(),
                timestamp = System.currentTimeMillis(),
                bodyBytes = ByteArray(0),
                signatureBytes = ByteArray(0)
            )

            val signed = com.renea.arete_social.data.identity.SignatureManager().signOperation(op, identityManager.ikPrivateKey)
            val resultado = localRepo.applyOperation(comunidadId, signed)
            if (resultado != OwnerSpine.EvaluationStatus.CONFIRMED) return

            runCatching {
                syncManagerProveedor?.invoke()?.emitirResumenInventario(comunidadId.hexToByteArray())
            }
            return
        }
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000.milliseconds) { it.eliminarComunidad(comunidadId) } } }
    }

    override suspend fun subirAvatarComunidad(comunidadId: String, bytes: ByteArray, extension: String): String =
        withContext(Dispatchers.IO) {
            val local = localRepo.getCommunity(comunidadId)
            if (local != null) {
                verificarPropietarioEditable(local)
                return@withContext prepararArchivoAvatar(bytes)
            }
            val remoto = checkNotNull(remoteRepo) { "La comunidad no está disponible." }
            val url = withTimeoutOrNull(2000.milliseconds) { remoto.subirAvatarComunidad(comunidadId, bytes, extension) }
            check(!url.isNullOrBlank()) { "No se pudo guardar el avatar de la comunidad." }
            url
        }

    private fun verificarPropietarioEditable(comunidad: CommunityEntity): ByteArray {
        check(!comunidad.isDissolved) { "La comunidad está disuelta." }
        if (!identityManager.isLoaded) identityManager.generateAndLoad()
        val identidad = identityManager.ikPublicBytes
        check(comunidad.ownerIkHex.equals(identidad.toHex(), ignoreCase = true)) {
            "Solo el dueño puede cambiar los datos de la comunidad."
        }
        return identidad
    }

    private fun prepararArchivoAvatar(bytes: ByteArray): String {
        val media = checkNotNull(almacenMedia) { "No se pudo abrir el almacenamiento de fotos." }
        val miniatura = requireNotNull(com.renea.arete_social.data.mesh.sync.MiniaturaPublicacionMuro.generarJpeg(bytes, 4_000)) {
            "No se pudo preparar el avatar. Elige una imagen válida de hasta 4 MiB."
        }
        return media.guardarAvatarComunidad(miniatura).absolutePath
    }

    private fun describirAvatar(ruta: String): CommunityLedger.AvatarComunidad {
        val media = checkNotNull(almacenMedia) { "No se pudo abrir el almacenamiento de fotos." }
        val bytes = checkNotNull(media.leerImagenLocal(ruta, CommunityLedger.AvatarComunidad.MAX_BYTES)) {
            "No se pudo leer el avatar preparado."
        }
        return CommunityLedger.AvatarComunidad(media.calcularHashSha256(bytes), bytes.size)
    }

    override suspend fun esMiembro(comunidadId: String, usuarioId: String): Boolean {
        if (bloqueado(usuarioId)) return false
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
                idsCoinciden(m.authorIk.toHex(), usuarioId) &&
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
                    val ikHex = m.authorIk.toHex()
                    resolverIdentidad?.usuarioDe(ikHex) ?: ikHex
                } ?: emptyList()
            return (miembrosRoom + miembrosLedger).distinct().filterNot(::bloqueado)
        }
        return runCatching { withTimeoutOrNull(1000.milliseconds) { remoteRepo?.listarMiembrosIds(comunidadId) } }.getOrNull()?.filterNot(::bloqueado) ?: emptyList()
    }

    override suspend fun crearPublicacionMuro(
        comunidadId: String,
        autorId: String,
        autorNombre: String,
        contenido: String,
        imagenBytes: ByteArray?,
        extension: String,
        categoria: String,
        oficial: Boolean
    ): PublicacionMuro = withContext(Dispatchers.IO) {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            check(!bloqueado(autorId)) { "Esta cuenta está bloqueada en este dispositivo." }
            check(puedeLeer(local) && esMiembro(comunidadId, autorId)) { "Solo los miembros activos pueden publicar." }
            check(resolverIdentidad?.esMio(autorId) != false) { "No puedes publicar en nombre de otra persona." }
            check(!oficial || localRepo.puedePublicarGaceta(comunidadId, identityManager.ikPublicBytes.toHex())) {
                "Solo las personas autorizadas pueden publicar en la Gaceta."
            }
            val ctx = checkNotNull(context) { "No se pudo abrir el almacenamiento de la comunidad." }
            val borrador = PublicacionMuro(
                id = UUID.randomUUID().toString(),
                autorId = autorId,
                autor = autorNombre,
                tiempo = java.time.Instant.now().toString(),
                texto = contenido,
                categoria = categoria,
                oficial = oficial,
                likes = 0,
                likedPorMi = false
            )
            val syncManager = syncManagerProveedor?.invoke()
            val preparada = syncManager?.prepararPublicacionNueva(
                comunidadId, local.tipo.esTipoComunidadAbierta(), borrador, imagenBytes
            )
            val fotoGuardadaPath = imagenBytes?.let { bytes ->
                require(bytes.isNotEmpty()) { "La foto está vacía." }
                val media = checkNotNull(almacenMedia) { "No se pudo abrir el almacenamiento de fotos." }
                media.guardarFotoMural(bytes)
            }
            val pub = (preparada ?: borrador).copy(
                imagenUri = fotoGuardadaPath, pendiente = preparada != null,
                fotoLanLocal = fotoGuardadaPath != null && preparada?.fotoLan != null
            )
            try {
                GestorMuroComunidades.inicializar(ctx)
                check(GestorMuroComunidades.guardarPublicacion(comunidadId, pub, confirmarEscritura = true)) {
                    "No se pudo guardar la publicación."
                }
            } catch (e: Exception) {
                fotoGuardadaPath?.let { almacenMedia?.borrarFotoMural(it) }
                throw e
            }
            if (preparada != null) syncManager.emitirPublicacion(comunidadId, preparada)
            return@withContext pub
        }
        remoteRepo?.crearPublicacionMuro(
            comunidadId, autorId, autorNombre, contenido, imagenBytes, extension, categoria, oficial
        ) ?: error("La comunidad no está disponible.")
    }

    override suspend fun editarPublicacionMuro(
        comunidadId: String, publicacionId: String, autorId: String, texto: String, foto: CambioFotoPublicacion
    ): PublicacionMuro = actualizarPublicacionMuro(comunidadId, publicacionId, autorId, texto, foto)

    override suspend fun retirarPublicacionMuro(comunidadId: String, publicacionId: String, autorId: String) {
        actualizarPublicacionMuro(comunidadId, publicacionId, autorId, texto = null, cambioFoto = CambioFotoPublicacion.Quitar)
    }

    override suspend fun descargarFotoPublicacion(comunidadId: String, publicacionId: String, revision: Long): Boolean =
        gestorArchivosLanProveedor?.invoke()?.descargarFoto(comunidadId, publicacionId, revision) == true

    private suspend fun actualizarPublicacionMuro(
        comunidadId: String, publicacionId: String, autorId: String, texto: String?, cambioFoto: CambioFotoPublicacion
    ): PublicacionMuro = withContext(Dispatchers.IO) {
        val comunidad = localRepo.getCommunity(comunidadId) ?: error("La comunidad no está disponible.")
        check(!bloqueado(autorId)) { "Esta cuenta está bloqueada en este dispositivo." }
        check(puedeLeer(comunidad) && esMiembro(comunidadId, autorId) && resolverIdentidad?.esMio(autorId) != false) {
            "Solo el autor activo puede modificar su publicación."
        }
        val ctx = checkNotNull(context) { "No se pudo abrir el almacenamiento de la comunidad." }
        GestorMuroComunidades.inicializar(ctx)
        val anterior = GestorMuroComunidades.obtenerPublicaciones(comunidadId).firstOrNull { it.id == publicacionId }
            ?: error("La publicación ya no está disponible.")
        val publica = comunidad.tipo.esTipoComunidadAbierta()
        val miIk = ikActiva()
        check(idsCoinciden(anterior.autorId, autorId) && (!publica || anterior.autorId == miIk)) {
            "Esta publicación no se puede modificar con la identidad actual."
        }
        check(!anterior.oficial || (miIk != null && localRepo.puedePublicarGaceta(comunidadId, miIk))) {
            "Solo las personas autorizadas pueden modificar un comunicado de la Gaceta."
        }
        val retirada = texto == null
        val limpio = texto?.trim().orEmpty()
        if (cambioFoto == CambioFotoPublicacion.Conservar && limpio == anterior.texto) return@withContext anterior
        val foto = when (cambioFoto) {
            CambioFotoPublicacion.Quitar -> null
            is CambioFotoPublicacion.Reemplazar -> cambioFoto.bytes.also {
                require(it.isNotEmpty()) { "La foto está vacía." }
            }
            CambioFotoPublicacion.Conservar -> anterior.imagenUri?.let {
                AlmacenMediaPerfil.leerImagenLocal(it, MiniaturaPublicacionMuro.MAX_BYTES_FOTO)
                    ?: error("No se pudo leer la foto guardada.")
            } ?: anterior.miniaturaFirmada?.let {
                MiniaturaPublicacionMuro.decodificar(it) ?: error("No se pudo leer la miniatura guardada.")
            }
        }
        require(retirada || limpio.isNotEmpty() || foto != null) { "Escribe algo antes de guardar." }
        check(anterior.revision < Long.MAX_VALUE) { "No se puede crear otra revisión." }
        val sync = checkNotNull(syncManagerProveedor?.invoke()) { "No se pudo preparar la réplica del cambio." }
        val borrador = if (retirada) anterior.copy(autor = "", miniaturaFirmada = null, retirada = true) else anterior
        val preparada = sync.prepararPublicacionNueva(
            comunidadId, publica, borrador.copy(texto = limpio, revision = anterior.revision + 1), foto,
            anunciarFotoLan = cambioFoto is CambioFotoPublicacion.Reemplazar ||
                anterior.fotoLanLocal || anterior.fotoLan == null && anterior.imagenUri != null
        )
        val fotoNueva = (cambioFoto as? CambioFotoPublicacion.Reemplazar)?.let {
            checkNotNull(almacenMedia) { "No se pudo abrir el almacenamiento de fotos." }.guardarFotoMural(it.bytes)
        }
        val rutaLocal = if (cambioFoto == CambioFotoPublicacion.Conservar) anterior.imagenUri else fotoNueva
        val local = preparada.copy(
            imagenUri = rutaLocal, pendiente = true, fotoLanLocal = rutaLocal != null && preparada.fotoLan != null
        )
        try {
            val esperada = anterior.takeIf { cambioFoto == CambioFotoPublicacion.Conservar }
            check(GestorMuroComunidades.guardarPublicacion(comunidadId, local, confirmarEscritura = true, versionEsperada = esperada)) {
                "La publicación cambió mientras se editaba."
            }
        } catch (e: Exception) {
            fotoNueva?.let { almacenMedia?.borrarFotoMural(it) }
            throw e
        }
        sync.emitirPublicacion(comunidadId, preparada)
        local.copy(likes = anterior.likes, likedPorMi = anterior.likedPorMi)
    }

    override suspend fun listarPublicacionesMuro(comunidadId: String): List<PublicacionMuro> {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            if (!puedeLeer(local)) return emptyList()
            context?.let { ctx ->
                GestorMuroComunidades.inicializar(ctx)
                val lista = GestorMuroComunidades.obtenerPublicaciones(comunidadId)
                if (lista.isNotEmpty()) return lista.filterNot { bloqueado(it.autorId) }
            }
            return emptyList()
        }
        return runCatching {
            remoteRepo?.let { withTimeoutOrNull(1000.milliseconds) { it.listarPublicacionesMuro(comunidadId) } }
        }.getOrNull()?.filterNot { bloqueado(it.autorId) } ?: emptyList()
    }

    override fun observarPublicacionesMuro(comunidadId: String): Flow<List<PublicacionMuro>> {
        val ctx = context ?: return flow { emit(listarPublicacionesMuro(comunidadId)) }
        GestorMuroComunidades.inicializar(ctx)
        return combine(
            GestorMuroComunidades.observarCambios(comunidadId),
            localRepo.observeCommunity(comunidadId),
            localRepo.observeMembers(comunidadId)
        ) { _, _, _ -> listarPublicacionesMuro(comunidadId) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)
    }

    override suspend fun toggleLikePublicacion(comunidadId: String, publicacionId: String, usuarioId: String): PublicacionMuro? {
        val local = localRepo.getCommunity(comunidadId)
        if (local != null) {
            if (bloqueado(usuarioId) || !puedeLeer(local) || resolverIdentidad?.esMio(usuarioId) == false) return null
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
    ): ArchivoComunidad = withContext(Dispatchers.IO) {
        check(!bloqueado(autorId)) { "Esta cuenta está bloqueada en este dispositivo." }
        check(puedeLeerContenido(comunidadId) && esMiembro(comunidadId, autorId) &&
            resolverIdentidad?.esMio(autorId) != false
        ) { "Solo los miembros activos pueden subir archivos." }
        require(comunidadId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Identificador de comunidad inválido." }
        val ctx = checkNotNull(context) { "No se pudo abrir el almacenamiento de archivos." }
        require(bytes.size in 1..ArchivoComunidad.MAX_BYTES) { "El archivo está vacío o supera el límite de 54 MB." }
        val fileId = UUID.randomUUID().toString()
        val base = java.io.File(ctx.filesDir.canonicalFile, "media/comunidades")
        val dir = java.io.File(base, comunidadId)
        check(dir.canonicalFile == dir.absoluteFile && (dir.isDirectory || dir.mkdirs() || dir.isDirectory)) {
            "No se pudo crear el directorio de archivos."
        }
        val sufijo = if (almacenArchivos != null) ArchivoComunidad.SUFIJO_CIFRADO_LOCAL else ""
        val destino = java.io.File(dir, "$fileId.dat$sufijo")
        val archivo = DescriptorArchivoComunitario(identityManager).firmar(ArchivoComunidad(
            id = fileId,
            comunidadId = comunidadId,
            nombre = nombreArchivo.substringAfterLast('/').substringAfterLast('\\').filterNot(Char::isISOControl)
                .trim().take(240).ifBlank { "Archivo" },
            url = destino.absolutePath,
            tipoMime = tipoMime.filterNot(Char::isISOControl).take(120),
            tamanoBytes = bytes.size.toLong(),
            autorNombre = autorNombre.filterNot(Char::isISOControl).take(120)
        ), bytes)
        val temporal = almacenArchivos?.preparar(destino, bytes.inputStream(), archivo.tamanoBytes, checkNotNull(archivo.descriptor).sha256)
            ?: java.io.File.createTempFile("carga-", ".tmp", dir)
        try {
            if (almacenArchivos == null) {
                java.io.FileOutputStream(temporal).use { salida ->
                    salida.write(bytes)
                    salida.fd.sync()
                }
            }
            java.nio.file.Files.move(temporal.toPath(), destino.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            try {
                GestorMuroComunidades.inicializar(ctx)
                GestorMuroComunidades.guardarArchivo(comunidadId, archivo, confirmarEscritura = true)
            } catch (e: Exception) {
                destino.delete()
                throw e
            }
            archivo
        } finally {
            temporal.delete()
        }
    }

    override suspend fun listarArchivosComunidad(comunidadId: String): List<ArchivoComunidad> {
        if (!puedeLeerContenido(comunidadId)) return emptyList()
        context?.let { ctx ->
            GestorMuroComunidades.inicializar(ctx)
            val archivos = GestorMuroComunidades.obtenerArchivos(comunidadId)
                .filterNot { bloqueado(it.descriptor?.autorIk) }
            if (archivos.isNotEmpty()) return archivos
        }
        return emptyList()
    }

    override suspend fun prepararArchivoParaAbrir(comunidadId: String, archivoId: String): ArchivoComunidad? =
        withContext(Dispatchers.IO) {
            val cuenta = resolverIdentidad?.miUsuarioId()
            val archivo = listarArchivosComunidad(comunidadId).firstOrNull { it.id == archivoId } ?: return@withContext null
            val almacen = almacenArchivos ?: return@withContext archivo
            val origen = almacen.rutaLocal(archivo) ?: return@withContext null
            val sufijo = ArchivoComunidad.SUFIJO_CIFRADO_LOCAL
            val descriptor = archivo.descriptor ?: return@withContext archivo
            if (origen.name.endsWith(sufijo) || !DescriptorArchivoComunitario(identityManager).verificar(archivo)) {
                return@withContext archivo
            }
            val destino = java.io.File(origen.parentFile, origen.name + sufijo)
            val migrado = archivo.copy(url = destino.absolutePath)
            try {
                val temporal = origen.inputStream().use { almacen.preparar(destino, it, archivo.tamanoBytes, descriptor.sha256) }
                try {
                    if (resolverIdentidad?.miUsuarioId() != cuenta || !puedeLeerContenido(comunidadId)) return@withContext null
                    synchronized(GestorMuroComunidades) {
                        val vigente = GestorMuroComunidades.obtenerArchivos(comunidadId).firstOrNull { it.id == archivoId }
                        if (vigente != archivo) return@withContext vigente
                        java.nio.file.Files.move(
                            temporal.toPath(), destino.toPath(),
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING
                        )
                        GestorMuroComunidades.guardarArchivo(comunidadId, migrado, confirmarEscritura = true)
                        if (GestorMuroComunidades.obtenerArchivos(comunidadId).any { it == migrado }) {
                            origen.delete()
                            return@withContext migrado
                        }
                    }
                } finally {
                    temporal.delete()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("RepositorioComunidades", "No se pudo migrar el archivo legado (${e.javaClass.simpleName})")
            }
            if (resolverIdentidad?.miUsuarioId() == cuenta) listarArchivosComunidad(comunidadId).firstOrNull { it.id == archivoId }
            else null
        }

    override fun observarArchivosComunidad(comunidadId: String): Flow<List<ArchivoComunidad>> {
        val ctx = context ?: return flow { emit(emptyList()) }
        GestorMuroComunidades.inicializar(ctx)
        return combine(
            GestorMuroComunidades.observarCambiosArchivos(comunidadId),
            localRepo.observeCommunity(comunidadId),
            localRepo.observeMembers(comunidadId),
            cambiosCuenta
        ) { _, _, _, _ -> listarArchivosComunidad(comunidadId) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)
    }

    override fun solicitarArchivosLan(comunidadId: String, destinoPeerId: String) {
        gestorArchivosLanProveedor?.invoke()?.solicitarListaArchivos(comunidadId, destinoPeerId)
    }

    override fun descargarArchivoLan(comunidadId: String, archivoId: String, destinoPeerId: String) {
        gestorArchivosLanProveedor?.invoke()?.descargarArchivo(comunidadId, archivoId, destinoPeerId)
    }

    override fun solicitarArchivosLan(comunidadId: String) {
        gestorArchivosLanProveedor?.invoke()?.solicitarInventarios(comunidadId)
    }

    override fun descargarArchivoLan(comunidadId: String, archivoId: String) {
        gestorArchivosLanProveedor?.invoke()?.descargarArchivo(comunidadId, archivoId)
    }

    override fun observarProgresoArchivosLan(comunidadId: String) =
        gestorArchivosLanProveedor?.invoke()?.observarProgreso(comunidadId) ?: flowOf(emptyMap())

    // ─── Bandeja de aprobación ───

    override suspend fun listarSolicitudesPendientes(comunidadId: String): List<String> {
        if (!featureFlagP2p) return emptyList()
        val comunidad = localRepo.getCommunity(comunidadId) ?: return emptyList()
        val ik = ikActiva() ?: return emptyList()
        if (!puedeLeer(comunidad, verInvitacion = true)) return emptyList()
        val rol = localRepo.getLedger(comunidadId).getState().members[ik]?.role
        return if (rol != null && CommunityAuthority.hasPermission(rol, CommunityAuthority.Permission.APPROVE_JOIN)) {
            localRepo.getPendingRequests(comunidadId).map { it.authorIkHex }.filterNot(::bloqueado)
        } else listOf(ik).filter { localRepo.memberStatus(comunidadId, it) == "REQUESTED" }
    }

    /** Elimina datos locales de miembros/solicitudes que coincidan con un bloqueo. */
    suspend fun purgarDatosDeUsuario(esMismoUsuario: (String) -> Boolean): Int {
        var cambios = 0
        for (entidad in runCatching { localRepo.getAllCommunities() }.getOrDefault(emptyList())) {
            val comunidadId = entidad.communityIdHex
            val miembros = runCatching { localRepo.getActiveMembers(comunidadId) }.getOrDefault(emptyList()) +
                runCatching { localRepo.getPendingRequests(comunidadId) }.getOrDefault(emptyList())
            for (miembro in miembros) {
                val coincide = esMismoUsuario(miembro.authorIkHex) ||
                    (resolverIdentidad?.usuarioDe(miembro.authorIkHex)?.let(esMismoUsuario) == true)
                if (coincide) {
                    runCatching { localRepo.removeLocalMember(comunidadId, miembro.authorIkHex) }
                    cambios++
                }
            }
        }
        return cambios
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
            val communityIdBytes = comunidadId.hexToByteArray()
            val epochIdBytes = local.currentEpochIdHex.hexToByteArray()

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
            syncManagerProveedor?.invoke()?.emitirResumenInventario(comunidadId.hexToByteArray())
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
}

