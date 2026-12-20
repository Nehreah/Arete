package com.renea.arete_social.data.mesh

import com.renea.arete_social.data.community.CommunityMemberState
import com.renea.arete_social.data.community.CommunityRepositoryLocal
import com.renea.arete_social.data.community.EpochKeyManager
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.remote.BuzonCiegoCripto
import com.renea.arete_social.domain.model.esTipoComunidadAbierta
import com.renea.arete_social.domain.model.esVisibilidadEventoPublica
import com.renea.arete_social.domain.repository.ResolverIdentidad
import com.renea.arete_social.domain.util.toHex
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/** Autoriza y resuelve la audiencia de los chats ligados a comunidades y eventos locales. */
internal class AccesoChatsRestringidos(
    private val database: () -> AppLocalDatabase,
    private val comunidades: () -> CommunityRepositoryLocal,
    private val eventos: () -> GestorEventosBle,
    private val esMiembro: suspend (String, String) -> Boolean,
    private val identidad: ResolverIdentidad,
    private val clavesEpoca: EpochKeyManager,
    private val cuenta: StateFlow<String?>,
    private val amigos: StateFlow<Set<String>>
) {
    // Los chats de comunidad y evento usan el SHA-256 de la entidad como ID.
    private fun idRegional(chatId: String): String? =
        chatId.takeIf { it.length == 64 && it.all { char -> char in "0123456789abcdefABCDEF" } }?.lowercase()

    suspend fun esRestringido(chatId: String): Boolean {
        val id = idRegional(chatId) ?: return false
        val db = database()
        val comunidad = db.communityDao().getCommunity(id)
        if (comunidad != null) return comunidad.isDissolved || !comunidad.tipo.esTipoComunidadAbierta()
        val evento = db.eventDao().getEvent(id) ?: return false
        return evento.isCancelled || !evento.privacy.esVisibilidadEventoPublica()
    }

    suspend fun permite(chatId: String, usuarioId: String): Boolean {
        val id = idRegional(chatId) ?: return true
        val db = database()
        val comunidad = db.communityDao().getCommunity(id)
        if (comunidad != null) {
            if (comunidad.isDissolved || !esMiembro(id, usuarioId)) return false
            if (!comunidad.tipo.esTipoComunidadAbierta() && identidad.esMio(usuarioId)) {
                return comunidades().getCurrentEpochKeyPair(id) != null
            }
            return true
        }
        val evento = db.eventDao().getEvent(id) ?: return false
        if (evento.isCancelled) return false
        val gestor = eventos()
        if (gestor.fueExpulsado(id, usuarioId)) return false
        return when (evento.privacy.trim().uppercase()) {
            "COMMUNITY", "COMUNIDAD" -> evento.communityIdHex?.let { esMiembro(it, usuarioId) } == true
            "FRIENDS", "AMIGOS" -> gestor.esOrganizador(evento, usuarioId) ||
                (identidad.esMio(usuarioId) && gestor.esOrganizadorLocal(evento)) ||
                db.eventParticipantDao().getParticipants(evento.id).any {
                    identidad.mismoUsuario(it.usuarioId, usuarioId)
                } || gestor.puedeAcceder(evento, usuarioId)
            else -> evento.privacy.esVisibilidadEventoPublica()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observarCambios(chatId: String): Flow<Unit> {
        val sesion = cuenta.map { Unit }
        val id = idRegional(chatId) ?: return sesion
        val db = database()
        val cambiosEvento = db.eventDao().observeEvent(id).flatMapLatest { evento ->
            val comunidad = evento?.communityIdHex
            if (comunidad == null) flowOf(Unit)
            else db.communityDao().observeMembers(comunidad).map { Unit }
        }
        return merge(sesion, cambiosEvento,
            db.communityDao().observeCommunity(id).map { Unit },
            db.communityDao().observeMembers(id).map { Unit },
            db.eventParticipantDao().observeParticipants(id).map { Unit },
            amigos.map { Unit }
        )
    }

    suspend fun audiencia(chatId: String): List<String> {
        val id = idRegional(chatId) ?: return emptyList()
        val db = database()
        val comunidad = db.communityDao().getCommunity(id)
        if (comunidad != null) {
            if (comunidad.isDissolved) return emptyList()
            val ledgerMembers = runCatching {
                comunidades().getLedger(id).getState().members.values
                    .filter { it.status == CommunityMemberState.MemberStatus.ACTIVE }
                    .map { it.authorIk.toHex() }
            }.getOrDefault(emptyList())
            val roomMembers = db.communityDao().getActiveMembers(id).map { it.authorIkHex }
            return (ledgerMembers + roomMembers)
                .distinct()
                .map { identidad.usuarioDe(it) ?: it }
                .filter { it.isNotBlank() && !identidad.esMio(it) }
                .distinct()
        }
        val evento = db.eventDao().getEvent(id) ?: return emptyList()
        if (evento.isCancelled) return emptyList()
        val participantes = db.eventParticipantDao().getParticipants(evento.id)
            .map { identidad.usuarioDe(it.usuarioId) ?: it.usuarioId }
        val organizador = identidad.usuarioDe(evento.organizerIkHex) ?: evento.organizerIkHex
        val extra = when (evento.privacy.trim().uppercase()) {
            "COMMUNITY", "COMUNIDAD" -> evento.communityIdHex?.let { cid ->
                db.communityDao().getActiveMembers(cid)
                    .map { identidad.usuarioDe(it.authorIkHex) ?: it.authorIkHex }
            }.orEmpty()
            "FRIENDS", "AMIGOS" -> if (eventos().esOrganizadorLocal(evento)) amigos.value.toList() else emptyList()
            else -> emptyList()
        }
        return (listOf(organizador) + participantes + extra)
            .filter { it.isNotBlank() && !identidad.esMio(it) }
            .distinct()
    }

    suspend fun requiereClaveDeEpoca(chatId: String): Boolean {
        val id = idRegional(chatId) ?: return false
        val comunidad = database().communityDao().getCommunity(id) ?: return false
        return !comunidad.tipo.esTipoComunidadAbierta()
    }

    suspend fun cifrar(chatId: String, contexto: String, datos: ByteArray): ByteArray? {
        val id = chatId.lowercase()
        if (comunidades().getCurrentEpochKeyPair(id) == null) return null
        return BuzonCiegoCripto.envolverSobreV2Comunidad(datos, id, contexto, clavesEpoca)
    }

    suspend fun descifrar(chatId: String, contexto: String, datos: ByteArray): ByteArray? {
        val id = chatId.lowercase()
        comunidades().getCurrentEpochKeyPair(id)
        val res = BuzonCiegoCripto.desenvolverSobreV2(datos, contexto, emptyList(), listOf(id), epochKeyManager = clavesEpoca)
        return (res as? BuzonCiegoCripto.ResultadoDesenvolverSobre.Ok)?.payloadBytes
    }
}
