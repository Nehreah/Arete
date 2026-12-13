package com.renea.arete_social.feature.eventos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renea.arete_social.domain.repository.RepositorioEventos
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class EventoDetalleViewModel(
    private val repositorioEventos: RepositorioEventos,
    private val eventoId: String,
    val usuarioId: String,
    private val resolverIdentidad: com.renea.arete_social.domain.repository.ResolverIdentidad? = null
) : ViewModel() {

    private fun mismoId(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        if (a.equals(b, ignoreCase = true)) return true
        return resolverIdentidad?.mismoUsuario(a, b) == true
    }

    private val _estado = MutableStateFlow<EventoDetalleUiState>(EventoDetalleUiState.Cargando)
    val estado: StateFlow<EventoDetalleUiState> = _estado.asStateFlow()

    init {
        viewModelScope.launch { cargar() }
        viewModelScope.launch { repositorioEventos.eventosActualizados.collect { cargar() } }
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
        _estado.value = EventoDetalleUiState.Listo(
            evento = evento,
            uniendose = false,
            participantesConRoles = participantesConRoles,
            puedeGestionar = esCreador && !evento.cancelado,
            esCreador = esCreador,
            asistenciaElegida = evento.asistenciaElegida(evento.participantesIds.any { mismoId(it, usuarioId) })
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
