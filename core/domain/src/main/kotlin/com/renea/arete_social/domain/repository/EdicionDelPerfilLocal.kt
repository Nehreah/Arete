package com.renea.arete_social.domain.repository

import com.renea.arete_social.domain.model.PublicacionPerfil
import com.renea.arete_social.domain.model.Usuario
import kotlinx.coroutines.flow.Flow

interface CopiaDelPerfilPropio {
    fun actualizarMisEstados(miId: String, publicaciones: List<PublicacionPerfil>): Boolean
    fun actualizarPerfilPropio(miId: String, usuario: Usuario, fotoHash: String?, portadaHash: String?)
}

interface MediosDelPerfil {
    fun obtenerOGenerarHashMiniatura(rutaArchivo: String, esAvatar: Boolean): String?
    fun guardarRutaImagen(bytes: ByteArray, esAvatar: Boolean, extension: String): String
}

interface CambiosChatsDirectos {
    val outboxCambios: Flow<Long>
    suspend fun obtenerChatsDirectosConTimestamp(miId: String): Map<String, Long>
}
