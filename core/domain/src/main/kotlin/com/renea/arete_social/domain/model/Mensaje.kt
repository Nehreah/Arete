package com.renea.arete_social.domain.model

enum class EstadoEntregaMensaje {
    PENDIENTE, ACEPTADO_POR_ENLACE, PUBLICADO, REPLICADO, ENTREGADO, SIN_CONFIRMACION, REQUIERE_ATENCION
}

data class Mensaje(
    val id: String = "",
    val chatId: String = "",
    val remitenteId: String = "",
    val contenido: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val destinatarioId: String? = null,
    val estadoEntrega: EstadoEntregaMensaje? = null
)
