package com.renea.arete_social.domain.util

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HexExtensionsTest {
    @Test
    fun `codifica todos los valores de byte en dos digitos minusculos`() {
        val bytes = ByteArray(256) { it.toByte() }
        val esperado = (0..255).joinToString("") { it.toString(16).padStart(2, '0') }

        assertEquals(esperado, bytes.toHex())
        assertArrayEquals(bytes, esperado.hexToByteArray())
        assertEquals("", byteArrayOf().toHex())
    }

    @Test
    fun `decodifica mayusculas y completa una longitud impar por la izquierda`() {
        assertArrayEquals(byteArrayOf(0x0a, 0xbc.toByte()), "AbC".hexToByteArray())
        assertArrayEquals(byteArrayOf(0x0f), "F".hexToByteArray())
        assertArrayEquals(byteArrayOf(), "".hexToByteArray())
    }

    @Test
    fun `conserva los signos y digitos Unicode admitidos por el parser historico`() {
        assertArrayEquals(byteArrayOf(-1, 0x0f, 0xaf.toByte()), "-1+fＡＦ".hexToByteArray())
    }

    @Test
    fun `rechaza caracteres invalidos y espacios`() {
        for (entrada in listOf("g1", " f", "f ", "a-", "+")) {
            assertThrows(entrada, NumberFormatException::class.java) { entrada.hexToByteArray() }
        }
    }
}
