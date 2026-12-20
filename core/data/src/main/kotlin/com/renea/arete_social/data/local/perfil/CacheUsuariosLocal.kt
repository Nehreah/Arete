package com.renea.arete_social.data.local.perfil

import android.content.SharedPreferences
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.domain.model.Usuario
import com.renea.arete_social.domain.repository.PerfilesLocales
import kotlinx.serialization.json.Json

/**
 * Persistencia y caché local de perfiles de usuario (propio y de amigos/contactos).
 * Guarda perfiles localmente en SharedPreferences sin dependencia de backend externo.
 */
class CacheUsuariosLocal(
    private val prefs: SharedPreferences?,
    private val reloj: () -> Long = System::currentTimeMillis,
    private val esUsuarioBloqueado: (String) -> Boolean = { false }
) : PerfilesLocales {
    companion object {
        private const val PREFIJO_USUARIO = "usr_"
        private const val CLAVE_ORDEN = "usuarios_cacheados_orden"
        const val MAX_USUARIOS_CACHE = 150
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val disponible: Boolean get() = prefs != null

    @Synchronized
    override fun guardar(usuario: Usuario) {
        val prefs = prefs ?: return
        if (usuario.id.isBlank() || esUsuarioBloqueado(usuario.id)) return
        val fotoLimpia = AlmacenMediaPerfil.migrarSiEsDataUrl(usuario.foto, esAvatar = true)
        val portadaLimpia = AlmacenMediaPerfil.migrarSiEsDataUrl(usuario.portada, esAvatar = false)
        val usuarioAjustado = usuario.copy(foto = fotoLimpia, portada = portadaLimpia)

        val texto = runCatching { json.encodeToString(Usuario.serializer(), usuarioAjustado) }.getOrNull() ?: return
        val clave = PREFIJO_USUARIO + usuario.id

        val ordenPrevio = prefs.getString(CLAVE_ORDEN, "").orEmpty()
            .split(',')
            .filter { it.isNotBlank() && it != usuario.id }
        val nuevoOrden = (listOf(usuario.id) + ordenPrevio).take(MAX_USUARIOS_CACHE)

        val editor = prefs.edit()
        editor.putString(clave, texto)
        editor.putString(CLAVE_ORDEN, nuevoOrden.joinToString(","))

        val expulsados = ordenPrevio.drop(MAX_USUARIOS_CACHE - 1)
        for (idViejo in expulsados) {
            editor.remove(PREFIJO_USUARIO + idViejo)
        }
        editor.apply()
    }

    override fun obtener(usuarioId: String): Usuario? {
        if (usuarioId.isBlank() || esUsuarioBloqueado(usuarioId)) return null
        val texto = prefs?.getString(PREFIJO_USUARIO + usuarioId, null) ?: return null
        val usuario = runCatching {
            json.decodeFromString(Usuario.serializer(), texto)
        }.getOrNull() ?: return null

        val fotoLimpia = AlmacenMediaPerfil.migrarSiEsDataUrl(usuario.foto, esAvatar = true)
        val portadaLimpia = AlmacenMediaPerfil.migrarSiEsDataUrl(usuario.portada, esAvatar = false)
        return usuario.copy(foto = fotoLimpia, portada = portadaLimpia)
    }

    @Synchronized
    fun guardarTodos(usuarios: List<Usuario>) {
        usuarios.forEach { guardar(it) }
    }

    @Synchronized
    fun eliminar(usuarioId: String) {
        val prefs = prefs ?: return
        val clave = PREFIJO_USUARIO + usuarioId
        val orden = prefs.getString(CLAVE_ORDEN, "").orEmpty()
            .split(',')
            .filter { it.isNotBlank() && it != usuarioId }
        prefs.edit()
            .remove(clave)
            .putString(CLAVE_ORDEN, orden.joinToString(","))
            .apply()
    }

    /** Borra de la caché todos los perfiles que coincidan con [esMismoUsuario]. */
    @Synchronized
    fun eliminarCoincidentes(esMismoUsuario: (String) -> Boolean): Int {
        val prefs = prefs ?: return 0
        val claves = clavesCoincidentes(esMismoUsuario)
        if (claves.isEmpty()) return 0
        val idsBorrados = claves.mapTo(mutableSetOf()) { it.removePrefix(PREFIJO_USUARIO) }
        val orden = prefs.getString(CLAVE_ORDEN, "").orEmpty()
            .split(',')
            .filter { it.isNotBlank() && it !in idsBorrados }
        val editor = prefs.edit()
        claves.forEach(editor::remove)
        editor.putString(CLAVE_ORDEN, orden.joinToString(",")).apply()
        return claves.size
    }

    @Synchronized
    fun idsCoincidentes(esMismoUsuario: (String) -> Boolean): Set<String> =
        clavesCoincidentes(esMismoUsuario)
            .mapTo(mutableSetOf()) { it.removePrefix(PREFIJO_USUARIO) }

    private fun clavesCoincidentes(esMismoUsuario: (String) -> Boolean): List<String> =
        prefs?.all?.keys.orEmpty()
            .filter { it.startsWith(PREFIJO_USUARIO) }
            .filter { clave ->
                val id = clave.removePrefix(PREFIJO_USUARIO)
                id.isNotBlank() && esMismoUsuario(id)
            }

    @Synchronized
    fun limpiar() {
        prefs?.edit()?.clear()?.apply()
    }
}
