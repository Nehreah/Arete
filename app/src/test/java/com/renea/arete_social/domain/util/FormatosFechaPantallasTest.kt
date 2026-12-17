package com.renea.arete_social.domain.util

import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatosFechaPantallasTest {
    @Test
    fun `conserva los patrones locales al cambiar de idioma y de zona`() {
        val patrones = mapOf(
            "EEE d MMM • HH:mm" to ::formatearFechaConDiaDeSemanaLocal,
            "dd MMM yyyy, HH:mm" to ::formatearFechaConMesAbreviadoLocal,
            "dd/MM/yyyy, HH:mm" to ::formatearFechaNumericaLocal,
            "h:mm a · d MMM" to ::formatearHoraConDiaLocal
        )
        enCadaEntorno { idioma ->
            for ((patron, formatear) in patrones) {
                val esperado = SimpleDateFormat(patron, idioma).format(Date(0))
                assertEquals(patron, esperado, formatear(0))
            }
            val mural = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            assertEquals(mural.format(Date(0)), formatearFechaHoraMural(0))
            val recuerdo = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            assertEquals(recuerdo.format(Date(0)), formatearFechaHoraRecuerdoMichi(0))
        }
    }

    @Test
    fun `el selector y el detalle de eventos mantienen el dia UTC en espanol`() {
        enCadaEntorno {
            val espanol = Locale.forLanguageTag("es-ES")
            val utc = TimeZone.getTimeZone("UTC")
            val dia = SimpleDateFormat("d 'de' MMMM", espanol).apply { timeZone = utc }
            val detalle = SimpleDateFormat("d 'de' MMMM, h:mm a", espanol).apply { timeZone = utc }

            assertEquals(dia.format(Date(0)), formatearDiaEventoUtc(0))
            assertEquals(detalle.format(Date(0)), formatearFechaHoraEventoUtc(0))
        }
    }

    private fun enCadaEntorno(verificar: (Locale) -> Unit) {
        val idiomaAnterior = Locale.getDefault()
        val zonaAnterior = TimeZone.getDefault()
        try {
            val entornos = listOf(
                Locale.US to "America/Bogota",
                Locale.forLanguageTag("ar-EG") to "Asia/Tokyo"
            )
            for ((idioma, zona) in entornos) {
                Locale.setDefault(idioma)
                TimeZone.setDefault(TimeZone.getTimeZone(zona))
                verificar(idioma)
            }
        } finally {
            Locale.setDefault(idiomaAnterior)
            TimeZone.setDefault(zonaAnterior)
        }
    }
}
