package com.renea.arete_social.feature.ahorcado.ui

import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Fin

internal fun expresionDePartida(anterior: Estado, actual: Estado): String = when {
    actual.fin == Fin.RESUELTO -> "victory"
    actual.fin != null -> "defeat"
    anterior.objetivo != actual.objetivo || actual.turnos < anterior.turnos || actual.errores < anterior.errores -> "normal"
    actual.errores > anterior.errores -> "error"
    actual.acertadas.any { it !in anterior.acertadas } -> "correct"
    else -> "normal"
}

