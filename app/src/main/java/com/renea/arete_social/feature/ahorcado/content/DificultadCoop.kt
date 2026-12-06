package com.renea.arete_social.feature.ahorcado.content

/**
 * Niveles de dificultad del cooperativo cercano: usan las bolsas de frases F1, F2 y F3
 * con tiempos totales de 5, 6 y 8 minutos respectivamente.
 */
enum class DificultadCoop(
    val bolsa: Bolsa,
    val titulo: String,
    val detalle: String
) {
    FACIL(Bolsa.F1, "Fácil", "Refranes conocidos · 5 min"),
    MEDIO(Bolsa.F2, "Medio", "Refranes y canciones tradicionales · 6 min"),
    DIFICIL(Bolsa.F3, "Difícil", "Fragmentos de dominio público · 8 min")
}
