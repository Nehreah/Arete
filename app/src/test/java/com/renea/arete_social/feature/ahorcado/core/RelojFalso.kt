package com.renea.arete_social.feature.ahorcado.core

/** Reloj controlado por la prueba: el tiempo solo avanza cuando se le ordena. */
class RelojFalso(var ahora: Long = 0L) : Reloj {
    override fun ahoraMs(): Long = ahora

    fun avanzar(ms: Long) {
        ahora += ms
    }
}
