package com.renea.arete_social.feature.ahorcado.content

/**
 * Bolsas de contenido del plan v2. Cada una fija su largo máximo (en caracteres del texto
 * completo, con espacios y signos) y la meta de entradas por bolsa.
 */
enum class Bolsa(val largoMin: Int, val largoMax: Int, val meta: Int) {
    P1(largoMin = 4, largoMax = 6, meta = 60),
    P2(largoMin = 6, largoMax = 9, meta = 60),
    F1(largoMin = 1, largoMax = 40, meta = 30),
    F2(largoMin = 1, largoMax = 55, meta = 60),
    F3(largoMin = 1, largoMax = 75, meta = 60),

    /**
     * Cultura general (anime, personajes, películas y series), por lo conocidos que son:
     * C1 = los que casi todo el mundo reconoce, C2 = conocidos, C3 = para fans. Solo títulos y nombres
     * (no hay letras, guiones ni citas de las obras), así que no hay texto con derechos de autor.
     */
    C1(largoMin = 1, largoMax = 30, meta = 30),
    C2(largoMin = 1, largoMax = 40, meta = 30),
    C3(largoMin = 1, largoMax = 50, meta = 30);

    /** Las bolsas de palabras sueltas viven en palabras.json; las de frases, en frases.json. */
    val esPalabra: Boolean get() = this == P1 || this == P2

    /** Las de cultura general viven en cultura.json. */
    val esCultura: Boolean get() = this == C1 || this == C2 || this == C3
}

/**
 * Un texto jugable. [id] es estable entre versiones de la app (la campaña y el duelo
 * apuntan a él), [fuente] es obligatoria (derechos de autor) y [categoria] es la pista visible.
 */
data class Entrada(
    val id: String,
    val texto: String,
    val bolsa: Bolsa,
    val fuente: String,
    val categoria: String
)
