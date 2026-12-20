package com.renea.arete_social.feature.mensajeria

import com.renea.arete_social.domain.model.EstadoEntregaMensaje
import com.renea.arete_social.domain.model.Mensaje
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistorialDelChatTest {
    @Test
    fun mantieneElEcoHastaQueElRepositorioLoEmiteYUsaSuEstadoDeEntrega() {
        val historial = HistorialDelChat("yo")
        val pendiente = Mensaje(id = "m1", remitenteId = "yo", contenido = "hola", timestamp = 1_000)
        val guardado = pendiente.copy(estadoEntrega = EstadoEntregaMensaje.PENDIENTE)
        val entregado = pendiente.copy(estadoEntrega = EstadoEntregaMensaje.ENTREGADO)

        historial.agregarPendiente(pendiente)
        assertEquals(listOf(pendiente), historial.mensajesVisibles())
        historial.terminarEnvio(pendiente.id, guardado)
        assertEquals(listOf(guardado), historial.mensajesVisibles())
        historial.actualizarObservados(listOf(entregado))
        historial.terminarEnvio(pendiente.id, guardado)
        assertEquals(listOf(entregado), historial.mensajesVisibles())
        historial.actualizarObservados(emptyList())
        assertTrue(historial.mensajesVisibles().isEmpty())
    }

    @Test
    fun ocultaElEcoEquivalenteSinMezclarRemitentesNiElLimiteDeCincoSegundos() {
        val historial = HistorialDelChat("yo")
        val observado = Mensaje(id = "real", remitenteId = "yo", contenido = "hola", timestamp = 1_000)
        val otroRemitente = observado.copy(remitenteId = "otro", timestamp = 500)
        val eco = observado.copy(id = "eco", timestamp = 5_999)
        val posterior = observado.copy(id = "posterior", timestamp = 6_000)

        historial.actualizarObservados(listOf(observado, otroRemitente, observado))
        historial.agregarPendiente(posterior)
        historial.agregarPendiente(eco)
        assertEquals(listOf(otroRemitente, observado, posterior), historial.mensajesVisibles())

        historial.terminarEnvio(eco.id, null)
        historial.eliminarPropio(observado.id)
        assertEquals(listOf(otroRemitente, posterior), historial.mensajesVisibles())
        historial.vaciar()
        assertTrue(historial.mensajesVisibles().isEmpty())
    }
}
