package com.renea.arete_social.data.mesh

import android.annotation.SuppressLint
import android.util.Base64
import androidx.room.withTransaction
import com.renea.arete_social.data.diagnostico.SyncLogger
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.local.moderacion.RepositorioReportesComunidadLocal
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.local.room.entity.EventEntity
import com.renea.arete_social.data.local.room.entity.EventParticipantEntity
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.FeatureFlags
import com.renea.arete_social.domain.model.MotivoReporte
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.domain.model.ReporteModeracion
import com.renea.arete_social.domain.model.coordenadasValidas
import com.renea.arete_social.domain.model.esVisibilidadEventoPublica
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Gestor de sincronización P2P local de eventos sobre la red mallada (Fase 6).
 *
 * Utiliza el canal dedicado "event-sync" y aplica reglas de visibilidad soberana en origen:
 * - PUBLIC: Compartido con cualquier nodo cercano.
 * - FRIENDS: Compartido únicamente si el nodo solicitante es amigo conocido.
 * - COMMUNITY: Compartido únicamente si el nodo solicitante es miembro activo de dicha comunidad.
 */
@SuppressLint("NewApi")
class GestorEventosBle(
    private val database: AppLocalDatabase,
    private val router: MessageRouter,
    private val miIdProveedor: () -> String?,
    private val esAmigo: (String) -> Boolean,
    private val resolverIdentidad: com.renea.arete_social.domain.repository.ResolverIdentidad? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val signEventoEstado: ((eventId: String, organizerIkHex: String, version: Long, isCancelled: Boolean, dateTimeMs: Long, title: String) -> String?)? = null,
    private val esMiembroComunidad: suspend (String, String) -> Boolean = { _, _ -> false },
    private val firmarEventoCompleto: ((ByteArray) -> String)? = null,
    private val verificarEventoCompleto: ((String, ByteArray, String) -> Boolean)? = null,
    private val reportes: RepositorioReportesComunidadLocal? = null,
    private val usuariosLocales: () -> List<String> = { emptyList() }
) {
    private val TAG = "GestorEventosBle"
    private var job: Job? = null
    private var jobRsvp: Job? = null
    private var jobParesLocales: Job? = null
    private val avisoRsvp = Channel<Unit>(Channel.CONFLATED)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val ultimaRespuestaPorPeer = ConcurrentHashMap<String, Long>()
    /** Último `emittedAtMs` procesado por peer remitente. Permite detectar resúmenes frescos
     *  aunque el evento ya exista localmente con la misma versión. */
    private val ultimoEmittedAtMsPorPeer = ConcurrentHashMap<String, Long>()
    private class DescargaPortada(
        val cuenta: String, val origen: String, val referencia: ProtocoloPortadaEvento.Referencia
    ) {
        val datos = java.io.ByteArrayOutputStream()
        var indice = 0
        var tamano = 0
        var solicitado = 0L
    }
    private val portadas = ConcurrentHashMap<String, DescargaPortada>()

    /**
     * Se invoca cada vez que un evento es guardado/actualizado en Room por sincronización P2P.
     * Conectar a [RepositorioEventosLocalFirst.notificarActualizado] para propagar el cambio
     * reactivamente a MapaViewModel y ComunidadDetalleViewModel sin necesitar un movimiento GPS.
     */
    @Volatile
    var onEventoActualizado: (() -> Unit)? = null

    @Serializable
    data class EventoSummary(
        val id: String,
        val version: Long,
        val updatedAtMs: Long,
        val privacy: String,
        val communityIdHex: String? = null,
        val isCancelled: Boolean = false,
        /** Timestamp del momento de emisión (no del evento). Siempre avanza con cada `emitirResumenEventos()`.
         *  Permite al receptor detectar actualizaciones aunque `version` y `updatedAtMs` no cambien. */
        val emittedAtMs: Long = 0L,
        val organizerIkHex: String? = null,
        val pruebaRutaOrganizador: String? = null
    )

    @Serializable
    data class EventoPayload(
        val id: String,
        val organizerIkHex: String,
        val title: String,
        val description: String,
        val dateTimeMs: Long,
        val latitude: Double? = null,
        val longitude: Double? = null,
        val locationName: String = "",
        val privacy: String = "PUBLIC",
        val communityIdHex: String? = null,
        val isCancelled: Boolean = false,
        val updatedAtMs: Long,
        val firmaOrganizador: String? = null,
        val version: Long = 1L,
        val fotoUrl: String? = null,
        val fotoHash: String? = null,
        val participantes: List<String> = emptyList(),
        val roles: Map<String, String>? = null
    )

    @Serializable
    private data class SolicitudRsvp(val eventoId: String, val solicitudId: String, val asistir: Boolean, val revision: Long)

    @Serializable
    private data class ReciboRsvp(val eventoId: String, val solicitudId: String, val versionEvento: Long? = null)

    @Serializable
    private data class RevocacionEvento(val eventoId: String, val versionEvento: Long)

    @Serializable
    internal data class ReporteEventoPayload(
        val id: String,
        val reportadorId: String,
        val reportadoId: String,
        val motivo: String,
        val descripcion: String? = null,
        val creadoEn: Long = 0L
    )

    companion object {
        const val PREFIX_SUMMARY = "EVT_SUMMARY:"
        const val PREFIX_REQ = "EVT_REQ:"
        const val PREFIX_RESP = "EVT_RESP:"
        const val PREFIX_RSVP = "EVT_RSVP:"
        private const val PREFIX_RSVP_BAJA = "EVT_RSVP_BAJA:"
        private const val PREFIX_RSVP_V2 = "EVT_RSVP_V2:"
        private const val PREFIX_RSVP_RECIBO = "EVT_RSVP_ACK:"
        private const val PREFIX_REVOCACION = "EVT_ACCESS_REVOKED:"
        const val PREFIX_REPORT = "EVT_REPORT:"
        private const val REINTENTO_RSVP_MS = 15_000L
        private const val PREFIX_FIRMA = "EVT2:"
        private const val COOLDOWN_RESP_MS = 5_000L
    }

    fun iniciar() {
        if (job?.isActive == true) return
        job = scope.launch {
            router.todosLosPaquetesEntrantes()
                .filter { it.chatId == ProtocoloCanalesMesh.CANAL_EVENT_SYNC }
                .collect { paquete ->
                    runCatching { procesar(paquete) }
                        .onFailure { SyncLogger.w(TAG, "Error procesando paquete de eventos: ${it.message}") }
                }
        }
        jobRsvp = scope.launch {
            while (true) {
                try {
                    enviarRsvpPendientes()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    SyncLogger.w(TAG, "No se pudieron revisar las solicitudes pendientes: ${e.message}")
                }
                withTimeoutOrNull(REINTENTO_RSVP_MS) { avisoRsvp.receive() }
            }
        }
        jobParesLocales = scope.launch {
            router.peersLocalesConectados.filter { it > 0 }.collect { emitirResumenEventos() }
        }
    }

    fun detener() {
        job?.cancel()
        job = null
        jobRsvp?.cancel()
        jobRsvp = null
        jobParesLocales?.cancel()
        jobParesLocales = null
        portadas.clear()
    }

    /**
     * Emite el inventario de eventos locales disponibles para sincronizar con pares cercanos.
     */
    fun emitirResumenEventos(destinatarioDirecto: String? = null) {
        emitirResumen(destinatarioDirecto, soloRestringidos = false)
        if (destinatarioDirecto == null) {
            usuariosLocales().forEach { usuario ->
                emitirResumen(usuario, soloRestringidos = true)
            }
        }
    }

    private fun emitirResumen(destinatarioDirecto: String?, soloRestringidos: Boolean) {
        val miId = miIdProveedor() ?: return
        if (destinatarioDirecto != null) reintentarRsvp()
        scope.launch {
            runCatching {
                val disponibles = database.eventDao().getAllEventsIncludingCancelled()
                if (destinatarioDirecto != null) {
                    for (evento in disponibles) {
                        if (!evento.privacy.esVisibilidadEventoPublica() && esOrganizadorLocal(evento) &&
                            fueExpulsado(evento.id, destinatarioDirecto)
                        ) emitirRevocacion(evento, destinatarioDirecto)
                    }
                }
                val eventos = disponibles.filter { evento ->
                    if (destinatarioDirecto == null) evento.privacy.esVisibilidadEventoPublica()
                    else (!soloRestringidos || !evento.privacy.esVisibilidadEventoPublica()) &&
                        puedeAcceder(evento, destinatarioDirecto)
                }
                if (eventos.isEmpty()) return@launch

                val ahoraMs = System.currentTimeMillis()
                val pruebas = mutableMapOf<String, String?>()
                val summaries = eventos.map { e ->
                    val ik = e.organizerIkHex.takeIf { firmarEventoCompleto != null && esOrganizadorLocal(e) }
                    val prueba = ik?.let {
                        pruebas.getOrPut(it) { firmarEventoCompleto?.invoke(datosRutaOrganizador(it, miId)) }
                    }
                    EventoSummary(
                        id = e.id,
                        version = e.version,
                        updatedAtMs = e.updatedAtMs,
                        privacy = e.privacy,
                        communityIdHex = e.communityIdHex,
                        isCancelled = e.isCancelled,
                        emittedAtMs = ahoraMs,
                        organizerIkHex = ik,
                        pruebaRutaOrganizador = prueba
                    )
                }

                val serializer = kotlinx.serialization.builtins.ListSerializer(EventoSummary.serializer())
                for (lote in summaries.chunked(12)) {
                    val payload = json.encodeToString(serializer, lote)
                    val base64 = Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                    val paquete = PaqueteMesh(
                        id = "evt-sum-${UUID.randomUUID()}",
                        chatId = ProtocoloCanalesMesh.CANAL_EVENT_SYNC,
                        remitenteId = miId,
                        destinatarioId = destinatarioDirecto,
                        contenido = "$PREFIX_SUMMARY$base64",
                        ttl = 1
                    )
                    if (miIdProveedor() != miId) return@launch
                    if (destinatarioDirecto == null || !router.enviarADestino(destinatarioDirecto, paquete)) {
                        router.reenviar(paquete)
                    }
                }
                SyncLogger.metrica("ENVIAR_RESUMEN", destinatarioDirecto ?: "ALL", ProtocoloCanalesMesh.CANAL_EVENT_SYNC, "${summaries.size} eventos")
            }
        }
    }

    private suspend fun procesar(paquete: PaqueteMesh) {
        val miId = miIdProveedor() ?: return
        if (paquete.remitenteId == miId) return

        when {
            paquete.contenido.startsWith(ProtocoloPortadaEvento.SOLICITUD) -> {
                if (esMismoUsuario(paquete.destinatarioId, miId)) enviarTramoPortada(paquete, miId)
            }
            paquete.contenido.startsWith(ProtocoloPortadaEvento.TRAMO) -> {
                if (esMismoUsuario(paquete.destinatarioId, miId)) recibirTramoPortada(paquete, miId)
            }
            paquete.contenido.startsWith(PREFIX_SUMMARY) -> {
                procesarResumen(paquete)
            }
            paquete.contenido.startsWith(PREFIX_REQ) -> {
                if (paquete.destinatarioId == null) return
                procesarPeticion(paquete)
            }
            paquete.contenido.startsWith(PREFIX_RESP) -> {
                if (paquete.destinatarioId == null) return
                procesarRespuesta(paquete)
            }
            paquete.contenido.startsWith(PREFIX_RSVP) || paquete.contenido.startsWith(PREFIX_RSVP_BAJA) ||
                paquete.contenido.startsWith(PREFIX_RSVP_V2) -> {
                if (!esMismoUsuario(paquete.destinatarioId, miId)) return
                procesarRsvp(paquete)
            }
            paquete.contenido.startsWith(PREFIX_RSVP_RECIBO) -> {
                if (!esMismoUsuario(paquete.destinatarioId, miId)) return
                procesarReciboRsvp(paquete, miId)
            }
            paquete.contenido.startsWith(PREFIX_REPORT) -> {
                if (!esMismoUsuario(paquete.destinatarioId, miId)) return
                procesarReporteEvento(paquete)
            }
            paquete.contenido.startsWith(PREFIX_REVOCACION) -> {
                if (!esMismoUsuario(paquete.destinatarioId, miId)) return
                val rev = json.decodeFromString<RevocacionEvento>(paquete.contenido.removePrefix(PREFIX_REVOCACION))
                val guardada = database.withTransaction {
                    val evento = database.eventDao().getEvent(rev.eventoId) ?: return@withTransaction false
                    if (evento.privacy.esVisibilidadEventoPublica() || evento.version > rev.versionEvento ||
                        !esOrganizador(evento, paquete.remitenteId) || miIdProveedor() != miId
                    ) return@withTransaction false
                    val ik = resolverIdentidad?.ikDe(miId) ?: miId
                    database.eventParticipantDao().upsertParticipant(
                        EventParticipantEntity(evento.id, ik, "EXPULSADO", System.currentTimeMillis())
                    )
                    portadas.remove(evento.id)
                    AlmacenMediaPerfil.borrarPortadaEventoRecibida(miId, evento.id, evento.fotoUrl)
                    true
                }
                if (guardada) onEventoActualizado?.invoke()
            }
        }
    }

    internal suspend fun emitirRevocacion(evento: EventEntity, destinatario: String) {
        val miId = miIdProveedor() ?: return
        if (evento.privacy.esVisibilidadEventoPublica() || !esOrganizadorLocal(evento)) return
        val revocacion = RevocacionEvento(evento.id, evento.version)
        enviarRsvp(miId, destinatario, PREFIX_REVOCACION + json.encodeToString(RevocacionEvento.serializer(), revocacion))
    }

    /**
     * Envía un reporte de participante al organizador del evento por la red P2P.
     * Es un envío best-effort: sin un par cercano que sea el organizador, el reporte
     * permanece solo en el almacén local del dispositivo.
     */
    fun emitirReporteEvento(eventoId: String, reporte: ReporteModeracion) {
        val miId = miIdProveedor() ?: return
        if (eventoId.isBlank() || reporte.id.isBlank()) return
        scope.launch {
            runCatching {
                val evento = database.eventDao().getEvent(eventoId) ?: return@runCatching
                if (evento.isCancelled || !puedeAcceder(evento, miId) || esOrganizadorLocal(evento)) return@runCatching
                val reportadoId = reporte.reportadoId?.takeIf { it.isNotBlank() } ?: return@runCatching
                if (esMismoUsuario(reportadoId, miId)) return@runCatching
                val organizador = resolverIdentidad?.usuarioDe(evento.organizerIkHex)
                    ?.takeIf { it.isNotBlank() && !esMismoUsuario(it, miId) }
                    ?: evento.organizerIkHex.takeIf { !esMismoUsuario(it, miId) }
                    ?: return@runCatching
                val payload = ReporteEventoPayload(
                    id = reporte.id,
                    reportadorId = miId,
                    reportadoId = reportadoId,
                    motivo = reporte.motivo.name,
                    descripcion = reporte.descripcion?.take(500),
                    creadoEn = reporte.creadoEn
                )
                val contenido = "$PREFIX_REPORT$eventoId|" +
                    json.encodeToString(ReporteEventoPayload.serializer(), payload)
                if (contenido.length > PaqueteMesh.MAX_CONTENIDO_MESH_CHARS) return@runCatching
                val paquete = PaqueteMesh(
                    id = "evt-report-${UUID.randomUUID()}",
                    chatId = ProtocoloCanalesMesh.CANAL_EVENT_SYNC,
                    remitenteId = miId,
                    destinatarioId = organizador,
                    contenido = contenido,
                    ttl = 1
                )
                if (!router.enviarADestino(organizador, paquete)) router.reenviar(paquete)
            }.onFailure { e ->
                if (e is CancellationException) throw e
                SyncLogger.w(TAG, "No se pudo emitir reporte de evento: ${e.message}")
            }
        }
    }

    private suspend fun procesarReporteEvento(paquete: PaqueteMesh) {
        val miId = miIdProveedor() ?: return
        if (!esMismoUsuario(paquete.destinatarioId, miId)) return
        val cuerpo = paquete.contenido.removePrefix(PREFIX_REPORT)
        val partes = cuerpo.split('|', limit = 2)
        if (partes.size != 2 || partes[0].isBlank() || partes[0].length > 128) return
        val eventoId = partes[0]
        val evento = database.eventDao().getEvent(eventoId) ?: return
        if (!esOrganizadorLocal(evento) || evento.isCancelled) return
        val payload = runCatching {
            json.decodeFromString(ReporteEventoPayload.serializer(), partes[1])
        }.getOrNull() ?: return
        if (payload.id.isBlank() || payload.id.length > 128 ||
            payload.reportadoId.isBlank() || payload.reportadoId.length > 128 ||
            payload.motivo.length > 32
        ) return
        if (!esMismoUsuario(payload.reportadorId, paquete.remitenteId)) return
        if (esMismoUsuario(payload.reportadoId, paquete.remitenteId) ||
            esMismoUsuario(payload.reportadoId, miId)
        ) return
        val motivo = runCatching { MotivoReporte.valueOf(payload.motivo) }.getOrNull() ?: MotivoReporte.OTRO
        val reporte = ReporteModeracion(
            id = payload.id,
            reportadorId = paquete.remitenteId,
            reportadoId = payload.reportadoId,
            tipo = com.renea.arete_social.domain.model.TipoReporte.USUARIO,
            referenciaId = eventoId,
            motivo = motivo,
            descripcion = payload.descripcion?.take(500),
            creadoEn = if (payload.creadoEn > 0L) payload.creadoEn else System.currentTimeMillis()
        )
        reportes?.guardarReporte(RepositorioReportesComunidadLocal.ambitoEvento(eventoId), reporte)
    }

    private fun esMismoUsuario(a: String?, b: String): Boolean =
        a != null && (a.equals(b, ignoreCase = true) || resolverIdentidad?.mismoUsuario(a, b) == true)

    private suspend fun procesarRsvp(paquete: PaqueteMesh) {
        val esLegado = !paquete.contenido.startsWith(PREFIX_RSVP_V2)
        val solicitud = if (esLegado) {
            val asistir = paquete.contenido.startsWith(PREFIX_RSVP)
            val partes = paquete.contenido.removePrefix(if (asistir) PREFIX_RSVP else PREFIX_RSVP_BAJA).trim().split(':', limit = 2)
            if (partes.size != 2 || !esMismoUsuario(partes[1], paquete.remitenteId)) return
            SolicitudRsvp(partes[0], paquete.id, asistir, paquete.timestamp)
        } else {
            json.decodeFromString(SolicitudRsvp.serializer(), paquete.contenido.removePrefix(PREFIX_RSVP_V2))
        }
        if (solicitud.eventoId.length !in 1..128 || solicitud.solicitudId.length !in 1..64) return
        if (solicitud.revision !in 1..(System.currentTimeMillis() + PaqueteMesh.TOLERANCIA_FUTURO_MS)) return
        val eventoId = solicitud.eventoId
        val miId = miIdProveedor() ?: return
        val actual = database.eventDao().getEvent(eventoId) ?: return
        if (!esOrganizadorLocal(actual)) return
        var cambio = false
        val versionConfirmada = database.withTransaction {
            val evento = database.eventDao().getEvent(eventoId) ?: return@withTransaction null
            if (miIdProveedor() != miId || !esOrganizadorLocal(evento) ||
                evento.isCancelled || !puedeAcceder(evento, paquete.remitenteId) ||
                esOrganizador(evento, paquete.remitenteId)
            ) return@withTransaction null
            val participanteDao = database.eventParticipantDao()
            val id = resolverIdentidad?.ikDe(paquete.remitenteId) ?: paquete.remitenteId
            val anteriores = participanteDao.getParticipacionesIncluidasBajas(eventoId).filter {
                esMismoUsuario(it.usuarioId, id) || esMismoUsuario(it.usuarioId, paquete.remitenteId)
            }
            if (anteriores.any { it.rol == "EXPULSADO" }) return@withTransaction null
            val previa = anteriores.maxByOrNull { it.revisionRsvp }
            val revisionPrevia = previa?.revisionRsvp ?: 0L
            if (solicitud.revision < revisionPrevia) return@withTransaction null
            if (solicitud.revision == revisionPrevia) {
                return@withTransaction evento.version.takeIf { (previa?.rol != "BAJA") == solicitud.asistir }
            }
            val rol = anteriores.firstOrNull { it.rol != "BAJA" }?.rol ?: "ASISTENTE"
            anteriores.filter { it.usuarioId != id }.forEach { participanteDao.removeParticipant(eventoId, it.usuarioId) }
            participanteDao.upsertParticipant(
                EventParticipantEntity(eventoId, id, if (solicitud.asistir) rol else "BAJA",
                    revisionRsvp = solicitud.revision)
            )

            val nuevaVersion = evento.version + 1
            val nuevaFirma = signEventoEstado?.invoke(
                evento.id,
                evento.organizerIkHex,
                nuevaVersion,
                evento.isCancelled,
                evento.dateTimeMs,
                evento.title
            ) ?: evento.firmaOrganizador
            val actualizado = evento.copy(
                version = nuevaVersion,
                updatedAtMs = System.currentTimeMillis(),
                firmaOrganizador = nuevaFirma
            )
            database.eventDao().upsertEvent(actualizado)
            cambio = true
            nuevaVersion
        }
        if (cambio) {
            onEventoActualizado?.invoke()
            emitirResumenEventos()
        }
        if (!esLegado) {
            val recibo = ReciboRsvp(eventoId, solicitud.solicitudId, versionConfirmada)
            enviarRsvp(miId, paquete.remitenteId, PREFIX_RSVP_RECIBO + json.encodeToString(ReciboRsvp.serializer(), recibo))
        }
    }

    fun reintentarRsvp() {
        avisoRsvp.trySend(Unit)
    }

    private suspend fun enviarRsvpPendientes() {
        val miId = miIdProveedor() ?: return
        if (router.peersLocalesConectados.value == 0) return
        val cuenta = resolverIdentidad?.ikDe(miId) ?: miId
        for (pendiente in database.eventRsvpDao().pendientes(cuenta)) {
            if (miIdProveedor() != miId) return
            val evento = database.eventDao().getEvent(pendiente.eventoId) ?: continue
            if (evento.isCancelled || !puedeAcceder(evento, miId)) continue
            val organizador = resolverIdentidad?.usuarioDe(evento.organizerIkHex) ?: evento.organizerIkHex
            val solicitud = SolicitudRsvp(pendiente.eventoId, pendiente.solicitudId, pendiente.asistir, pendiente.revision)
            enviarRsvp(miId, organizador, PREFIX_RSVP_V2 + json.encodeToString(SolicitudRsvp.serializer(), solicitud))
        }
        for (evento in database.eventRsvpDao().eventosPorActualizar(cuenta)) {
            if (miIdProveedor() != miId) return
            if (!puedeAcceder(evento, miId)) continue
            val organizador = resolverIdentidad?.usuarioDe(evento.organizerIkHex) ?: evento.organizerIkHex
            solicitarEvento(evento.id, organizador, miId)
        }
    }

    private suspend fun enviarRsvp(miId: String, destino: String, contenido: String) {
        if (miIdProveedor() != miId) return
        val paquete = PaqueteMesh(
            id = "evt-rsvp-${UUID.randomUUID()}", chatId = ProtocoloCanalesMesh.CANAL_EVENT_SYNC,
            remitenteId = miId, destinatarioId = destino, contenido = contenido, ttl = 1
        )
        if (!router.enviarADestino(destino, paquete)) router.reenviar(paquete)
    }

    private suspend fun procesarReciboRsvp(paquete: PaqueteMesh, miId: String) {
        val recibo = json.decodeFromString(ReciboRsvp.serializer(), paquete.contenido.removePrefix(PREFIX_RSVP_RECIBO))
        if (recibo.versionEvento != null && recibo.versionEvento < 1L) return
        val evento = database.eventDao().getEvent(recibo.eventoId) ?: return
        if (evento.isCancelled || !esOrganizador(evento, paquete.remitenteId) || !puedeAcceder(evento, miId)) return
        val cuenta = resolverIdentidad?.ikDe(miId) ?: miId
        if (miIdProveedor() != miId) return
        val actualizado = database.eventRsvpDao().confirmar(
            cuenta, recibo.eventoId, recibo.solicitudId, recibo.versionEvento != null, recibo.versionEvento
        )
        if (actualizado > 0) {
            onEventoActualizado?.invoke()
            if (recibo.versionEvento != null && recibo.versionEvento > evento.version) {
                solicitarEvento(evento.id, paquete.remitenteId, miId)
            }
        }
    }

    private suspend fun procesarResumen(paquete: PaqueteMesh) {
        val rawBase64 = paquete.contenido.removePrefix(PREFIX_SUMMARY)
        val jsonStr = String(Base64.decode(rawBase64, Base64.NO_WRAP), Charsets.UTF_8)
        val summaries = runCatching {
            json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(EventoSummary.serializer()), jsonStr)
        }.getOrNull() ?: return

        val emittedAtMsBatch = summaries.firstOrNull()?.emittedAtMs ?: 0L
        val ultimoProcesado = ultimoEmittedAtMsPorPeer[paquete.remitenteId] ?: 0L

        var rutaAprendida = false
        for (summary in summaries) {
            if (paquete.destinatarioId == null && !summary.privacy.esVisibilidadEventoPublica()) continue
            val ik = summary.organizerIkHex
            val prueba = summary.pruebaRutaOrganizador
            if (resolverIdentidad != null && ik != null && ik.length == 130 && prueba != null &&
                prueba.length in 16..160 && !esMismoUsuario(ik, paquete.remitenteId) &&
                verificarEventoCompleto?.invoke(ik, datosRutaOrganizador(ik, paquete.remitenteId), prueba) == true
            ) {
                resolverIdentidad.registrarVinculo(paquete.remitenteId, ik)
                rutaAprendida = true
            }
            val local = database.eventDao().getEvent(summary.id)
            val necesitaSolicitar = local == null || summary.version > local.version
            if (necesitaSolicitar) {
                solicitarEvento(summary.id, paquete.remitenteId)
            } else if (local != null && summary.version == local.version) {
                prepararDescargaPortada(local, paquete.remitenteId)
            }
        }
        if (rutaAprendida) reintentarRsvp()

        // Registrar el emittedAtMs de este batch para no volver a pedirlo en el próximo escaneo
        if (emittedAtMsBatch > ultimoProcesado) {
            ultimoEmittedAtMsPorPeer[paquete.remitenteId] = emittedAtMsBatch
        }
    }

    private fun datosRutaOrganizador(ik: String, cuenta: String): ByteArray =
        "ARETE-EVENTOS-RUTA|$ik|$cuenta".toByteArray(Charsets.UTF_8)

    private suspend fun solicitarEvento(eventoId: String, remitentePeer: String, miId: String? = miIdProveedor()) {
        if (miId == null || miIdProveedor() != miId) return
        val paquete = PaqueteMesh(
            id = "evt-req-${UUID.randomUUID()}",
            chatId = ProtocoloCanalesMesh.CANAL_EVENT_SYNC,
            remitenteId = miId,
            destinatarioId = remitentePeer,
            contenido = "$PREFIX_REQ$eventoId",
            ttl = 1
        )
        val directo = router.enviarADestino(remitentePeer, paquete)
        if (!directo) router.reenviar(paquete)
    }

    internal fun esOrganizador(evento: EventEntity, usuario: String): Boolean =
        evento.organizerIkHex.equals(usuario, ignoreCase = true) ||
            resolverIdentidad?.mismoUsuario(evento.organizerIkHex, usuario) == true

    internal fun esOrganizadorLocal(evento: EventEntity): Boolean =
        resolverIdentidad?.esMio(evento.organizerIkHex) == true ||
            miIdProveedor()?.let { esOrganizador(evento, it) } == true

    internal suspend fun puedeAcceder(evento: EventEntity, usuario: String): Boolean {
        if (esOrganizador(evento, usuario) || (usuario == miIdProveedor() && esOrganizadorLocal(evento))) return true
        if (!evento.privacy.esVisibilidadEventoPublica() && fueExpulsado(evento.id, usuario)) return false
        return when (evento.privacy.trim().uppercase()) {
            "FRIENDS", "AMIGOS" -> {
                if (usuario != miIdProveedor() && !esOrganizadorLocal(evento)) return false
                val amistad = if (usuario == miIdProveedor()) evento.organizerIkHex else usuario
                esAmigo(amistad) || resolverIdentidad?.ikDe(amistad)?.let(esAmigo) == true ||
                    resolverIdentidad?.usuarioDe(amistad)?.let(esAmigo) == true
            }
            "COMMUNITY", "COMUNIDAD" -> evento.communityIdHex?.let { esMiembroComunidad(it, usuario) } == true
            else -> evento.privacy.esVisibilidadEventoPublica()
        }
    }

    internal suspend fun fueExpulsado(evento: String, usuario: String): Boolean =
        database.eventParticipantDao().getParticipacionesIncluidasBajas(evento)
            .any { it.rol == "EXPULSADO" && esMismoUsuario(it.usuarioId, usuario) }

    private suspend fun procesarPeticion(paquete: PaqueteMesh) {
        val miId = miIdProveedor() ?: return
        val eventoId = paquete.contenido.removePrefix(PREFIX_REQ).trim()
        val (evento, participantesActuales) = database.withTransaction {
            val evento = database.eventDao().getEvent(eventoId) ?: return@withTransaction null
            if (!puedeAcceder(evento, paquete.remitenteId)) return@withTransaction null
            val dao = database.eventParticipantDao()
            val filas = if (evento.privacy.esVisibilidadEventoPublica()) dao.getParticipants(evento.id)
                else dao.getParticipacionesIncluidasBajas(evento.id).filter { it.rol in setOf("ASISTENTE", "ADMIN", "EXPULSADO") }
            val participantes = filas
                .associate { it.usuarioId to it.rol }.toSortedMap()
            evento to participantes
        } ?: return
        if (miIdProveedor() != miId) return
        var payload = EventoPayload(
            id = evento.id,
            organizerIkHex = evento.organizerIkHex,
            title = evento.title,
            description = evento.description,
            dateTimeMs = evento.dateTimeMs,
            latitude = evento.latitude,
            longitude = evento.longitude,
            locationName = evento.locationName,
            privacy = evento.privacy,
            communityIdHex = evento.communityIdHex,
            isCancelled = evento.isCancelled,
            updatedAtMs = evento.updatedAtMs,
            firmaOrganizador = evento.firmaOrganizador,
            version = evento.version,
            fotoUrl = null,
            fotoHash = evento.fotoHash,
            participantes = participantesActuales.filterValues { it != "EXPULSADO" }.keys.toList(),
            roles = participantesActuales
        )
        if (esOrganizadorLocal(evento)) {
            firmarEventoCompleto?.let { firmar ->
                payload = payload.copy(firmaOrganizador = PREFIX_FIRMA + firmar(datosFirmados(payload)))
            }
        } else if (!evento.privacy.esVisibilidadEventoPublica() || !firmaCompletaValida(payload)) {
            return
        }

        val jsonStr = json.encodeToString(EventoPayload.serializer(), payload)
        val base64 = Base64.encodeToString(jsonStr.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

        val resp = PaqueteMesh(
            id = "evt-resp-${UUID.randomUUID()}",
            chatId = ProtocoloCanalesMesh.CANAL_EVENT_SYNC,
            remitenteId = miId,
            destinatarioId = paquete.remitenteId,
            contenido = "$PREFIX_RESP$base64",
            ttl = 1
        )
        val directo = router.enviarADestino(paquete.remitenteId, resp)
        if (!directo) router.reenviar(resp)
    }

    private suspend fun procesarRespuesta(paquete: PaqueteMesh) {
        val base64 = paquete.contenido.removePrefix(PREFIX_RESP)
        val jsonStr = String(Base64.decode(base64, Base64.NO_WRAP), Charsets.UTF_8)
        val payload = runCatching {
            json.decodeFromString(EventoPayload.serializer(), jsonStr)
        }.getOrNull() ?: return

        if (payload.version < 1 || ((payload.latitude != null || payload.longitude != null) &&
                !coordenadasValidas(payload.latitude, payload.longitude))) return
        val firmaValida = firmaCompletaValida(payload)
        if (payload.firmaOrganizador?.startsWith(PREFIX_FIRMA) == true && !firmaValida) return
        val roles = payload.roles ?: payload.participantes.associateWith { "ASISTENTE" }
        if (roles.any { (id, rol) -> id.isBlank() || (rol !in setOf("ASISTENTE", "ADMIN") &&
                    (rol != "EXPULSADO" || payload.privacy.esVisibilidadEventoPublica())) }) return
        val miId = miIdProveedor() ?: return
        var portadaAnterior: String? = null
        val cambio = database.withTransaction {
            val local = database.eventDao().getEvent(payload.id)
            if (local != null && (esOrganizadorLocal(local) || !local.organizerIkHex.equals(payload.organizerIkHex, ignoreCase = true) ||
                    payload.version <= local.version || (local.isCancelled && !payload.isCancelled))
            ) return@withTransaction false
            val entity = EventEntity(
                id = payload.id,
                organizerIkHex = payload.organizerIkHex,
                title = payload.title,
                description = payload.description,
                dateTimeMs = payload.dateTimeMs,
                latitude = payload.latitude,
                longitude = payload.longitude,
                locationName = payload.locationName,
                privacy = payload.privacy,
                communityIdHex = payload.communityIdHex,
                isCancelled = payload.isCancelled,
                updatedAtMs = payload.updatedAtMs,
                firmaOrganizador = payload.firmaOrganizador,
                version = payload.version,
                fotoUrl = local?.fotoUrl?.takeIf { !payload.isCancelled && payload.fotoHash != null && local.fotoHash == payload.fotoHash },
                fotoHash = payload.fotoHash
            )
            if (!esOrganizador(entity, paquete.remitenteId) &&
                (!firmaValida || !entity.privacy.esVisibilidadEventoPublica())) return@withTransaction false
            if (!puedeAcceder(entity, miId)) return@withTransaction false
            database.eventDao().guardarEventoConParticipantes(
                entity,
                roles.map { (id, rol) -> EventParticipantEntity(payload.id, id, rol, payload.updatedAtMs) }
            )
            if (local?.fotoUrl != entity.fotoUrl) portadaAnterior = local?.fotoUrl


            SyncLogger.i(TAG, "Evento ${payload.id} ('${payload.title}') guardado/actualizado vía P2P (cancelado=${payload.isCancelled})")
            true
        }
        if (cambio) {
            portadas.remove(payload.id)
            AlmacenMediaPerfil.borrarPortadaEventoRecibida(miId, payload.id, portadaAnterior)
            onEventoActualizado?.invoke()
            if (firmaValida) database.eventDao().getEvent(payload.id)?.let {
                prepararDescargaPortada(it, paquete.remitenteId)
            }
        }
    }

    private suspend fun prepararDescargaPortada(evento: EventEntity, origen: String) {
        val cuenta = miIdProveedor() ?: return
        val hash = evento.fotoHash ?: return
        val referencia = ProtocoloPortadaEvento.Referencia(evento.id, evento.version, hash)
        if (!referencia.esValida() || evento.isCancelled || esOrganizadorLocal(evento) ||
            evento.firmaOrganizador?.startsWith(PREFIX_FIRMA) != true || !puedeAcceder(evento, cuenta) ||
            evento.fotoUrl?.let(AlmacenMediaPerfil::archivoImagenLocal) != null
        ) return
        val previa = portadas[evento.id]
        if (previa != null && System.currentTimeMillis() - previa.solicitado < REINTENTO_RSVP_MS) return
        if (portadas.size >= 8) {
            portadas.entries.removeIf { System.currentTimeMillis() - it.value.solicitado >= REINTENTO_RSVP_MS }
            if (portadas.size >= 8) return
        }
        val descarga = previa?.takeIf { it.cuenta == cuenta && it.origen == origen && it.referencia == referencia }
            ?: DescargaPortada(cuenta, origen, referencia)
        portadas[evento.id] = descarga
        pedirTramoPortada(descarga)
    }

    private suspend fun pedirTramoPortada(descarga: DescargaPortada) {
        descarga.solicitado = System.currentTimeMillis()
        val solicitud = ProtocoloPortadaEvento.Solicitud(descarga.referencia, descarga.indice)
        enviarRsvp(descarga.cuenta, descarga.origen, ProtocoloPortadaEvento.SOLICITUD +
            json.encodeToString(ProtocoloPortadaEvento.Solicitud.serializer(), solicitud))
    }

    private suspend fun enviarTramoPortada(paquete: PaqueteMesh, cuenta: String) {
        val pedido = json.decodeFromString<ProtocoloPortadaEvento.Solicitud>(
            paquete.contenido.removePrefix(ProtocoloPortadaEvento.SOLICITUD)
        )
        val ref = pedido.referencia
        if (!ref.esValida()) return
        val evento = database.eventDao().getEvent(ref.evento) ?: return
        if (evento.isCancelled || evento.version != ref.version || evento.fotoHash != ref.hash ||
            !puedeAcceder(evento, paquete.remitenteId) ||
            (!evento.privacy.esVisibilidadEventoPublica() && !esOrganizadorLocal(evento))
        ) return
        val ruta = evento.fotoUrl ?: return
        val foto = AlmacenMediaPerfil.leerImagenLocal(ruta, ProtocoloPortadaEvento.MAX_BYTES) ?: return
        val cantidad = ProtocoloPortadaEvento.bytesDelTramo(pedido.indice, foto.size) ?: return
        if (miIdProveedor() != cuenta || AlmacenMediaPerfil.calcularHashSha256(foto) != ref.hash) return
        val offset = pedido.indice * ProtocoloPortadaEvento.BYTES_POR_TRAMO
        val tramo = ProtocoloPortadaEvento.Tramo(ref, pedido.indice, foto.size,
            Base64.encodeToString(foto.copyOfRange(offset, offset + cantidad), Base64.NO_WRAP))
        val actual = database.eventDao().getEvent(ref.evento) ?: return
        if (actual.version != ref.version || actual.fotoHash != ref.hash || actual.isCancelled ||
            !puedeAcceder(actual, paquete.remitenteId)
        ) return
        enviarRsvp(cuenta, paquete.remitenteId, ProtocoloPortadaEvento.TRAMO +
            json.encodeToString(ProtocoloPortadaEvento.Tramo.serializer(), tramo))
    }

    private suspend fun recibirTramoPortada(paquete: PaqueteMesh, cuenta: String) {
        val tramo = json.decodeFromString<ProtocoloPortadaEvento.Tramo>(
            paquete.contenido.removePrefix(ProtocoloPortadaEvento.TRAMO)
        )
        val ref = tramo.referencia
        val descarga = portadas[ref.evento] ?: return
        if (descarga.cuenta != cuenta || descarga.origen != paquete.remitenteId || descarga.referencia != ref ||
            descarga.indice != tramo.indice || (descarga.tamano != 0 && descarga.tamano != tramo.tamano)
        ) return
        val esperado = ProtocoloPortadaEvento.bytesDelTramo(tramo.indice, tramo.tamano) ?: return
        if (tramo.base64.length > 4 * ((esperado + 2) / 3)) return
        val bytes = Base64.decode(tramo.base64, Base64.NO_WRAP)
        if (bytes.size != esperado) return
        val dao = database.eventDao()
        val evento = dao.getEvent(ref.evento)
        if (evento == null || evento.version != ref.version || evento.fotoHash != ref.hash || evento.isCancelled ||
            !puedeAcceder(evento, cuenta) || (!evento.privacy.esVisibilidadEventoPublica() && !esOrganizador(evento, descarga.origen))
        ) {
            portadas.remove(ref.evento, descarga)
            return
        }
        descarga.tamano = tramo.tamano
        descarga.datos.write(bytes)
        descarga.indice++
        if (descarga.datos.size() < tramo.tamano) {
            pedirTramoPortada(descarga)
            return
        }
        portadas.remove(ref.evento, descarga)
        val foto = AlmacenMediaPerfil.guardarPortadaEventoRecibida(cuenta, ref.evento, ref.hash, descarga.datos.toByteArray()) ?: return
        val guardada = database.withTransaction {
            val actual = dao.getEvent(ref.evento) ?: return@withTransaction false
            miIdProveedor() == cuenta && puedeAcceder(actual, cuenta) &&
                dao.guardarRutaPortadaVigente(ref.evento, ref.version, ref.hash, foto.absolutePath) > 0
        }
        if (guardada) onEventoActualizado?.invoke()
        else AlmacenMediaPerfil.borrarPortadaEventoRecibida(cuenta, ref.evento, foto.absolutePath)
    }

    private fun datosFirmados(payload: EventoPayload): ByteArray {
        val canonico = payload.copy(
            firmaOrganizador = null, fotoUrl = null,
            participantes = payload.participantes.sorted(), roles = payload.roles?.toSortedMap()
        )
        return ("ARETE-EVENTO-V2|" + json.encodeToString(EventoPayload.serializer(), canonico)).toByteArray(Charsets.UTF_8)
    }

    private fun firmaCompletaValida(payload: EventoPayload): Boolean {
        val firma = payload.firmaOrganizador?.takeIf { it.startsWith(PREFIX_FIRMA) } ?: return false
        if (payload.roles == null || payload.fotoUrl != null) return false
        return verificarEventoCompleto?.invoke(
            payload.organizerIkHex, datosFirmados(payload), firma.removePrefix(PREFIX_FIRMA)
        ) == true
    }
}
