package com.renea.arete_social.feature.mensajeria

import com.renea.arete_social.domain.repository.RepositorioUsuarios
import com.renea.arete_social.domain.repository.ResolverPerfiles

/** Conserva nombres y fotos en el ámbito de un chat y limita los reintentos tras un fallo. */
internal class PerfilesDelChat(
    private val usuarios: RepositorioUsuarios,
    private val directorio: ResolverPerfiles?,
    private val reloj: () -> Long = System::currentTimeMillis
) {
    private val nombres = mutableMapOf<String, String>()
    private val fotos = mutableMapOf<String, String?>()
    private val consultasFallidas = mutableMapOf<String, Long>()

    fun recordar(id: String, nombre: String?, foto: String?) {
        if (nombre != null) nombres[id] = nombre
        fotos[id] = foto
    }

    suspend fun nombreDe(id: String): String {
        cargar(id)
        return nombres[id] ?: directorio?.resolverNombre(id) ?: "Alguien"
    }

    suspend fun fotoDe(id: String): String? {
        cargar(id)
        return fotos[id] ?: directorio?.resolverFoto(id)
    }

    private suspend fun cargar(id: String) {
        if (nombres.containsKey(id) && fotos.containsKey(id)) return
        val ultimoFallo = consultasFallidas[id]
        if (ultimoFallo != null && reloj() - ultimoFallo < REINTENTO_PERFIL_MS) return

        val perfil = directorio?.obtenerPerfil(id)
        if (perfil != null && perfil.nombre.isNotBlank() && perfil.nombre != "Alguien") {
            consultasFallidas.remove(id)
            recordar(id, perfil.nombre, perfil.foto)
            return
        }

        val usuario = runCatching { usuarios.obtenerPorId(id) }.getOrNull()
        if (usuario != null && usuario.nombre.isNotBlank()) {
            consultasFallidas.remove(id)
            recordar(id, usuario.nombre, usuario.foto)
            directorio?.registrarInteraccionMensaje(id, usuario.nombre, usuario.foto)
            return
        }

        val nombreResuelto = directorio?.resolverNombre(id)
        if (nombreResuelto != null && nombreResuelto != "Alguien") {
            consultasFallidas.remove(id)
            nombres[id] = nombreResuelto
            fotos[id] = directorio.resolverFoto(id)
            return
        }

        consultasFallidas[id] = reloj()
    }

    private companion object {
        const val REINTENTO_PERFIL_MS = 30_000L
    }
}
