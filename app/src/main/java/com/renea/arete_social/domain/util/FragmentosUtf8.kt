package com.renea.arete_social.domain.util

/** Corta por bytes UTF‑8 sin separar los dos sustitutos UTF‑16 de un punto de código. */
internal fun String.fragmentosUtf8(maxBytes: Int, maxFragmentos: Int): List<String>? {
    if (maxBytes < 4 || maxFragmentos < 1) return null
    val fragmentos = ArrayList<String>()
    var inicio = 0
    var indice = 0
    var bytesFragmento = 0
    while (indice < length) {
        val codigo = codePointAt(indice)
        val bytes = when {
            codigo <= 0x7F -> 1
            codigo <= 0x7FF -> 2
            codigo <= 0xFFFF -> 3
            else -> 4
        }
        if (bytesFragmento + bytes > maxBytes) {
            if (fragmentos.size + 1 >= maxFragmentos) return null
            fragmentos.add(substring(inicio, indice))
            inicio = indice
            bytesFragmento = 0
        }
        bytesFragmento += bytes
        indice += Character.charCount(codigo)
    }
    fragmentos.add(substring(inicio))
    return fragmentos
}
