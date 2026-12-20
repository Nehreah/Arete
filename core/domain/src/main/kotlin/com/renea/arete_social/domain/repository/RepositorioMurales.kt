package com.renea.arete_social.domain.repository

import com.renea.arete_social.domain.model.CambioFotoPublicacion
import com.renea.arete_social.domain.model.PublicacionMural
import kotlinx.coroutines.flow.Flow

interface RepositorioMurales {
    suspend fun listar(comunidadId: String? = null): List<PublicacionMural>
    fun observar(comunidadId: String?): Flow<List<PublicacionMural>>
    suspend fun publicarTexto(autorId: String, autorNombre: String, texto: String, comunidadId: String?)
    suspend fun publicarFoto(autorId: String, autorNombre: String, jpeg: ByteArray, comunidadId: String?, texto: String = "")
    suspend fun editar(comunidadId: String, publicacionId: String, autorId: String, texto: String, foto: CambioFotoPublicacion)
    suspend fun retirar(comunidadId: String, publicacionId: String, autorId: String)
    suspend fun descargarFoto(comunidadId: String, publicacionId: String, revision: Long): Boolean
}
