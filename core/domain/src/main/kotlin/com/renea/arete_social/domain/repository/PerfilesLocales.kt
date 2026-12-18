package com.renea.arete_social.domain.repository

import com.renea.arete_social.domain.model.PublicacionPerfil
import com.renea.arete_social.domain.model.SnapshotPerfil
import com.renea.arete_social.domain.model.Usuario
import kotlinx.coroutines.flow.Flow

interface PerfilesLocales {
    fun obtener(usuarioId: String): Usuario?
    fun guardar(usuario: Usuario)
}

interface CopiasPerfilCercano {
    fun cuentaRecibidosActual(): String?
    fun recibido(duenoId: String): SnapshotPerfil?
    fun publicacionesRecibidas(autor: String, cuentaEsperada: String? = cuentaRecibidosActual()): List<PublicacionPerfil>
    fun observarRecibido(duenoId: String): Flow<SnapshotPerfil?>
    fun observarCambiosFotosBitacora(): Flow<Long>
}

enum class ResultadoConsultaPerfilCercano {
    Actualizado, SinDispositivos, SinRespuesta
}

fun interface ConsultarPerfilCercano {
    suspend fun consultar(usuarioId: String): ResultadoConsultaPerfilCercano
}
