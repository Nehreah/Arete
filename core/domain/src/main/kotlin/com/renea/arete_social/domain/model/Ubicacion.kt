package com.renea.arete_social.domain.model

import kotlinx.serialization.Serializable

/**
 * Coordenada geográfica con marca de tiempo. Se usa tanto para la posición de un [Usuario]
 * como para la posición fija de un [Lugar] o un [Evento].
 *
 * @param precisionMetros Radio de incertidumbre del GPS en metros (campo `accuracy` de
 *   `android.location.Location`). Null cuando no se conoce (ubicación de red, posición de un
 *   lugar/evento, o ubicación de otro usuario).
 */
@Serializable
data class Ubicacion(
    val latitud: Double,
    val longitud: Double,
    val timestamp: Long = System.currentTimeMillis(),
    val precisionMetros: Float? = null
) {
    fun esPosicionReciente(ahora: Long = System.currentTimeMillis()): Boolean =
        timestamp in (ahora - VIGENCIA_POSICION_MS)..ahora

    companion object {
        const val VIGENCIA_POSICION_MS = 120_000L
    }
}

fun coordenadasValidas(latitud: Double?, longitud: Double?): Boolean =
    latitud != null && latitud in -90.0..90.0 && longitud != null && longitud in -180.0..180.0
