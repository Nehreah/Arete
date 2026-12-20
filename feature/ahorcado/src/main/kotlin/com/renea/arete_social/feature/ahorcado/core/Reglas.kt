package com.renea.arete_social.feature.ahorcado.core

/**
 * Reglas de una partida individual o de duelo (un solo contador de errores).
 *
 * El núcleo no mide el tiempo: [tiempoTotalMs] es un dato que quien aloja la partida
 * entrega a un [Cronometro]. Los valores por defecto son el punto de partida del plan
 * y pasarán a `AhorcadoBalance` cuando se cierre la Fase 0.
 */
data class Reglas(
    val maxErrores: Int = 6,
    val tiempoTotalMs: Long = 120_000
) {
    init {
        require(maxErrores > 0) { "maxErrores debe ser positivo" }
        require(tiempoTotalMs > 0) { "tiempoTotalMs debe ser positivo" }
    }
}

/** Reglas del cooperativo: el tope de errores es por jugador y hay tiempo por turno. */
data class ReglasCoop(
    val erroresPorJugador: Int = 4,
    val tiempoTurnoMs: Long = 20_000,
    val tiempoTotalMs: Long
) {
    init {
        require(erroresPorJugador > 0) { "erroresPorJugador debe ser positivo" }
        require(tiempoTurnoMs > 0) { "tiempoTurnoMs debe ser positivo" }
        require(tiempoTotalMs > 0) { "tiempoTotalMs debe ser positivo" }
    }
}
