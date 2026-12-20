package com.renea.arete_social.feature.ahorcado.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NormalizacionTest {
    @Test fun `la Ñ se conserva en mayuscula y minuscula`() {
        assertEquals('Ñ', normalizar('ñ'))
        assertEquals('Ñ', normalizar('Ñ'))
    }

    @Test fun `las tildes y la dieresis se quitan`() {
        assertEquals('A', normalizar('á'))
        assertEquals('E', normalizar('É'))
        assertEquals('I', normalizar('í'))
        assertEquals('O', normalizar('ó'))
        assertEquals('U', normalizar('ú'))
        assertEquals('U', normalizar('ü'))
    }

    @Test fun `las minusculas pasan a mayuscula`() {
        assertEquals('A', normalizar('a'))
        assertEquals('Z', normalizar('z'))
    }

    @Test fun `un texto con tildes Ñ espacios y signos se normaliza`() {
        assertEquals("AÑO ÑANDU, ¿QUE?", normalizarTexto("Año ñandú, ¿qué?"))
        assertEquals("PINGUINO", normalizarTexto("pingüino"))
    }

    @Test fun `la Ñ no se convierte en N`() {
        assertEquals("CAÑA", normalizarTexto("caña"))
        assertNotEquals("CANA", normalizarTexto("caña"))
    }

    @Test fun `una Ñ escrita como N mas tilde combinante sigue siendo Ñ`() {
        assertEquals("Ñ", normalizarTexto("n\u0303"))
        assertEquals("Ñ", normalizarTexto("N\u0303"))
        assertEquals("E", normalizarTexto("e\u0301"))
    }

    @Test fun `soloLetras descarta espacios signos y digitos`() {
        assertEquals("AÑOÑANDUQUE", soloLetras("AÑO ÑANDU, ¿QUE?"))
        assertEquals("", soloLetras(" 123 ¡! "))
    }

    @Test fun `esLetra acepta A a Z y Ñ normalizadas y nada mas`() {
        assertTrue('A'.esLetra())
        assertTrue('Z'.esLetra())
        assertTrue('Ñ'.esLetra())
        assertFalse('a'.esLetra())
        assertFalse('Á'.esLetra())
        assertFalse('1'.esLetra())
        assertFalse(' '.esLetra())
        assertFalse('¿'.esLetra())
    }
}
