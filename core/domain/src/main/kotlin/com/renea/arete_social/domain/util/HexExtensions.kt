package com.renea.arete_social.domain.util

private const val DIGITOS_HEX = "0123456789abcdef"

fun ByteArray.toHex(): String {
    val caracteres = CharArray(size * 2)
    forEachIndexed { indice, byte ->
        val valor = byte.toInt() and 0xff
        caracteres[indice * 2] = DIGITOS_HEX[valor ushr 4]
        caracteres[indice * 2 + 1] = DIGITOS_HEX[valor and 0x0f]
    }
    return caracteres.concatToString()
}

fun String.hexToByteArray(): ByteArray {
    val clean = if (length % 2 != 0) "0$this" else this
    return ByteArray(clean.length / 2) { i ->
        val inicio = i * 2
        val alto = Character.digit(clean[inicio], 16)
        val bajo = Character.digit(clean[inicio + 1], 16)
        if (alto >= 0 && bajo >= 0) {
            ((alto shl 4) or bajo).toByte()
        } else {
            // Conserva los signos admitidos por el parser anterior y su error para entradas inválidas.
            clean.substring(inicio, inicio + 2).toInt(16).toByte()
        }
    }
}
