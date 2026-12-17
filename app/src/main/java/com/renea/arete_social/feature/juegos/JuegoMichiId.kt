package com.renea.arete_social.feature.juegos

@JvmInline
internal value class JuegoMichiId(val valor: String)

internal object JuegosMichiIds {
    val Snake = JuegoMichiId("snake")
    val Ahorcado = JuegoMichiId("ahorcado")
}
