package com.renea.arete_social.feature.auth

import com.renea.arete_social.testutils.FakeSharedPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class GestorSesionLocalUbicacionTest {
    @Before
    fun setUp() {
        GestorSesionLocal.inicializarConPrefs(FakeSharedPreferences())
    }

    @After
    fun tearDown() {
        GestorSesionLocal.inicializarConPrefs(null)
    }

    @Test
    fun `persiste ultima ubicacion valida e ignora cero cero`() {
        GestorSesionLocal.guardarUltimaUbicacion(0.0, 0.0, 100L)
        assertNull(GestorSesionLocal.obtenerUltimaUbicacion())

        GestorSesionLocal.guardarUltimaUbicacion(4.6097, -74.0817, 200L)
        val guardada = GestorSesionLocal.obtenerUltimaUbicacion()
        assertNotNull(guardada)
        assertEquals(4.6097, guardada!!.latitud, 0.0001)
        assertEquals(-74.0817, guardada.longitud, 0.0001)
    }
}
