package com.renea.arete_social.data.local.perfil

import android.util.Base64
import com.renea.arete_social.domain.model.PublicacionPerfil
import com.renea.arete_social.domain.repository.RepositorioPublicacionesPerfil
import com.renea.arete_social.feature.auth.GestorPerfilEfemero

class RepositorioPublicacionesPerfilLocal : RepositorioPublicacionesPerfil {

    override val disponibleEnServidor: Boolean = false

    override suspend fun listar(autorId: String): List<PublicacionPerfil> {
        return GestorPerfilEfemero.publicaciones.value.filter { it.usuarioId == autorId && it.estaVigenteSemanal() }
    }

    override suspend fun publicarTexto(
        autorId: String,
        autorNombre: String,
        texto: String,
        id: String
    ): PublicacionPerfil {
        return GestorPerfilEfemero.agregarPublicacionTexto(autorId, autorNombre, texto, id)
            ?: error("No se pudo guardar la nota.")
    }

    override suspend fun publicarFoto(
        autorId: String,
        autorNombre: String,
        jpegBytes: ByteArray,
        id: String
    ): PublicacionPerfil {
        val b64 = "data:image/jpeg;base64," + Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        return GestorPerfilEfemero.agregarPublicacionFoto(autorId, autorNombre, b64, id)
            ?: error("No se pudo guardar la foto.")
    }

    override suspend fun eliminar(publicacion: PublicacionPerfil) {
        check(GestorPerfilEfemero.eliminarPublicacion(publicacion.id, publicacion.usuarioId)) {
            "No se pudo eliminar la publicación."
        }
    }

    override suspend fun definirLike(publicacionId: String, miId: String, darLike: Boolean) {
        GestorPerfilEfemero.toggleLike(publicacionId, miId)
    }

    override suspend fun limpiarVencidasPropias(autorId: String) {
        check(GestorPerfilEfemero.depurarVencidas(autorId)) { "No se pudieron limpiar las publicaciones vencidas." }
    }
}
