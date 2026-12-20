package com.renea.arete_social.data.local.encuentros

import com.renea.arete_social.domain.model.EncuentroRemoto
import com.renea.arete_social.domain.model.EstadoEncuentro
import com.renea.arete_social.domain.model.Ubicacion
import com.renea.arete_social.domain.repository.RepositorioEncuentros
import java.util.concurrent.ConcurrentHashMap

class RepositorioEncuentrosLocal(
    private val esUsuarioBloqueado: (String) -> Boolean = { false },
    private val miUsuarioIdProveedor: () -> String?
) : RepositorioEncuentros {

    private val encuentros = ConcurrentHashMap<String, EncuentroRemoto>()
    private val ubicaciones = ConcurrentHashMap<String, ConcurrentHashMap<String, Ubicacion>>()

    private fun otroParticipante(encuentro: EncuentroRemoto): String? {
        val mi = miUsuarioIdProveedor()
        return if (mi == null) encuentro.invitadoId else if (encuentro.solicitanteId == mi) encuentro.invitadoId else encuentro.solicitanteId
    }

    private fun esVisible(encuentro: EncuentroRemoto): Boolean =
        !esUsuarioBloqueado(encuentro.solicitanteId) && !esUsuarioBloqueado(encuentro.invitadoId)

    override suspend fun solicitar(amigoId: String, encuentroId: String) {
        if (esUsuarioBloqueado(amigoId)) return
        val miId = miUsuarioIdProveedor() ?: "yo"
        val ahora = System.currentTimeMillis()
        val remoto = EncuentroRemoto(
            id = encuentroId,
            solicitanteId = miId,
            invitadoId = amigoId,
            estado = EstadoEncuentro.PENDIENTE,
            expiraEnMillis = ahora + 10 * 60 * 1000L,
            creadoEnMillis = ahora
        )
        encuentros.putIfAbsent(encuentroId, remoto)
    }

    override suspend fun responder(encuentroId: String, acepta: Boolean): EstadoEncuentro {
        val actual = encuentros[encuentroId]?.takeIf(::esVisible) ?: return EstadoEncuentro.EXPIRADO
        val nuevoEstado = if (acepta) EstadoEncuentro.ACTIVO else EstadoEncuentro.RECHAZADO
        val ahora = System.currentTimeMillis()
        val actualizado = actual.copy(
            estado = nuevoEstado,
            expiraEnMillis = if (acepta) ahora + 60 * 60 * 1000L else actual.expiraEnMillis
        )
        encuentros[encuentroId] = actualizado
        return nuevoEstado
    }

    override suspend fun terminar(encuentroId: String) {
        val actual = encuentros[encuentroId] ?: return
        encuentros[encuentroId] = actual.copy(estado = EstadoEncuentro.TERMINADO)
        ubicaciones.remove(encuentroId)
    }

    override suspend fun publicarUbicacion(encuentroId: String, ubicacion: Ubicacion) {
        val miId = miUsuarioIdProveedor() ?: "yo"
        val mapa = ubicaciones.getOrPut(encuentroId) { ConcurrentHashMap() }
        mapa[miId] = ubicacion
    }

    override suspend fun obtenerAbiertos(): List<EncuentroRemoto> {
        val miId = miUsuarioIdProveedor() ?: return emptyList()
        val ahora = System.currentTimeMillis()
        return encuentros.values.filter {
            esVisible(it) &&
            (it.solicitanteId == miId || it.invitadoId == miId) &&
            (it.estado == EstadoEncuentro.PENDIENTE || it.estado == EstadoEncuentro.ACTIVO) &&
            it.expiraEnMillis > ahora
        }
    }

    override suspend fun obtener(encuentroId: String): EncuentroRemoto? =
        encuentros[encuentroId]?.takeIf(::esVisible)

    override suspend fun ubicacionDe(encuentroId: String, usuarioId: String): Ubicacion? {
        if (esUsuarioBloqueado(usuarioId)) return null
        val encuentro = encuentros[encuentroId]?.takeIf(::esVisible)
        if (encuentro != null && esUsuarioBloqueado(otroParticipante(encuentro) ?: "")) return null
        return ubicaciones[encuentroId]?.get(usuarioId)
    }

    /** Borra de este dispositivo los encuentros y ubicaciones compartidas con un bloqueado. */
    fun purgarDatosDeUsuario(esMismoUsuario: (String) -> Boolean): Int {
        val ids = encuentros.values.filter {
            esMismoUsuario(it.solicitanteId) || esMismoUsuario(it.invitadoId)
        }.map { it.id }
        if (ids.isEmpty()) return 0
        ids.forEach { id ->
            encuentros.remove(id)
            ubicaciones.remove(id)
        }
        return ids.size
    }
}
