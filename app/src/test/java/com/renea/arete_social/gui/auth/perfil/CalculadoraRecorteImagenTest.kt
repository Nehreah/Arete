package com.renea.arete_social.gui.auth.perfil

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculadoraRecorteImagenTest {

    @Test
    fun `avatar cuadrado sobre foto vertical permite desplazar de borde a borde sin salirse`() {
        // Foto vertical 1080x1920 en visor cuadrado 900x900 (escala base = 900/1080 = 0.8333)
        val (maxX, maxY) = CalculadoraRecorteImagen.limitarDesplazamiento(
            anchoImagen = 1080,
            altoImagen = 1920,
            anchoVisor = 900,
            altoVisor = 900,
            escala = 1f,
            dx = 500f,
            dy = 500f
        )
        assertEquals(0f, maxX, 0.5f)
        assertEquals(350f, maxY, 0.5f)

        // Arrastrar hacia abajo (dy positivo) muestra el borde superior (y = 0)
        val arriba = CalculadoraRecorteImagen.calcularRegionRecorte(
            anchoImagen = 1080,
            altoImagen = 1920,
            anchoVisor = 900,
            altoVisor = 900,
            escala = 1f,
            dx = 0f,
            dy = maxY
        )
        assertEquals(0, arriba.x)
        assertEquals(0, arriba.y)
        assertEquals(1080, arriba.ancho)
        assertEquals(1080, arriba.alto)

        // Arrastrar hacia arriba (dy negativo) muestra el borde inferior (y + alto = 1920)
        val abajo = CalculadoraRecorteImagen.calcularRegionRecorte(
            anchoImagen = 1080,
            altoImagen = 1920,
            anchoVisor = 900,
            altoVisor = 900,
            escala = 1f,
            dx = 0f,
            dy = -maxY
        )
        assertEquals(0, abajo.x)
        assertEquals(840, abajo.y)
        assertEquals(1080, abajo.ancho)
        assertEquals(1080, abajo.alto)
    }

    @Test
    fun `portada 16 a 10 sobre foto panoramica respeta limites y proporcion`() {
        // Foto 2400x1200 en visor 960x600 (base = 600/1200 = 0.5, ancho render = 1200 -> maxX = 120, maxY = 0)
        val (limX, limY) = CalculadoraRecorteImagen.limitarDesplazamiento(
            anchoImagen = 2400,
            altoImagen = 1200,
            anchoVisor = 960,
            altoVisor = 600,
            escala = 1f,
            dx = -400f,
            dy = 200f
        )
        assertEquals(-120f, limX, 0.5f)
        assertEquals(0f, limY, 0.5f)

        val recorte = CalculadoraRecorteImagen.calcularRegionRecorte(
            anchoImagen = 2400,
            altoImagen = 1200,
            anchoVisor = 960,
            altoVisor = 600,
            escala = 1f,
            dx = limX,
            dy = limY
        )
        assertEquals(480, recorte.x)
        assertEquals(0, recorte.y)
        assertEquals(1920, recorte.ancho)
        assertEquals(1200, recorte.alto)
    }

    @Test
    fun `zoom 2x reduce el recorte a la mitad sin desbordar los limites del bitmap`() {
        val recorte = CalculadoraRecorteImagen.calcularRegionRecorte(
            anchoImagen = 1000,
            altoImagen = 1000,
            anchoVisor = 500,
            altoVisor = 500,
            escala = 2f,
            dx = 0f,
            dy = 0f
        )
        assertEquals(250, recorte.x)
        assertEquals(250, recorte.y)
        assertEquals(500, recorte.ancho)
        assertEquals(500, recorte.alto)

        // Zoom con centro desplazado y pan fuerte nunca se sale de [0..1000]
        val (escalaNueva, dxNuevo, dyNuevo) = CalculadoraRecorteImagen.transformarConCentro(
            anchoImagen = 1000,
            altoImagen = 1000,
            anchoVisor = 500,
            altoVisor = 500,
            escalaActual = 1f,
            dxActual = 0f,
            dyActual = 0f,
            zoomDelta = 2f,
            panX = 800f,
            panY = -800f,
            centroX = 400f,
            centroY = 100f
        )
        assertEquals(2f, escalaNueva, 0.01f)
        val region = CalculadoraRecorteImagen.calcularRegionRecorte(
            anchoImagen = 1000,
            altoImagen = 1000,
            anchoVisor = 500,
            altoVisor = 500,
            escala = escalaNueva,
            dx = dxNuevo,
            dy = dyNuevo
        )
        assertTrue(region.x >= 0 && region.y >= 0)
        assertTrue(region.x + region.ancho <= 1000)
        assertTrue(region.y + region.alto <= 1000)
    }

    @Test
    fun `portada 16 a 10 sobre foto vertical recorre desde el borde superior al inferior`() {
        // Foto vertical 1080x1920 en visor portada 960x600 (base = 960/1080 = 0.8889, alto render = 1706.67)
        val (maxX, maxY) = CalculadoraRecorteImagen.limitarDesplazamiento(
            anchoImagen = 1080,
            altoImagen = 1920,
            anchoVisor = 960,
            altoVisor = 600,
            escala = 1f,
            dx = 500f,
            dy = 2000f
        )
        assertEquals(0f, maxX, 0.5f)
        assertTrue("Debe permitir desplazar más de 500 px hacia arriba/abajo", maxY > 550f)

        val fragmentoSuperior = CalculadoraRecorteImagen.calcularRegionRecorte(
            anchoImagen = 1080,
            altoImagen = 1920,
            anchoVisor = 960,
            altoVisor = 600,
            escala = 1f,
            dx = 0f,
            dy = maxY
        )
        assertEquals(0, fragmentoSuperior.y)
        assertEquals(1080, fragmentoSuperior.ancho)
        assertEquals(675, fragmentoSuperior.alto)

        val fragmentoInferior = CalculadoraRecorteImagen.calcularRegionRecorte(
            anchoImagen = 1080,
            altoImagen = 1920,
            anchoVisor = 960,
            altoVisor = 600,
            escala = 1f,
            dx = 0f,
            dy = -maxY
        )
        assertEquals(1920, fragmentoInferior.y + fragmentoInferior.alto)
        assertEquals(1080, fragmentoInferior.ancho)
        assertEquals(675, fragmentoInferior.alto)
    }

    @Test
    fun `visor vacio devuelve desplazamiento cero de forma segura`() {
        val (dx, dy) = CalculadoraRecorteImagen.limitarDesplazamiento(1000, 1000, 0, 0, 1f, 50f, 50f)
        assertEquals(0f, dx)
        assertEquals(0f, dy)
    }
}
