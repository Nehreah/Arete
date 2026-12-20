package com.renea.arete_social.feature.juegos

@JvmInline
value class JuegoMichiId(val valor: String)

object JuegosMichiIds {
    val Snake = JuegoMichiId("snake")
    val Ahorcado = JuegoMichiId("ahorcado")
}
