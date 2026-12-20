package com.renea.arete_social.feature.eventos

import com.renea.arete_social.domain.model.Evento
import com.renea.arete_social.domain.model.ReporteModeracion

sealed interface EventoDetalleUiState {
    data object Cargando : EventoDetalleUiState
    data class Listo(
        val evento: Evento,
        val uniendose: Boolean = false,
        val participantesConRoles: List<com.renea.arete_social.domain.model.ParticipanteEvento> = emptyList(),
        val puedeGestionar: Boolean = false,
        val esCreador: Boolean = false,
        val errorAccion: String? = null,
        val asistenciaElegida: Boolean = false,
        /** Reportes de participantes visibles solo para el organizador del evento. */
        val reportes: List<ReporteModeracion> = emptyList()
    ) : EventoDetalleUiState
    data class Error(val mensaje: String) : EventoDetalleUiState
}
