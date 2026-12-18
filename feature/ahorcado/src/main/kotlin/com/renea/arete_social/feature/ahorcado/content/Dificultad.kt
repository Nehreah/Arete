package com.renea.arete_social.feature.ahorcado.content

/**
 * Dificultad del modo libre: decide de qué bolsa sale el texto.
 * Fácil usa la bolsa P1 (palabras comunes) y normal la P2 (menos frecuentes). Las tres de cultura pop
 * (anime, personajes, películas y series) suben por lo conocidos que son: muy conocidos, conocidos y para fans.
 * El nombre del enum se guarda en la partida y en las preferencias: no lo cambies.
 */
enum class Dificultad(val bolsa: Bolsa, val titulo: String, private val detalleFijo: String? = null) {
    FACIL(Bolsa.P1, "Fácil"),
    NORMAL(Bolsa.P2, "Normal"),
    CULTURA_FACIL(Bolsa.C1, "Cultura pop · Muy conocida", "Anime, personajes, películas y series que casi todos reconocen"),
    CULTURA_NORMAL(Bolsa.C2, "Cultura pop · Conocida", "Títulos y personajes que conocen los aficionados"),
    CULTURA_DIFICIL(Bolsa.C3, "Cultura pop · Para fans", "Joyas y nombres de nicho: solo para fans de verdad");

    /** Texto corto para el menú; en las palabras el rango sale de la bolsa para que nunca se desincronice. */
    val detalle: String get() = detalleFijo ?: "Palabras de ${bolsa.largoMin} a ${bolsa.largoMax} letras"

    companion object {
        fun desdeNombre(nombre: String?): Dificultad? = entries.firstOrNull { it.name == nombre }
    }
}
