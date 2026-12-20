package com.renea.arete_social.gui.tamagotchi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectorAnalizarTest {
    private var desinfectar = 0
    private var desfragmentar = 0
    private val s = SelectorAnalizar({ desinfectar++ }, { desfragmentar++ })

    @Test fun `cancelar no ejecuta nada`() {
        s.abrir(); s.cancelar()
        assertFalse(s.abierto); assertEquals(0, desinfectar + desfragmentar)
    }

    @Test fun `desinfectar llama solo a la version automatica y una vez aunque se toque dos veces`() {
        s.abrir(); s.elegirDesinfectar(); s.elegirDesinfectar()
        assertEquals(1, desinfectar); assertEquals(0, desfragmentar); assertFalse(s.abierto)
    }

    @Test fun `desfragmentar solo abre el ahorcado y una vez aunque se toque dos veces`() {
        s.abrir(); s.elegirDesfragmentar(); s.elegirDesfragmentar()
        assertEquals(0, desinfectar); assertEquals(1, desfragmentar); assertFalse(s.abierto)
    }

    @Test fun `sin abrir el selector no se ejecuta ninguna eleccion`() {
        s.elegirDesinfectar(); s.elegirDesfragmentar()
        assertEquals(0, desinfectar + desfragmentar); assertTrue(!s.abierto)
    }
}
