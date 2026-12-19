package com.renea.arete_social.feature.comunidades

import com.renea.arete_social.domain.model.RolComunidad
import com.renea.arete_social.domain.model.Comunidad
import com.renea.arete_social.domain.model.Evento
import com.renea.arete_social.domain.model.ArchivoComunidad
import com.renea.arete_social.domain.model.PublicacionMuro
import com.renea.arete_social.domain.model.ReporteModeracion
import kotlinx.serialization.Serializable

@Serializable
data class MiembroComunidad(
    val id: String = "",
    val nombre: String = "",
    val rol: String = "Miembro",
    val online: Boolean = false,
    val avatarEmoji: String = "👤",
    val fotoUrl: String? = null
)

data class EventoComunidad(
    val id: String = "",
    val titulo: String = "",
    val fecha: String = "",
    val ubicacion: String = "",
    val descripcion: String = "",
    val asistentes: Int = 0,
    val asistire: Boolean = false,
    val latitud: Double? = null,
    val longitud: Double? = null,
    val eventoReal: Evento? = null,
    val puedeCambiarAsistencia: Boolean = true
)

sealed interface ComunidadDetalleUiState {
    data object Cargando : ComunidadDetalleUiState
    data class Listo(
        val comunidad: Comunidad,
        val uniendose: Boolean = false,
        val esMiembro: Boolean = false,
        val publicando: Boolean = false,
        val miRol: String = "MIEMBRO",
        val notificacionesSilenciadas: Boolean = false,
        val publicaciones: List<PublicacionMuro> = emptyList(),
        val miembros: List<MiembroComunidad> = emptyList(),
        val eventos: List<EventoComunidad> = emptyList(),
        val archivos: List<ArchivoComunidad> = emptyList(),
        /** IDs (IK hex) de personas que solicitaron unirse y esperan aprobación. Solo visible para líder/admin. */
        val solicitudesPendientes: List<String> = emptyList(),
        /** true cuando el propio usuario envió solicitud de membresía pero aún no fue aprobado. */
        val solicitudEnviada: Boolean = false,
        /** Amistades elegibles para invitar a esta comunidad privada. */
        val contactosInvitables: List<MiembroComunidad> = emptyList(),
        /** Reportes de miembros visibles solo para administradores y moderadores de la comunidad. */
        val reportes: List<ReporteModeracion> = emptyList()
    ) : ComunidadDetalleUiState {
        val esLider: Boolean get() = RolComunidad.desdeCodigo(miRol).esLiderODueno()
        val esModerador: Boolean get() = RolComunidad.desdeCodigo(miRol) == RolComunidad.MODERATOR || RolComunidad.desdeCodigo(miRol) == RolComunidad.ADMIN
        val puedeGestionar: Boolean get() = RolComunidad.desdeCodigo(miRol).puedeGestionar()
        val puedeRevisarReportes: Boolean get() = puedeGestionar || RolComunidad.desdeCodigo(miRol) == RolComunidad.MODERATOR
        val puedeCrearEventos: Boolean get() = RolComunidad.desdeCodigo(miRol).puedeCrearEventos()
    }
    data class Error(val mensaje: String) : ComunidadDetalleUiState
}
