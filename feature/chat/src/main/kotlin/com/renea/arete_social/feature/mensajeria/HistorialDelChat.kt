package com.renea.arete_social.feature.mensajeria

import com.renea.arete_social.domain.model.Mensaje
import kotlin.math.abs

/** Estado de una conversación, confinado al mismo hilo que su ViewModel. */
internal class HistorialDelChat(private val usuarioId: String) {
    private var observados = emptyList<Mensaje>()
    private val pendientes = mutableMapOf<String, Mensaje>()

    val tieneMensajesObservados: Boolean get() = observados.isNotEmpty()

    fun actualizarObservados(mensajes: List<Mensaje>) {
        observados = mensajes
        val idsObservados = mensajes.mapTo(mutableSetOf()) { it.id }
        pendientes.keys.removeAll(idsObservados)
    }

    fun agregarPendiente(mensaje: Mensaje) {
        pendientes[mensaje.id] = mensaje
    }

    fun terminarEnvio(idPendiente: String, guardado: Mensaje?) {
        pendientes.remove(idPendiente)
        if (guardado != null && observados.none { it.id == guardado.id }) {
            agregarPendiente(guardado)
        }
    }

    fun eliminarPropio(id: String) {
        pendientes.remove(id)
        observados = observados.filterNot { it.id == id && it.remitenteId == usuarioId }
    }

    fun vaciar() {
        pendientes.clear()
        observados = emptyList()
    }

    fun mensajesVisibles(): List<Mensaje> {
        val idsObservados = observados.mapTo(mutableSetOf()) { it.id }
        val soloPendientes = pendientes.values.filter { pendiente ->
            pendiente.id !in idsObservados && observados.none { observado ->
                observado.remitenteId == pendiente.remitenteId &&
                    observado.contenido == pendiente.contenido &&
                    abs(observado.timestamp - pendiente.timestamp) < 5_000L
            }
        }
        return (observados + soloPendientes)
            .distinctBy { it.remitenteId to it.id }
            .sortedBy { it.timestamp }
    }
}
