package com.renea.arete_social.feature.eventos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renea.arete_social.domain.model.MotivoReporte
import com.renea.arete_social.domain.model.ReporteModeracion
import com.renea.arete_social.domain.model.TipoReporte
import com.renea.arete_social.domain.repository.RepositorioEventos
import com.renea.arete_social.domain.repository.RepositorioModeracion
import com.renea.arete_social.domain.repository.RepositorioReportesDeEspacio
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class EventoDetalleViewModel(
    private val repositorioEventos: RepositorioEventos,
    private val eventoId: String,
    val usuarioId: String,
    private val resolverIdentidad: com.renea.arete_social.domain.repository.ResolverIdentidad? = null,
    private val repositorioReportes: RepositorioReportesDeEspacio? = null,
    private val repositorioModeracion: RepositorioModeracion? = null,
    private val emitirReporteEvento: ((String, ReporteModeracion) -> Unit)? = null
) : ViewModel() {

    private fun mismoId(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        if (a.equals(b, ignoreCase = true)) return true
        return resolverIdentidad?.mismoUsuario(a, b) == true
    }

    fun esMismoUsuario(otroId: String?): Boolean = mismoId(otroId, usuarioId)

    private val _estado = MutableStateFlow<EventoDetalleUiState>(EventoDetalleUiState.Cargando)
    val estado: StateFlow<EventoDetalleUiState> = _estado.asStateFlow()

    init {
        viewModelScope.launch { cargar() }
        viewModelScope.launch { repositorioEventos.eventosActualizados.collect { cargar() } }
        if (repositorioReportes != null) {
            viewModelScope.launch {
                repositorioReportes.observarReportes(RepositorioReportesDeEspacio.ambitoEvento(eventoId)).collect { lista ->
                    val actual = _estado.value
                    if (actual is EventoDetalleUiState.Listo) {
                        _estado.value = actual.copy(reportes = if (actual.esCreador) lista else emptyList())
                    }
                }
            }
        }
    }

    fun recargar() {
        viewModelScope.launch { cargar() }
    }

    private suspend fun cargar() {
        val evento = repositorioEventos.obtenerPorId(eventoId)
        if (evento == null) {
            repositorioEventos.notificarEliminado(eventoId)
            _estado.value = EventoDetalleUiState.Error("No se encontró el evento")
            return
        }

        val participantesConRoles = repositorioEventos.listarParticipantesConRoles(eventoId)
        val esCreador = mismoId(evento.creadorId, usuarioId)
        val reportes = if (esCreador) {
            runCatching {
                repositorioReportes?.listarReportes(RepositorioReportesDeEspacio.ambitoEvento(eventoId))
                    ?: emptyList()
            }.getOrDefault(emptyList())
        } else emptyList()
        _estado.value = EventoDetalleUiState.Listo(
            evento = evento,
            uniendose = false,
            participantesConRoles = participantesConRoles,
            puedeGestionar = esCreador && !evento.cancelado,
            esCreador = esCreador,
            asistenciaElegida = evento.asistenciaElegida(evento.participantesIds.any { mismoId(it, usuarioId) }),
            reportes = reportes
        )
    }

    private fun mostrarError(error: Throwable) {
        val actual = _estado.value as? EventoDetalleUiState.Listo ?: return
        _estado.value = actual.copy(
            uniendose = false,
            errorAccion = error.message ?: "No se pudo confirmar el cambio."
        )
    }

    fun unirse() {
        val actual = _estado.value
        if (actual !is EventoDetalleUiState.Listo) return
        _estado.value = actual.copy(uniendose = true)
        viewModelScope.launch {
            runCatching { repositorioEventos.unirse(eventoId, usuarioId) }
                .onSuccess { cargar() }   // suspend: se ejecuta secuencialmente tras el upsert
                .onFailure(::mostrarError)
        }
    }

    fun salir() {
        val actual = _estado.value
        if (actual !is EventoDetalleUiState.Listo) return
        _estado.value = actual.copy(uniendose = true)
        viewModelScope.launch {
            runCatching { repositorioEventos.salir(eventoId, usuarioId) }
                .onSuccess { cargar() }   // suspend: lee después del removeParticipant
                .onFailure(::mostrarError)
        }
    }


    fun actualizar(
        nombre: String,
        descripcion: String,
        fecha: Long,
        ubicacion: com.renea.arete_social.domain.model.Ubicacion?,
        visibilidad: com.renea.arete_social.domain.model.VisibilidadEvento,
        portadaBytes: ByteArray? = null,
        extension: String = "jpg",
        onExito: () -> Unit = {}
    ) {
        val actual = _estado.value
        if (actual !is EventoDetalleUiState.Listo) return

        viewModelScope.launch {
            runCatching {
                var urlPortada = actual.evento.fotoUrl
                if (portadaBytes != null && portadaBytes.isNotEmpty()) {
                    urlPortada = repositorioEventos.subirPortada(eventoId, portadaBytes, extension)
                }
                repositorioEventos.actualizar(
                    id = eventoId,
                    nombre = nombre,
                    descripcion = descripcion,
                    fecha = fecha,
                    ubicacion = ubicacion,
                    visibilidad = visibilidad,
                    fotoUrl = urlPortada
                )
            }.onSuccess {
                cargar()
                onExito()
            }.onFailure(::mostrarError)
        }
    }

    fun quitarPortada() {
        viewModelScope.launch {
            runCatching { repositorioEventos.quitarPortada(eventoId) }
                .onSuccess { cargar() }
                .onFailure(::mostrarError)
        }
    }

    fun asignarRol(usuarioDestinoId: String, nuevoRol: String) {
        viewModelScope.launch {
            runCatching {
                repositorioEventos.asignarRol(eventoId, usuarioDestinoId, nuevoRol)
            }.onSuccess {
                cargar()
            }.onFailure(::mostrarError)
        }
    }

    fun expulsarParticipante(asistenteId: String) {
        val actual = _estado.value
        if (actual !is EventoDetalleUiState.Listo) return
        if (!actual.puedeGestionar) return

        viewModelScope.launch {
            runCatching {
                repositorioEventos.expulsarParticipante(eventoId, asistenteId)
            }.onSuccess {
                cargar()
            }.onFailure(::mostrarError)
        }
    }

    /**
     * Reporta localmente a un participante del evento. El reporte se guarda en el dispositivo
     * y se intenta entregar por la red P2P al organizador del evento.
     */
    fun reportarUsuario(
        usuarioReportadoId: String,
        motivo: MotivoReporte,
        descripcion: String,
        bloquearTambien: Boolean = false,
        onResultado: (Boolean) -> Unit = {}
    ) {
        val actual = _estado.value
        if (actual !is EventoDetalleUiState.Listo || mismoId(usuarioReportadoId, usuarioId)) {
            onResultado(false)
            return
        }
        viewModelScope.launch {
            val reporte = ReporteModeracion(
                id = java.util.UUID.randomUUID().toString(),
                reportadorId = usuarioId,
                reportadoId = usuarioReportadoId,
                tipo = TipoReporte.USUARIO,
                referenciaId = eventoId,
                motivo = motivo,
                descripcion = descripcion.trim().take(500).ifEmpty { null },
                creadoEn = System.currentTimeMillis()
            )
            val guardado = runCatching {
                repositorioReportes?.guardarReporte(
                    RepositorioReportesDeEspacio.ambitoEvento(eventoId), reporte
                ) == true
            }.getOrDefault(false)
            if (!guardado) {
                onResultado(false)
                return@launch
            }
            // Emitir antes de un posible bloqueo: el bloqueo purga los datos locales sobre esa persona.
            runCatching { emitirReporteEvento?.invoke(eventoId, reporte) }
            if (bloquearTambien) {
                runCatching { repositorioModeracion?.bloquearUsuario(usuarioReportadoId) }
            }
            onResultado(true)
        }
    }

    /** Descarta un reporte revisado por el organizador del evento. */
    fun descartarReporte(reporteId: String) {
        val actual = _estado.value
        if (actual !is EventoDetalleUiState.Listo || !actual.esCreador) return
        viewModelScope.launch {
            runCatching {
                repositorioReportes?.eliminarReporte(
                    RepositorioReportesDeEspacio.ambitoEvento(eventoId), reporteId
                )
            }
            cargar()
        }
    }

    /** Expulsa al participante reportado y cierra el reporte. */
    fun expulsarReportado(reporteId: String, participanteId: String) {
        val actual = _estado.value
        if (actual !is EventoDetalleUiState.Listo || !actual.puedeGestionar) return
        viewModelScope.launch {
            runCatching {
                repositorioEventos.expulsarParticipante(eventoId, participanteId)
            }.onSuccess {
                runCatching {
                    repositorioReportes?.eliminarReporte(
                        RepositorioReportesDeEspacio.ambitoEvento(eventoId), reporteId
                    )
                }
                cargar()
            }.onFailure(::mostrarError)
        }
    }

    fun eliminar(onEliminado: () -> Unit) {
        viewModelScope.launch {
            runCatching {
                repositorioEventos.eliminar(eventoId)
            }.onSuccess {
                onEliminado()
            }.onFailure(::mostrarError)
        }
    }
}
