package com.renea.arete_social.feature.ahorcado.core

/** 0x9E3779B9 como Int con signo: sustituye a la semilla 0 (el xorshift se quedaría en 0). */
private const val SEMILLA_CERO = -1640531527

/**
 * xorshift de 32 bits propio: no se usa java.util.Random ni kotlin.random porque su
 * secuencia no está garantizada entre versiones y los dos teléfonos deben coincidir.
 */
class Xorshift32(seed: Int) {
    private var s = if (seed == 0) SEMILLA_CERO else seed

    fun next(): Int {
        s = s xor (s shl 13)
        s = s xor (s ushr 17)
        s = s xor (s shl 5)
        return s
    }
}

/**
 * Índice en `0 until tamano` derivado de la semilla. Solo cuentan los 32 bits bajos de la semilla.
 * La Fase 2 lo usará sobre la lista de entradas ordenada por id para elegir el texto.
 */
fun indiceDesdeSemilla(seed: Long, tamano: Int): Int {
    require(tamano > 0) { "tamano debe ser positivo" }
    val r = Xorshift32(seed.toInt()).also { it.next() }
    return (r.next() and Int.MAX_VALUE) % tamano
}

/** Cooperativo: quién empieza, sin mensaje extra. */
fun empiezaAnfitrion(seed: Long): Boolean = (seed and 1L) == 0L
