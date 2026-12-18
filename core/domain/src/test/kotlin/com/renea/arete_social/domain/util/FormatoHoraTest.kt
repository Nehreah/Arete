package com.renea.arete_social.domain.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatoHoraTest {
    @Test
    fun `usa formato de 24 horas y respeta el idioma y la zona actuales`() {
        val instante = 1_768_435_200_000L
        val idiomaAnterior = Locale.getDefault()
        val zonaAnterior = TimeZone.getDefault()
        try {
            val entornos = listOf(
                Locale.US to "UTC",
                Locale.forLanguageTag("es-CO") to "America/Bogota",
                Locale.forLanguageTag("ar-EG") to "Africa/Cairo"
            )
            for ((idioma, zona) in entornos) {
                Locale.setDefault(idioma)
                TimeZone.setDefault(TimeZone.getTimeZone(zona))
                val anterior = SimpleDateFormat("HH:mm", idioma).format(Date(instante))
                assertEquals("$idioma $zona", anterior, formatearHoraLocal(instante))
            }
        } finally {
            Locale.setDefault(idiomaAnterior)
            TimeZone.setDefault(zonaAnterior)
        }
    }
}
