package com.renea.arete_social.domain.repository

import com.renea.arete_social.domain.model.ReporteModeracion
import kotlinx.coroutines.flow.Flow

interface SincronizacionComunidades {
    val cambiosDelListado: Flow<Unit>
    fun cambiosDelDetalle(comunidadId: String): Flow<Unit>
    fun solicitarDescubrimientoComunidades()
    fun anunciarMiembrosYPublicaciones(comunidadId: String)
    fun emitirReporteComunidad(communityIdHex: String, reporte: ReporteModeracion)
}
