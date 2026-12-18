package com.renea.arete_social.feature.ahorcado.core

/**
 * Estrellas proporcionales al tope de errores del nivel.
 * 1: completar el texto. 2: errores <= tope / 2 (división entera).
 * 3: errores <= tope / 4 (mínimo 1) y más de la mitad del tiempo sobrante.
 */
fun estrellas(e: Estado, maxErrores: Int, restanteMs: Long, totalMs: Long): Int {
    if (e.fin != Fin.RESUELTO) return 0
    val para3 = (maxErrores / 4).coerceAtLeast(1)
    val para2 = maxErrores / 2
    return when {
        e.errores <= para3 && restanteMs * 2 > totalMs -> 3
        e.errores <= para2 -> 2
        else -> 1
    }
}
