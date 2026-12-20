package com.renea.arete_social.gui.mapa.osm

import androidx.compose.runtime.MonotonicFrameClock
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.osmdroid.api.IMapController
import org.osmdroid.views.MapView

class EstadoCamaraOsmTest {
    @Test
    fun `el zoom conserva el rumbo de la brujula recibido durante la animacion`() {
        val vista = mockk<MapView>(relaxed = true)
        val controlador = mockk<IMapController>(relaxed = true)
        var orientacion = 0f
        every { vista.controller } returns controlador
        every { vista.mapOrientation } answers { orientacion }
        every { vista.setMapOrientation(any<Float>()) } answers { orientacion = firstArg() }
        every { vista.setMapOrientation(any(), any()) } answers { orientacion = firstArg() }
        val camara = EstadoCamaraOsm(PuntoMapa(4.71, -74.07), zoomInicial = 16.0)
        camara.adjuntar(vista)

        val reloj = object : MonotonicFrameClock {
            private var tiempo = 0L

            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                val cuadro = tiempo
                tiempo += 125_000_000L
                if (cuadro == 125_000_000L) camara.orientar(90f)
                return onFrame(cuadro)
            }
        }
        runBlocking(reloj) { camara.zoomIn() }

        verify { controlador.setZoom(17.0) }
        assertEquals(-90f, orientacion, 0f)
    }
}
