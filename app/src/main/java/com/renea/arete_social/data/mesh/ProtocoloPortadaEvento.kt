package com.renea.arete_social.data.mesh

import kotlinx.serialization.Serializable

internal object ProtocoloPortadaEvento {
    const val SOLICITUD = "EVT_COVER_REQ:"
    const val TRAMO = "EVT_COVER_CHUNK:"
    const val BYTES_POR_TRAMO = 3_000
    const val MAX_BYTES = 200 * 1024
    private val hashSha256 = Regex("[0-9a-f]{64}")

    @Serializable
    data class Referencia(val evento: String, val version: Long, val hash: String) {
        fun esValida(): Boolean = evento.isNotBlank() && evento.length <= 128 && version > 0 && hashSha256.matches(hash)
    }

    @Serializable
    data class Solicitud(val referencia: Referencia, val indice: Int)

    @Serializable
    data class Tramo(val referencia: Referencia, val indice: Int, val tamano: Int, val base64: String)

    fun bytesDelTramo(indice: Int, tamano: Int): Int? {
        if (tamano !in 1..MAX_BYTES || indice !in 0..(tamano - 1) / BYTES_POR_TRAMO) return null
        return minOf(BYTES_POR_TRAMO, tamano - indice * BYTES_POR_TRAMO)
    }
}
