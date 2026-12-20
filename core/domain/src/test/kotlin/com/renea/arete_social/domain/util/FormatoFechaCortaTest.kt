package com.renea.arete_social.domain.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatoFechaCortaTest {
    @Test
    fun `conserva el patron espanol y la zona local incluso con otro idioma del sistema`() {
        val idiomaAnterior = Locale.getDefault()
        val zonaAnterior = TimeZone.getDefault()
        try {
            Locale.setDefault(Locale.US)
            for (zona in listOf("UTC", "America/Bogota")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zona))
                val esperado = SimpleDateFormat("d MMM yyyy · HH:mm", Locale.forLanguageTag("es"))
                val instante = 1_768_435_200_000L

                // El formateador existente captura la zona al usarse por primera vez en cada hilo.
                val resultado = java.util.concurrent.FutureTask { formatearFechaCorta(instante) }
                Thread(resultado).start()
                assertEquals(esperado.format(Date(instante)), resultado.get())
            }
        } finally {
            Locale.setDefault(idiomaAnterior)
            TimeZone.setDefault(zonaAnterior)
        }
    }
}
