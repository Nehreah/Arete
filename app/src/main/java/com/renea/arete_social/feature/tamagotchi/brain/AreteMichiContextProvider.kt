package com.renea.arete_social.feature.tamagotchi.brain

import com.renea.arete_social.ContenedorApp
import com.renea.arete_social.domain.model.VisibilidadEvento
import com.renea.arete_social.domain.model.Visibilidad
import com.renea.arete_social.domain.model.OrigenVisibilidad
import com.renea.arete_social.feature.auth.GestorSesionLocal
import com.renea.arete_social.feature.comunidades.ComunidadesUiState
import com.renea.arete_social.feature.mapa.MapaUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Consume únicamente las vistas y repositorios que ya usa Areté; no solicita descubrimientos. */
class AreteMichiContextProvider(private val app: ContenedorApp, private val map: () -> MapaUiState,
    private val communities: () -> ComunidadesUiState) : MichiContextProvider {
    /** Temporary selector only. No remote pet identity is derived from a public profile. */
    internal suspend fun exchangeCandidates(ownerId: String): List<MichiContextFact> = withContext(Dispatchers.IO) {
        val router = app.messageRouter as? com.renea.arete_social.data.mesh.MessageRouterMesh ?: return@withContext emptyList()
        if (GestorSesionLocal.obtenerUltimoUsuario() != ownerId || GestorSesionLocal.obtenerUltimaVisibilidad() == Visibilidad.INVISIBLE) return@withContext emptyList()
        val snapshot = read(ownerId, setOf(MichiContextKind.FRIEND)) ?: return@withContext emptyList()
        val eligible = MichiAccessPolicy.visible(snapshot, ownerId, setOf(MichiContextKind.FRIEND), System.currentTimeMillis())
        val currentFriends = app.modulo.amistades.obtenerTodas(ownerId).amigosIds
        val blocked = app.modulo.moderacion.obtenerUsuariosBloqueados()
        if (GestorSesionLocal.obtenerUltimoUsuario() != ownerId || GestorSesionLocal.obtenerUltimaVisibilidad() == Visibilidad.INVISIBLE) return@withContext emptyList()
        eligible.filter { f -> f.sourceId in currentFriends && blocked.none { app.resolverIdentidad.mismoUsuario(it, f.sourceId) } &&
            MichiAccessPolicy.eligible(f, System.currentTimeMillis()) && router.michiPeerReady(ownerId, f.sourceId) }
    }

    /** Experimental foreground-only exchange. No background listener or persisted consent. */
    internal fun openExchange(repository: com.renea.arete_social.feature.tamagotchi.data.PetRepositoryLocal,
        local: MichiPeer, candidate: MichiContextFact, initiator: Boolean, consent: MichiForegroundConsent
    ): com.renea.arete_social.feature.tamagotchi.data.MichiIdentifiedExchange? {
        if (!com.renea.arete_social.BuildConfig.DEBUG || candidate.kind != MichiContextKind.FRIEND ||
            !MichiAccessPolicy.eligible(candidate, System.currentTimeMillis())) return null
        val router = app.messageRouter as? com.renea.arete_social.data.mesh.MessageRouterMesh ?: return null
        val remote = candidate.sourceId
        fun permitted(): Boolean {
            if (!consent.live() || GestorSesionLocal.obtenerUltimoUsuario() != local.owner ||
                GestorSesionLocal.obtenerUltimaVisibilidad() == Visibilidad.INVISIBLE ||
                !com.renea.arete_social.feature.auth.GestorAmistades.amistadMichiActual(local.owner, remote)) return false
            val blocks = app.bloqueosMichiActuales() ?: return false
            if (blocks.any { app.resolverIdentidad.mismoUsuario(it, remote) }) return false
            val profile = app.cachePerfil.recibido(remote) ?: return false
            return !profile.privado && app.resolverIdentidad.mismoUsuario(profile.usuarioId, remote) &&
                MichiAccessPolicy.fresh(profile.actualizadoEn, System.currentTimeMillis(), MichiAccessPolicy.PROFILE_MS) &&
                router.michiPeerReady(local.owner, remote)
        }
        return com.renea.arete_social.feature.tamagotchi.data.MichiIdentifiedExchange.open(
            router, repository, local, remote, initiator, ::permitted)
    }

    override suspend fun read(ownerId: String, kinds: Set<MichiContextKind>): MichiContextSnapshot? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(4_000L) {
            if (ownerId.isBlank() || GestorSesionLocal.obtenerUltimoUsuario() != ownerId || kinds.isEmpty()) return@withTimeoutOrNull null
            val now = System.currentTimeMillis()
            val blocked = app.modulo.moderacion.obtenerUsuariosBloqueados()
            val resolver = app.resolverIdentidad
            fun same(a: String, b: String) = resolver.mismoUsuario(a, b)
            fun denied(id: String) = id.isBlank() || blocked.any { same(it, id) }
            val facts = mutableListOf<MichiContextFact>()
            val ownEvents = mutableSetOf<String>()
            fun add(kind: MichiContextKind, id: String, title: String, expires: Long = now + MichiAccessPolicy.VIEW_MS,
                    observed: Long = now, eventAt: Long? = null, detail: String? = null) {
                val f = MichiContextFact(kind, id, title, observed, minOf(expires, now + MichiAccessPolicy.VIEW_MS, eventAt ?: Long.MAX_VALUE),
                    public = true, authorized = true, eventAt = eventAt, detail = detail)
                if (MichiAccessPolicy.eligible(f, now)) facts.add(f)
            }
            if (MichiContextKind.FRIEND in kinds || MichiContextKind.PET in kinds) {
                val friends = app.modulo.amistades.obtenerTodas(ownerId).amigosIds
                val seen = mutableListOf<String>()
                for (id in friends.sorted().take(60)) {
                    if (denied(id) || same(id, ownerId) || seen.any { same(it, id) }) continue
                    val profile = app.cachePerfil.recibido(id) ?: continue
                    if (!same(profile.usuarioId, id) || profile.privado || !MichiAccessPolicy.fresh(profile.actualizadoEn, now, MichiAccessPolicy.PROFILE_MS)) continue
                    val user = app.repositorioUsuarios.obtenerPorId(id) ?: continue
                    if (!same(user.id, id) || denied(user.id) || user.perfilPrivado || user.estadoVisibilidad == Visibilidad.INVISIBLE) continue
                    seen.add(id)
                    val expires = profile.actualizadoEn + MichiAccessPolicy.PROFILE_MS
                    if (MichiContextKind.FRIEND in kinds) add(MichiContextKind.FRIEND, id, profile.nombre, expires, profile.actualizadoEn)
                    // Solo estado publicado con vencimiento explícito. No consultar mascota privada, GPS ni visitas.
                    val status = user.estadoMichi?.takeIf { it.isNotBlank() }
                    val until = user.estadoMichiHasta ?: 0L
                    if (MichiContextKind.PET in kinds && status != null && until > now)
                        add(MichiContextKind.PET, id, "Michi de ${profile.nombre}", minOf(expires, until), profile.actualizadoEn, detail = status)
                }
            }
            if (MichiContextKind.EVENT in kinds) {
                val visible = map() as? MapaUiState.Listo
                val mine = app.repositorioEventos.listarMisEventos(ownerId).map { it.id }.toSet()
                val candidates = (visible?.eventosCercanos.orEmpty().map { it.id } + mine).distinct().take(80)
                for (id in candidates) {
                    val raw = app.localDatabase.eventDao().getEvent(id) ?: continue
                    if (raw.isCancelled || raw.privacy !in setOf("PUBLIC", "PUBLICO")) continue
                    val e = app.repositorioEventos.obtenerPorId(id) ?: continue
                    if (e.visibilidad != VisibilidadEvento.PUBLICO || denied(e.creadorId) || e.fecha <= now) continue
                    val current = map() as? MapaUiState.Listo
                    val access = current?.visibilidad?.get("EVENTO:$id")
                    val expiresAt = access?.venceEn
                    val onMap = current?.eventosCercanos?.any { it.id == id && it.visibilidad == VisibilidadEvento.PUBLICO } == true &&
                        access != null && (expiresAt == null || expiresAt > now) &&
                        (access.origen != OrigenVisibilidad.SUPER || current?.modoSuperActivo == true)
                    val isMine = id in mine && (same(e.creadorId, ownerId) || e.participantesIds.any { same(it, ownerId) })
                    if (isMine) ownEvents.add(id)
                    if (onMap || isMine) add(MichiContextKind.EVENT, id, e.nombre, if (isMine) now + MichiAccessPolicy.VIEW_MS else expiresAt ?: now + MichiAccessPolicy.VIEW_MS, eventAt = e.fecha)
                }
            }
            if (MichiContextKind.COMMUNITY in kinds) {
                for (c in (communities() as? ComunidadesUiState.Listo)?.comunidades.orEmpty().take(60)) {
                    val actual = app.repositorioComunidades.obtenerComunidad(c.id) ?: continue
                    if (actual.tipo != "ABIERTA" || denied(actual.liderId) || !app.repositorioComunidades.esMiembro(c.id, ownerId)) continue
                    add(MichiContextKind.COMMUNITY, actual.id, actual.nombre)
                }
            }
            if (MichiContextKind.PLACE in kinds) {
                for (l in (map() as? MapaUiState.Listo)?.lugaresCercanos.orEmpty().take(60)) {
                    val actual = app.modulo.lugares.obtenerPorId(l.id) ?: continue
                    val current = map() as? MapaUiState.Listo ?: continue
                    val access = current.visibilidad["LUGAR:${l.id}"] ?: continue
                    val expiresAt = access.venceEn
                    if (current.lugaresCercanos.none { it.id == l.id } || (expiresAt != null && expiresAt <= now) ||
                        (access.origen == OrigenVisibilidad.SUPER && !current.modoSuperActivo)) continue
                    add(MichiContextKind.PLACE, actual.id, actual.nombre, expiresAt ?: now + MichiAccessPolicy.VIEW_MS)
                }
            }
            // Recheck session and locally known blocks/relationships after suspend reads.
            if (GestorSesionLocal.obtenerUltimoUsuario() != ownerId) return@withTimeoutOrNull null
            val finalBlocked = app.modulo.moderacion.obtenerUsuariosBloqueados()
            if (finalBlocked != blocked) return@withTimeoutOrNull null
            if (MichiContextKind.FRIEND in kinds || MichiContextKind.PET in kinds) {
                val currentFriends = app.modulo.amistades.obtenerTodas(ownerId).amigosIds
                facts.removeAll { f -> (f.kind == MichiContextKind.FRIEND || f.kind == MichiContextKind.PET) &&
                    (currentFriends.none { same(it, f.sourceId) } || app.cachePerfil.recibido(f.sourceId)?.privado != false) }
            }
            val end = System.currentTimeMillis()
            val finalMap = map() as? MapaUiState.Listo
            facts.removeAll { f ->
                if (f.kind == MichiContextKind.EVENT && f.sourceId !in ownEvents) {
                    val access = finalMap?.visibilidad?.get("EVENTO:${f.sourceId}")
                    val expiresAt = access?.venceEn
                    finalMap?.eventosCercanos?.none { it.id == f.sourceId && it.visibilidad == VisibilidadEvento.PUBLICO } != false || access == null ||
                        (expiresAt != null && expiresAt <= end) ||
                        (access.origen == OrigenVisibilidad.SUPER && finalMap?.modoSuperActivo != true)
                } else if (f.kind != MichiContextKind.PLACE) false else {
                    val access = finalMap?.visibilidad?.get("LUGAR:${f.sourceId}")
                    val expiresAt = access?.venceEn
                    finalMap?.lugaresCercanos?.none { it.id == f.sourceId } != false || access == null ||
                        (expiresAt != null && expiresAt <= end) ||
                        (access.origen == OrigenVisibilidad.SUPER && finalMap?.modoSuperActivo != true)
                }
            }
            MichiContextSnapshot(ownerId, now, facts.filter { MichiAccessPolicy.eligible(it, end) })
        }
    }
}
