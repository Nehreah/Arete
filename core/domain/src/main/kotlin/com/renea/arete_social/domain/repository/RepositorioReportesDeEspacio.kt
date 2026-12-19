package com.renea.arete_social.domain.repository

import com.renea.arete_social.domain.model.ReporteModeracion
import kotlinx.coroutines.flow.Flow

interface RepositorioReportesDeEspacio {
    fun listarReportes(ambitoId: String): List<ReporteModeracion>
    fun observarReportes(ambitoId: String): Flow<List<ReporteModeracion>>
    fun guardarReporte(ambitoId: String, reporte: ReporteModeracion): Boolean
    fun eliminarReporte(ambitoId: String, reporteId: String): Boolean

    companion object {
        fun ambitoComunidad(comunidadId: String): String = "comunidad:$comunidadId"
        fun ambitoEvento(eventoId: String): String = "evento:$eventoId"
    }
}
