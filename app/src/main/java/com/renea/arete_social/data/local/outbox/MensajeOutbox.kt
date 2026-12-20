package com.renea.arete_social.data.local.outbox

import com.renea.arete_social.domain.model.Mensaje
import com.renea.arete_social.domain.model.EstadoEntregaMensaje

enum class EstadoEnvioOutbox {
    PENDIENTE,
    ENVIANDO,
    ENVIADO,
    ACEPTADO_POR_ENLACE,
    PUBLICADO_POR_ENLACE,
    REPLICADO,
    ENTREGADO,
    REQUIERE_ATENCION
}

/**
 * Entidad de cola de salida local (Outbox Pattern).
 * Representa un mensaje pendiente de envío a la red Mesh.
 */
data class MensajeOutbox(
    val id: String,
    val chatId: String,
    val remitenteId: String,
    val destinatarioId: String? = null,
    val contenido: String,
    val timestamp: Long,
    val estado: EstadoEnvioOutbox = EstadoEnvioOutbox.PENDIENTE,
    val intentos: Int = 0,
    val cuentaLocal: String = ""
) {
    fun toDomain(): Mensaje = Mensaje(
        id = id,
        chatId = chatId,
        remitenteId = remitenteId,
        contenido = contenido,
        timestamp = timestamp,
        destinatarioId = destinatarioId,
        estadoEntrega = when (estado) {
            EstadoEnvioOutbox.PENDIENTE, EstadoEnvioOutbox.ENVIANDO -> EstadoEntregaMensaje.PENDIENTE
            EstadoEnvioOutbox.ACEPTADO_POR_ENLACE -> EstadoEntregaMensaje.ACEPTADO_POR_ENLACE
            EstadoEnvioOutbox.PUBLICADO_POR_ENLACE -> EstadoEntregaMensaje.PUBLICADO
            EstadoEnvioOutbox.REPLICADO -> EstadoEntregaMensaje.REPLICADO
            EstadoEnvioOutbox.ENVIADO -> EstadoEntregaMensaje.SIN_CONFIRMACION
            EstadoEnvioOutbox.ENTREGADO -> EstadoEntregaMensaje.ENTREGADO
            EstadoEnvioOutbox.REQUIERE_ATENCION -> EstadoEntregaMensaje.REQUIERE_ATENCION
        }
    )
}
