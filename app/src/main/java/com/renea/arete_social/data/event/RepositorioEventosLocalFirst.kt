package com.renea.arete_social.data.event

import androidx.room.withTransaction
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.local.room.entity.EventEntity
import com.renea.arete_social.data.local.room.entity.EventParticipantEntity
import com.renea.arete_social.data.local.room.entity.EventRsvpEntity
import com.renea.arete_social.data.local.room.entity.SavedEventEntity
import com.renea.arete_social.domain.model.EstadoSolicitudAsistencia
import com.renea.arete_social.domain.model.Evento
import com.renea.arete_social.domain.model.ParticipanteEvento
import com.renea.arete_social.domain.model.Ubicacion
import com.renea.arete_social.domain.model.VisibilidadEvento
import com.renea.arete_social.domain.model.ZonaRegional
import com.renea.arete_social.domain.model.RegionesPredeterminadas
import com.renea.arete_social.domain.model.coordenadasValidas
import com.renea.arete_social.domain.model.esVisibilidadEventoPublica
import com.renea.arete_social.domain.repository.RepositorioEventos
import com.renea.arete_social.domain.repository.RepositorioUsuarios
import com.renea.arete_social.domain.repository.ResolverIdentidad
import com.renea.arete_social.domain.util.SelectorRegional
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Implementación Local-First de [RepositorioEventos] (Fase 6 y corrección de auditoría).
 * Combina la persistencia soberana en SQLite/Room con el gestor BLE de eventos,
 * soporte de fotos, roles locales y resolución de identidad.
 */
