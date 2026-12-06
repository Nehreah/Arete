package com.renea.arete_social.feature.ahorcado.core

/** Una jugada es una letra o un intento de palabra completa (acierte o falle). */
sealed interface Jugada {
    data class Letra(val c: Char) : Jugada

    data class Completa(val texto: String) : Jugada

    /** Solo cooperativo: el jugador con el turno no jugó a tiempo. Cuenta como un error. */
    data object TiempoAgotado : Jugada
}
