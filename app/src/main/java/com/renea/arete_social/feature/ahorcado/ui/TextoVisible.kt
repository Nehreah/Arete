package com.renea.arete_social.feature.ahorcado.ui

import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.esLetra
import com.renea.arete_social.feature.ahorcado.core.normalizar

/**
 * Texto con huecos: cada letra aún no descubierta es «_»; espacios y signos se muestran siempre.
 * Las letras descubiertas se enseñan con su tilde original (la tilde no es parte del juego).
 * Con [revelarTodo] (partida terminada) no queda ningún hueco.
 *
 * Los espacios entre palabras son los únicos puntos donde el texto puede partirse en pantallas
 * angostas, así que una palabra nunca queda cortada a la mitad.
 */
fun textoVisible(original: String, acertadas: Set<Char>, revelarTodo: Boolean): String = buildString {
    for (ch in original) {
        if (!ch.isLetter()) {
            append(ch)
        } else {
            val n = normalizar(ch)
            if (revelarTodo || (n.esLetra() && n in acertadas)) append(ch.uppercaseChar()) else append('_')
        }
    }
}

/** Lo que lee el lector de pantalla en lugar de «guiones bajos»: «G, hueco, T, O». */
fun descripcionAccesible(original: String, acertadas: Set<Char>, revelarTodo: Boolean): String =
    textoVisible(original, acertadas, revelarTodo)
        .split(' ')
        .filter { it.isNotEmpty() }
        .joinToString(". ") { palabra ->
            palabra.map { c -> if (c == '_') "hueco" else c.toString() }.joinToString(", ")
        }

/** Tiempo restante como «m:ss», redondeando hacia arriba (cuenta atrás: 119,2 s se ve «2:00»). */
fun formatoTiempo(ms: Long): String {
    val s = ((ms.coerceAtLeast(0L) + 999L) / 1000L)
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

/** Etapas del muñeco: horca siempre visible y 6 partes (cabeza, cuerpo, 2 brazos, 2 piernas). */
const val ETAPAS_MUNECO = 6

/**
 * Cuántas partes del muñeco se dibujan. Es proporcional al tope de errores (los niveles de campaña
 * tienen 3 a 6): 0 errores = 0 partes, y el último error siempre completa el muñeco.
 */
fun etapaMuneco(errores: Int, maxErrores: Int): Int {
    if (errores <= 0) return 0
    if (maxErrores <= 0 || errores >= maxErrores) return ETAPAS_MUNECO
    return ((errores * ETAPAS_MUNECO + maxErrores - 1) / maxErrores).coerceIn(1, ETAPAS_MUNECO - 1)
}

/** Aviso corto de la última jugada (lo anuncia el lector de pantalla y lo ve quien juega). */
fun avisoJugada(antes: Estado, despues: Estado, jugada: Jugada, maxErrores: Int): String {
    val fallo = despues.errores > antes.errores
    val erroresTxt = "Errores: ${despues.errores} de $maxErrores."
    return when (jugada) {
        is Jugada.Letra -> {
            val c = normalizar(jugada.c)
            if (fallo) "La $c no está. $erroresTxt" else "La $c sí está."
        }
        is Jugada.Completa -> if (fallo) "Esa no es. $erroresTxt" else "¡Correcto!"
        Jugada.TiempoAgotado -> "Turno perdido. $erroresTxt"
    }
}

/** Alfabeto español de 27 letras (la Ñ va entre la N y la O): orden del teclado y de las listas. */
const val ALFABETO = "ABCDEFGHIJKLMNÑOPQRSTUVWXYZ"

/** Letras falladas en orden alfabético, para mostrarlas como lista («B, F, K»). */
fun letrasFalladas(e: Estado): String =
    e.falladas.filter { it.esLetra() }.sortedBy { ALFABETO.indexOf(it) }.joinToString(", ")