class RepositorioEventosLocalFirst(
    private val localRepo: EventRepositoryLocal,
    private val database: AppLocalDatabase,
    private val remoteRepo: RepositorioEventos? = null,
    private val gestorEventosBleProveedor: (() -> com.renea.arete_social.data.mesh.GestorEventosBle?)? = null,
    private val resolverIdentidad: ResolverIdentidad? = null,
    private val almacenMedia: AlmacenMediaPerfil? = null,
    private val repositorioUsuarios: RepositorioUsuarios? = null,
    private val miUsuarioId: (() -> String?)? = null,
    private val puedeVerEvento: suspend (EventEntity, String) -> Boolean = { _, _ -> true },
    private val esUsuarioBloqueado: (String) -> Boolean = { false }
) : RepositorioEventos {

    private fun bloqueado(usuarioId: String?): Boolean {
        if (usuarioId.isNullOrBlank()) return false
        if (runCatching { esUsuarioBloqueado(usuarioId) }.getOrDefault(false)) return true
        val resuelto = runCatching { resolverIdentidad?.usuarioDe(usuarioId) }.getOrNull()
        return resuelto != null && resuelto != usuarioId &&
            runCatching { esUsuarioBloqueado(resuelto) }.getOrDefault(false)
    }

    private fun eventoBloqueado(entity: EventEntity): Boolean =
        bloqueado(entity.organizerIkHex) || bloqueado(resolverIdentidad?.usuarioDe(entity.organizerIkHex))

    private fun participantesVisibles(participantes: List<EventParticipantEntity>): List<EventParticipantEntity> =
        participantes.filterNot { bloqueado(it.usuarioId) || bloqueado(resolverIdentidad?.usuarioDe(it.usuarioId)) }

    private val eventDao = database.eventDao()
    private val participantDao = database.eventParticipantDao()
    private val rsvpDao get() = database.eventRsvpDao()
    private val savedEventDao get() = database.savedEventDao()

    // Señal reactiva: se emite cada vez que un evento cambia localmente (crea/actualiza/elimina),
    // incluidos los que llegan vía mesh P2P. MapaViewModel y ComunidadDetalleViewModel se suscriben
    // para refrescar la lista sin necesitar un cambio de posición GPS.
    private val _eventosActualizados = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    override val eventosActualizados: Flow<Unit> = _eventosActualizados.asSharedFlow()

    override fun notificarActualizado() {
        _eventosActualizados.tryEmit(Unit)
    }

    override suspend fun crear(
        nombre: String,
        descripcion: String,
        fecha: Long,
        lugarId: String?,
        creadorId: String,
        comunidadId: String?,
        ubicacion: Ubicacion?,
        visibilidad: VisibilidadEvento,
        fotoUrl: String?
    ): Evento {
        require(!bloqueado(creadorId)) { "Esta cuenta está bloqueada en este dispositivo." }
        require(ubicacion == null || coordenadasValidas(ubicacion.latitud, ubicacion.longitud)) { "La ubicación no es válida." }
        val visibilidadStr = VisibilidadEvento.efectiva(comunidadId, visibilidad).name
        val localEvent = localRepo.createEvent(
            title = nombre,
            description = descripcion,
            dateTimeMs = fecha,
            latitude = ubicacion?.latitud,
            longitude = ubicacion?.longitud,
            locationName = "",
            privacy = visibilidadStr,
            communityIdHex = comunidadId,
            fotoUrl = fotoUrl,
            creadorId = creadorId
        )

        val eventoLocal = localToDomain(localEvent, creadorId, fotoUrl)

        // Intento remoto secundario en segundo plano si está disponible
        remoteRepo?.let { remote ->
            runCatching {
                withTimeoutOrNull(2000L) {
                    remote.crear(nombre, descripcion, fecha, lugarId, creadorId, comunidadId, ubicacion, visibilidad, fotoUrl)
                }
            }
        }

        // Anunciar evento al mesh
        runCatching {
            gestorEventosBleProveedor?.invoke()?.emitirResumenEventos()
        }

        // Señal reactiva para MapaViewModel y ComunidadDetalleViewModel
        notificarActualizado()

        return eventoLocal
    }

    override suspend fun obtenerPorId(id: String): Evento? {
        val local = eventDao.getEvent(id)
        if (local != null) return local.takeIf { esVisible(it) && !eventoBloqueado(it) }?.let { entityToDomain(it) }
        return remoteRepo?.let { remote ->
            runCatching { withTimeoutOrNull(1500L) { remote.obtenerPorId(id) } }.getOrNull()
        }?.takeUnless { bloqueado(it.creadorId) }
    }

    override fun observarEvento(id: String): Flow<Evento?> = flow {
        val cuenta = miUsuarioId?.invoke()?.let(::cuentaRsvp)
        val evento = eventDao.observeEvent(id)
        emitAll(if (cuenta == null) {
            evento.map { entity -> entity?.takeIf { esVisible(it) && !eventoBloqueado(it) }?.let { entityToDomain(it, null) } }
        } else {
            evento.combine(rsvpDao.observar(cuenta, id)) { entity, solicitud ->
                val solicitudDeSesion = solicitud.takeIf { miUsuarioId?.invoke()?.let(::cuentaRsvp) == cuenta }
                entity?.takeIf { esVisible(it) && !eventoBloqueado(it) }?.let { entityToDomain(it, solicitudDeSesion) }
            }
        })
    }

    override suspend fun unirse(eventoId: String, usuarioId: String) {
        solicitarAsistencia(eventoId, usuarioId, asistir = true)
    }

    override suspend fun salir(eventoId: String, usuarioId: String) {
        solicitarAsistencia(eventoId, usuarioId, asistir = false)
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000L) { it.salir(eventoId, usuarioId) } } }
    }

    private fun cuentaRsvp(usuario: String): String = resolverIdentidad?.ikDe(usuario) ?: usuario

    private suspend fun solicitarAsistencia(eventoId: String, usuarioId: String, asistir: Boolean) {
        check(!bloqueado(usuarioId)) { "Esta cuenta está bloqueada en este dispositivo." }
        val miId = if (miUsuarioId == null) usuarioId else checkNotNull(miUsuarioId.invoke()) { "No hay una cuenta activa." }
        check(miId == usuarioId || resolverIdentidad?.mismoUsuario(miId, usuarioId) == true) {
            "La solicitud debe pertenecer a la cuenta activa."
        }
        val cuenta = cuentaRsvp(miId)
        val guardada = database.withTransaction {
            val evento = checkNotNull(eventDao.getEvent(eventoId)) { "El evento no existe." }
            check(!evento.isCancelled && !eventoBloqueado(evento) && puedeVerEvento(evento, miId)) { "El evento ya no está disponible para ti." }
            if (evento.organizerIkHex.equals(cuenta, ignoreCase = true) || resolverIdentidad?.esMio(evento.organizerIkHex) == true) {
                check(asistir) { "El organizador puede cancelar el evento." }
                return@withTransaction false
            }
            val anterior = rsvpDao.obtener(cuenta, eventoId)
            val confirmada = participantDao.getParticipants(eventoId).any {
                it.usuarioId == miId || it.usuarioId == cuenta || resolverIdentidad?.mismoUsuario(it.usuarioId, miId) == true
            }
            val seleccionActual = when (estadoRsvp(evento, anterior)) {
                EstadoSolicitudAsistencia.ALTA_PENDIENTE, EstadoSolicitudAsistencia.ALTA_CONFIRMADA -> true
                EstadoSolicitudAsistencia.BAJA_PENDIENTE, EstadoSolicitudAsistencia.BAJA_CONFIRMADA -> false
                else -> confirmada
            }
            if (asistir == seleccionActual) return@withTransaction false
            check(miUsuarioId == null || miUsuarioId.invoke() == miId) { "La sesión cambió durante la solicitud." }
            rsvpDao.guardar(EventRsvpEntity(
                cuentaLocal = cuenta, eventoId = eventoId, solicitudId = UUID.randomUUID().toString(), asistir = asistir,
                revision = maxOf(System.currentTimeMillis(), (anterior?.revision ?: 0L) + 1)
            ))
            true
        }
        if (guardada) {
            notificarActualizado()
            gestorEventosBleProveedor?.invoke()?.reintentarRsvp()
        }
    }

    override suspend fun expulsarParticipante(eventoId: String, usuarioId: String) {
        val id = resolverIdentidad?.ikDe(usuarioId) ?: usuarioId
        val guardado = guardarRevision(eventoId) { evento ->
            check(!evento.isCancelled) { "El evento está cancelado." }
            check(!evento.organizerIkHex.equals(id, ignoreCase = true)) { "El organizador no puede ser expulsado." }
            val ahora = System.currentTimeMillis()
            val participantes = participantDao.getParticipacionesIncluidasBajas(eventoId).filterNot {
                it.usuarioId == id || it.usuarioId == usuarioId || resolverIdentidad?.mismoUsuario(it.usuarioId, id) == true
            } + EventParticipantEntity(eventoId, id, "EXPULSADO", ahora)
            evento.copy(version = evento.version + 1, updatedAtMs = ahora) to participantes
        }
        check(guardado) { "El evento no existe." }
        eventDao.getEvent(eventoId)?.let { evento ->
            val destino = resolverIdentidad?.usuarioDe(id) ?: usuarioId
            gestorEventosBleProveedor?.invoke()?.emitirRevocacion(evento, destino)
        }
        gestorEventosBleProveedor?.invoke()?.emitirResumenEventos()
        notificarActualizado()
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000L) { it.expulsarParticipante(eventoId, usuarioId) } } }
    }

    override suspend fun actualizar(
        id: String,
        nombre: String,
        descripcion: String,
        fecha: Long,
        ubicacion: Ubicacion?,
        visibilidad: VisibilidadEvento,
        fotoUrl: String?
    ) {
        val guardado = guardarRevision(id) { entity ->
            check(!entity.isCancelled) { "El evento está cancelado." }
            require(ubicacion == null || coordenadasValidas(ubicacion.latitud, ubicacion.longitud)) { "La ubicación no es válida." }
            val privacidad = VisibilidadEvento.efectiva(entity.communityIdHex, visibilidad)
            require(privacidad == normalizarVisibilidad(entity.privacy, entity.communityIdHex)) {
                "No se puede cambiar la audiencia de un evento existente."
            }
            val nuevaVersion = entity.version + 1
            val firma = localRepo.firmarEstadoEvento(
                eventId = entity.id,
                organizerIkHex = entity.organizerIkHex,
                version = nuevaVersion,
                isCancelled = entity.isCancelled,
                dateTimeMs = fecha,
                title = nombre
            ) ?: entity.firmaOrganizador
            val updated = entity.copy(
                title = nombre,
                description = descripcion,
                dateTimeMs = fecha,
                latitude = ubicacion?.latitud ?: entity.latitude,
                longitude = ubicacion?.longitud ?: entity.longitude,
                privacy = privacidad.name,
                fotoUrl = if (fotoUrl.isNullOrBlank()) entity.fotoUrl else fotoUrl,
                updatedAtMs = System.currentTimeMillis(),
                version = nuevaVersion,
                firmaOrganizador = firma
            )
            updated to null
        }
        if (guardado) {
            runCatching { gestorEventosBleProveedor?.invoke()?.emitirResumenEventos() }
            notificarActualizado()
            return
        }
        remoteRepo?.actualizar(id, nombre, descripcion, fecha, ubicacion, visibilidad, fotoUrl)
    }

    override suspend fun eliminar(eventoId: String) {
        val guardado = guardarRevision(eventoId) { entity ->
            if (entity.isCancelled) return
            val ahora = System.currentTimeMillis()
            val nuevaVersion = entity.version + 1
            val firma = localRepo.firmarEstadoEvento(
                eventId = entity.id,
                organizerIkHex = entity.organizerIkHex,
                version = nuevaVersion,
                isCancelled = true,
                dateTimeMs = entity.dateTimeMs,
                title = entity.title
            ) ?: entity.firmaOrganizador
            entity.copy(isCancelled = true, version = nuevaVersion, updatedAtMs = ahora, firmaOrganizador = firma) to null
        }
        if (guardado) {
            runCatching { gestorEventosBleProveedor?.invoke()?.emitirResumenEventos() }
            notificarActualizado()
            return
        }
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000L) { it.eliminar(eventoId) } } }
    }

    override suspend fun asignarRol(eventoId: String, usuarioId: String, rol: String) {
        val rolNormalizado = rol.uppercase()
        require(rolNormalizado in setOf("ADMIN", "ASISTENTE")) { "El rol no es válido." }
        require(!bloqueado(usuarioId)) { "Esta cuenta está bloqueada en este dispositivo." }
        val guardado = guardarRevision(eventoId) { evento ->
            check(!evento.isCancelled) { "El evento está cancelado." }
            val participantes = participantDao.getParticipacionesIncluidasBajas(eventoId)
            val participante = checkNotNull(participantes.find {
                it.rol in setOf("ADMIN", "ASISTENTE") &&
                    (it.usuarioId == usuarioId || resolverIdentidad?.mismoUsuario(it.usuarioId, usuarioId) == true)
            }) { "La persona no participa en el evento." }
            if (participante.rol == rolNormalizado) return
            val ahora = System.currentTimeMillis()
            val actualizados = participantes.map { if (it == participante) it.copy(rol = rolNormalizado, updatedAtMs = ahora) else it }
            evento.copy(version = evento.version + 1, updatedAtMs = ahora) to actualizados
        }
        check(guardado) { "El evento no existe." }
        gestorEventosBleProveedor?.invoke()?.emitirResumenEventos()
        notificarActualizado()
        remoteRepo?.let { runCatching { withTimeoutOrNull(1000L) { it.asignarRol(eventoId, usuarioId, rol) } } }
    }

    override suspend fun listarParticipantesConRoles(eventoId: String): List<ParticipanteEvento> {
        val evento = eventDao.getEvent(eventoId) ?: return emptyList()
        if (!esVisible(evento) || eventoBloqueado(evento)) return emptyList()
        val participantesLocales = participantesVisibles(participantDao.getParticipants(eventoId))
        if (participantesLocales.isNotEmpty()) {
            return participantesLocales.map { part ->
                val idResuelto = resolverIdentidad?.usuarioDe(part.usuarioId) ?: part.usuarioId
                val u = runCatching {
                    withTimeoutOrNull(500L) { repositorioUsuarios?.obtenerPorId(idResuelto) ?: repositorioUsuarios?.obtenerPorId(part.usuarioId) }
                }.getOrNull()
                ParticipanteEvento(
                    usuarioId = idResuelto,
                    nombre = u?.nombre?.ifBlank { null } ?: idResuelto.take(8),
                    fotoUrl = u?.foto,
                    rol = part.rol
                )
            }.filterNot { bloqueado(it.usuarioId) }
        }
        val remotos = remoteRepo?.let { runCatching { withTimeoutOrNull(1000L) { it.listarParticipantesConRoles(eventoId) } }.getOrNull() }
        return remotos?.filterNot { bloqueado(it.usuarioId) } ?: emptyList()
    }

    override suspend fun subirPortada(eventoId: String, bytes: ByteArray, extension: String): String {
        val actual = eventDao.getEvent(eventoId)
        if (actual != null) {
            verificarOrganizador(actual)
            check(!actual.isCancelled) { "El evento está cancelado." }
        }
        if (almacenMedia != null && bytes.isNotEmpty()) {
            val guardado = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                require(almacenMedia.esImagenValida(bytes)) { "La portada no es una imagen válida." }
                val limite = com.renea.arete_social.data.mesh.ProtocoloPortadaEvento.MAX_BYTES
                val variante = if (bytes.size <= limite) bytes else {
                    val jpeg = almacenMedia.generarMiniaturaBytes(bytes, 900, 900, 75)
                    if (jpeg.size in 1..limite) jpeg else almacenMedia.generarMiniaturaBytes(bytes, 480, 480, 68)
                }
                require(variante.size in 1..limite) { "No se pudo ajustar la portada para compartirla." }
                almacenMedia.guardarImagen(variante, esAvatar = false,
                    extension = if (variante === bytes) extension.ifBlank { "jpg" } else "jpg")
            }
            val path = guardado.rutaArchivo ?: guardado.rutaMiniatura ?: ""
            if (path.isNotBlank()) {
                val guardadoLocal = guardarRevision(eventoId) { entity ->
                    check(!entity.isCancelled) { "El evento está cancelado." }
                    val nuevaVersion = entity.version + 1
                    val firma = localRepo.firmarEstadoEvento(
                        eventId = entity.id,
                        organizerIkHex = entity.organizerIkHex,
                        version = nuevaVersion,
                        isCancelled = entity.isCancelled,
                        dateTimeMs = entity.dateTimeMs,
                        title = entity.title
                    ) ?: entity.firmaOrganizador
                    entity.copy(
                        fotoUrl = path,
                        fotoHash = guardado.hashSha256,
                        updatedAtMs = System.currentTimeMillis(),
                        version = nuevaVersion,
                        firmaOrganizador = firma
                    ) to null
                }
                if (guardadoLocal) {
                    runCatching { gestorEventosBleProveedor?.invoke()?.emitirResumenEventos() }
                }
                return path
            }
        }
        return remoteRepo?.let { runCatching { withTimeoutOrNull(2000L) { it.subirPortada(eventoId, bytes, extension) } }.getOrNull() } ?: ""
    }

    override suspend fun quitarPortada(eventoId: String) {
        val guardado = guardarRevision(eventoId) { evento ->
            check(!evento.isCancelled) { "El evento está cancelado." }
            val version = evento.version + 1
            val firma = localRepo.firmarEstadoEvento(
                evento.id, evento.organizerIkHex, version, evento.isCancelled, evento.dateTimeMs, evento.title
            ) ?: evento.firmaOrganizador
            evento.copy(fotoUrl = null, fotoHash = null, updatedAtMs = System.currentTimeMillis(),
                version = version, firmaOrganizador = firma) to null
        }
        if (guardado) {
            gestorEventosBleProveedor?.invoke()?.emitirResumenEventos()
            notificarActualizado()
        } else {
            val remoto = checkNotNull(remoteRepo) { "El evento no existe." }
            remoto.quitarPortada(eventoId)
        }
    }

    private suspend inline fun guardarRevision(
        eventoId: String,
        transformar: (EventEntity) -> Pair<EventEntity, List<EventParticipantEntity>?>
    ): Boolean {
        while (true) {
            val actual = eventDao.getEvent(eventoId) ?: return false
            verificarOrganizador(actual)
            val (actualizado, participantes) = transformar(actual)
            if (eventDao.guardarRevision(actualizado, actual.version, participantes)) return true
        }
    }

    override suspend fun eventosCercanos(origen: Ubicacion, radioMetros: Double): List<Evento> {
        val locales = eventDao.getAllEvents()
            .filter { esVisible(it) && !eventoBloqueado(it) && coordenadasValidas(it.latitude, it.longitude) }
            .map { entityToDomain(it) }.filter { ev ->
                distanciaMetros(origen.latitud, origen.longitud, ev.ubicacion.latitud, ev.ubicacion.longitud) <= radioMetros
            }
        val remotos = remoteRepo?.let {
            runCatching { withTimeoutOrNull(1500L) { it.eventosCercanos(origen, radioMetros) } }.getOrNull()
        } ?: emptyList()

        return (locales + remotos.filterNot { bloqueado(it.creadorId) }).distinctBy { it.id }.sortedBy { it.fecha }
    }

    override suspend fun listarPorComunidad(comunidadId: String): List<Evento> {
        val locales = eventDao.getEventsForCommunity(comunidadId).filter { esVisible(it) && !eventoBloqueado(it) }.map { entityToDomain(it) }
        val remotos = remoteRepo?.let {
            runCatching { withTimeoutOrNull(1500L) { it.listarPorComunidad(comunidadId) } }.getOrNull()
        } ?: emptyList()

        return (locales + remotos.filterNot { bloqueado(it.creadorId) }).distinctBy { it.id }
    }

    override suspend fun listarMisEventos(usuarioId: String): List<Evento> {
        if (bloqueado(usuarioId)) return emptyList()
        val idsBusqueda = mutableListOf(usuarioId)
        resolverIdentidad?.let { res ->
            res.ikDe(usuarioId)?.let { idsBusqueda.add(it) }
            res.usuarioDe(usuarioId)?.let { idsBusqueda.add(it) }
            if (res.esMio(usuarioId)) {
                idsBusqueda.add(res.miIkHex())
            }
        }
        val distintos = idsBusqueda.filter { it.isNotBlank() }.distinct()
        val cuenta = miUsuarioId?.invoke()?.takeIf {
            it == usuarioId || resolverIdentidad?.mismoUsuario(it, usuarioId) == true
        }?.let(::cuentaRsvp)
        val solicitados = if (cuenta != null) rsvpDao.eventosConAlta(cuenta) else emptyList()
        val locales = (eventDao.getEventsForOrganizerOrParticipants(distintos, distintos) + solicitados)
            .distinctBy { it.id }
            .filter { esVisible(it) && !eventoBloqueado(it) }.map { entityToDomain(it) }
        val remotos = remoteRepo?.let {
            runCatching { withTimeoutOrNull(1500L) { it.listarMisEventos(usuarioId) } }.getOrNull()
        } ?: emptyList()

        return (locales + remotos.filterNot { bloqueado(it.creadorId) }).distinctBy { it.id }
    }

    override suspend fun guardarEventoCompartido(usuarioId: String, eventoId: String, origenChatId: String?) {
        if (usuarioId.isBlank() || eventoId.isBlank() || bloqueado(usuarioId)) return
        val visible = obtenerPorId(eventoId) ?: return
        val cuenta = cuentaRsvp(usuarioId)
        savedEventDao.upsertSavedEvent(
            SavedEventEntity(
                usuarioId = cuenta,
                eventoId = visible.id,
                origenChatId = origenChatId
            )
        )
    }

    override suspend fun quitarEventoGuardado(usuarioId: String, eventoId: String) {
        if (usuarioId.isBlank() || eventoId.isBlank()) return
        savedEventDao.deleteSavedEvent(cuentaRsvp(usuarioId), eventoId)
    }

    override suspend fun listarEventosGuardados(usuarioId: String): List<Evento> {
        if (usuarioId.isBlank() || bloqueado(usuarioId)) return emptyList()
        val ids = savedEventDao.getSavedEventIds(cuentaRsvp(usuarioId))
        return ids.mapNotNull { id -> obtenerPorId(id) }.distinctBy { it.id }
    }

    override suspend fun eventosPublicosEnZona(zona: ZonaRegional, desdeMillis: Long, limite: Int): List<Evento> {
        val selector = SelectorRegional((RegionesPredeterminadas.todas + zona.region).distinctBy { it.id }, zona.radioMaxMetros)
        val locales = eventDao.getAllEvents()
            .filter {
                !eventoBloqueado(it) && it.dateTimeMs >= desdeMillis && it.privacy.esVisibilidadEventoPublica() &&
                    coordenadasValidas(it.latitude, it.longitude) &&
                    selector.perteneceA(zona.region, Ubicacion(requireNotNull(it.latitude), requireNotNull(it.longitude)))
            }.map { entityToDomain(it) }
        val remotos = remoteRepo?.let {
            runCatching { withTimeoutOrNull(1500L) { it.eventosPublicosEnZona(zona, desdeMillis, limite) } }.getOrNull()
        } ?: emptyList()

        return (locales + remotos.filterNot { bloqueado(it.creadorId) }).distinctBy { it.id }.take(limite)
    }

    // ─── Helpers de conversión y cálculo geográfico ───

    private suspend fun localToDomain(local: LocalEvent, creadorId: String, fotoUrl: String?): Evento {
        val participantes = participantesVisibles(participantDao.getParticipants(local.id))
        val participantesIds = (if (participantes.isEmpty()) listOf(creadorId) else participantes.map { it.usuarioId })
            .filterNot(::bloqueado)
        val admins = participantes.filter { it.rol.equals("ADMIN", ignoreCase = true) }.map { it.usuarioId }.filterNot(::bloqueado)

        return Evento(
            id = local.id,
            nombre = local.title,
            descripcion = local.description,
            fecha = local.dateTimeMs,
            ubicacion = Ubicacion(
                latitud = local.latitude ?: 0.0,
                longitud = local.longitude ?: 0.0
            ),
            lugarId = null,
            creadorId = creadorId,
            comunidadId = local.communityIdHex,
            participantesIds = participantesIds,
            chatId = local.id,
            visibilidad = normalizarVisibilidad(local.privacy, local.communityIdHex),
            fotoUrl = fotoUrl ?: local.fotoUrl,
            adminsIds = admins,
            cancelado = local.isCancelled,
            ubicacionConocida = coordenadasValidas(local.latitude, local.longitude)
        )
    }

    private suspend fun entityToDomain(entity: EventEntity): Evento {
        val solicitud = miUsuarioId?.invoke()?.let { rsvpDao.obtener(cuentaRsvp(it), entity.id) }
        return entityToDomain(entity, solicitud)
    }

    private suspend fun entityToDomain(entity: EventEntity, solicitud: EventRsvpEntity?): Evento {
        val participantes = participantesVisibles(participantDao.getParticipants(entity.id))
        val creadorId = resolverIdentidad?.usuarioDe(entity.organizerIkHex) ?: entity.organizerIkHex
        val participantesIds = (if (participantes.isEmpty()) listOf(creadorId) else participantes.map { it.usuarioId })
            .filterNot(::bloqueado)
        val admins = participantes.filter { it.rol.equals("ADMIN", ignoreCase = true) }.map { it.usuarioId }.filterNot(::bloqueado)

        return Evento(
            id = entity.id,
            nombre = entity.title,
            descripcion = entity.description,
            fecha = entity.dateTimeMs,
            ubicacion = Ubicacion(
                latitud = entity.latitude ?: 0.0,
                longitud = entity.longitude ?: 0.0
            ),
            lugarId = null,
            creadorId = creadorId,
            comunidadId = entity.communityIdHex,
            participantesIds = participantesIds,
            chatId = entity.id,
            visibilidad = normalizarVisibilidad(entity.privacy, entity.communityIdHex),
            fotoUrl = entity.fotoUrl,
            adminsIds = admins,
            cancelado = entity.isCancelled,
            ubicacionConocida = coordenadasValidas(entity.latitude, entity.longitude),
            solicitudAsistencia = estadoRsvp(entity, solicitud)
        )
    }

    /** Borra datos locales de eventos, participaciones y RSVP que coincidan con el bloqueo. */
    suspend fun purgarDatosDeUsuario(esMismoUsuario: (String) -> Boolean): Int {
        var cambios = 0
        for (evento in eventDao.getAllEventsIncludingCancelled()) {
            val org = evento.organizerIkHex
            val coincideOrg = esMismoUsuario(org) || resolverIdentidad?.usuarioDe(org)?.let(esMismoUsuario) == true
            if (coincideOrg) {
                eventDao.deleteEvent(evento.id)
                cambios++
                continue
            }
            for (p in participantDao.getParticipacionesIncluidasBajas(evento.id)) {
                val coincide = esMismoUsuario(p.usuarioId) ||
                    resolverIdentidad?.usuarioDe(p.usuarioId)?.let(esMismoUsuario) == true
                if (coincide) {
                    participantDao.removeParticipant(evento.id, p.usuarioId)
                    cambios++
                }
            }
        }
        for (cuenta in rsvpDao.cuentasLocales()) {
            val coincide = esMismoUsuario(cuenta) ||
                resolverIdentidad?.usuarioDe(cuenta)?.let(esMismoUsuario) == true ||
                resolverIdentidad?.ikDe(cuenta)?.let(esMismoUsuario) == true
            if (coincide) {
                rsvpDao.eliminarDeCuenta(cuenta)
                cambios++
            }
        }
        return cambios
    }

    private fun estadoRsvp(evento: EventEntity, solicitud: EventRsvpEntity?): EstadoSolicitudAsistencia? {
        if (solicitud == null || evento.isCancelled) return null
        return when (solicitud.aceptada) {
            null -> if (solicitud.asistir) EstadoSolicitudAsistencia.ALTA_PENDIENTE else EstadoSolicitudAsistencia.BAJA_PENDIENTE
            false -> EstadoSolicitudAsistencia.RECHAZADA
            true -> if (evento.version >= (solicitud.versionConfirmada ?: 0L)) null
                else if (solicitud.asistir) EstadoSolicitudAsistencia.ALTA_CONFIRMADA else EstadoSolicitudAsistencia.BAJA_CONFIRMADA
        }
    }

    /** Normaliza valores de privacidad en inglés o español al enum canónico. */
    private fun normalizarVisibilidad(privacy: String, comunidadId: String?): VisibilidadEvento =
        if (privacy.esVisibilidadEventoPublica()) VisibilidadEvento.PUBLICO
        else VisibilidadEvento.efectiva(comunidadId, VisibilidadEvento.AMIGOS)

    private suspend fun esVisible(evento: EventEntity): Boolean {
        val proveedor = miUsuarioId ?: return true
        val usuario = proveedor() ?: return false
        return puedeVerEvento(evento, usuario)
    }

    private fun verificarOrganizador(evento: EventEntity) {
        check(resolverIdentidad?.esMio(evento.organizerIkHex) != false) {
            "Solo el organizador puede modificar este evento."
        }
    }

    private fun distanciaMetros(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0 // Radio de la Tierra en metros
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }
}
