package com.renea.arete_social.feature.ahorcado.campaign

import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance

/** Estrellas como texto: llenas y vacías se distinguen por la forma, no solo por el color. */
fun textoEstrellas(n: Int, max: Int = AhorcadoBalance.MAX_ESTRELLAS): String {
    val llenas = n.coerceIn(0, max)
    return "★".repeat(llenas) + "☆".repeat(max - llenas)
}

/** «Mundo 2 · Callejero · Nivel 3» o «Mundo 2 · Callejero · Jefe». */
fun NivelSpec.etiqueta(): String =
    "Mundo $mundo · ${infoMundo.titulo} · " + if (esJefe) "Jefe" else "Nivel $numero"

/**
 * Cuántos errores se admiten para cada estrella. Es la misma regla de `estrellas()` del núcleo
 * (una prueba comprueba que no se desincronicen); aquí solo sirve para explicarla en pantalla.
 */
object ReglaEstrellas {
    fun maxErroresParaDos(maxErrores: Int): Int = maxErrores / 2

    fun maxErroresParaTres(maxErrores: Int): Int = (maxErrores / 4).coerceAtLeast(1)

    private fun errores(n: Int): String = if (n == 1) "1 error" else "$n errores"

    fun descripcion(maxErrores: Int): String =
        "★ completar el texto · ★★ con hasta ${errores(maxErroresParaDos(maxErrores))} · " +
            "★★★ con hasta ${errores(maxErroresParaTres(maxErrores))} y más de la mitad del tiempo"
}
