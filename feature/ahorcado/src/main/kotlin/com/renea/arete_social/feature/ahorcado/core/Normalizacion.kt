package com.renea.arete_social.feature.ahorcado.core

import java.text.Normalizer

/** Una letra jugable ya normalizada: A-Z o Ñ. */
fun Char.esLetra(): Boolean = this in 'A'..'Z' || this == 'Ñ'

/** Deja solo las letras (ya normalizadas): sin espacios, signos ni dígitos. */
fun soloLetras(t: String): String = t.filter { it.esLetra() }

/**
 * Quita tildes y pasa a mayúscula, pero conserva la Ñ (NFD la partiría en N + tilde).
 * Los caracteres que no son letras salen tal cual (en mayúscula si aplica).
 */
fun normalizar(c: Char): Char {
    if (c == 'ñ' || c == 'Ñ') return 'Ñ'
    return Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0].uppercaseChar()
}

/**
 * Normaliza un texto completo. Primero compone (NFC) para que una Ñ escrita como
 * N + tilde combinante llegue como una sola Ñ y no como una N.
 */
fun normalizarTexto(t: String): String =
    Normalizer.normalize(t, Normalizer.Form.NFC).map(::normalizar).joinToString("")
