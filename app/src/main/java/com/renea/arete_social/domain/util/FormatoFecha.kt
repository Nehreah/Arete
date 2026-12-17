package com.renea.arete_social.domain.util

import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val fechaCorta = ThreadLocal.withInitial {
    SimpleDateFormat("d MMM yyyy · HH:mm", Locale.forLanguageTag("es"))
}

internal fun formatearFechaCorta(timestamp: Long): String = fechaCorta.get()!!.format(Date(timestamp))

internal fun formatearHoraLocal(timestamp: Long): String = try {
    formatearLocal(timestamp, "HH:mm")
} catch (_: Exception) {
    ""
}

internal fun formatearHoraConDiaLocal(timestamp: Long): String = try {
    formatearLocal(timestamp, "h:mm a · d MMM")
} catch (_: Exception) {
    ""
}

internal fun formatearFechaConDiaDeSemanaLocal(timestamp: Long): String =
    formatearLocal(timestamp, "EEE d MMM • HH:mm")

internal fun formatearFechaConMesAbreviadoLocal(timestamp: Long): String =
    formatearLocal(timestamp, "dd MMM yyyy, HH:mm")

internal fun formatearFechaNumericaLocal(timestamp: Long): String =
    SimpleDateFormat("dd/MM/yyyy, HH:mm", Locale.getDefault()).apply {
        timeZone = TimeZone.getDefault()
    }.format(Date(timestamp))

internal fun formatearFechaHoraMural(timestamp: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timestamp))

internal fun formatearFechaHoraRecuerdoMichi(timestamp: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timestamp))

internal fun formatearDiaEventoUtc(timestamp: Long): String =
    formatearEventoUtc(timestamp, "d 'de' MMMM")

internal fun formatearFechaHoraEventoUtc(timestamp: Long): String =
    formatearEventoUtc(timestamp, "d 'de' MMMM, h:mm a")

private fun formatearLocal(timestamp: Long, patron: String): String =
    SimpleDateFormat(patron, Locale.getDefault()).format(Date(timestamp))

private fun formatearEventoUtc(timestamp: Long, patron: String): String =
    SimpleDateFormat(patron, Locale.forLanguageTag("es-ES")).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date(timestamp))
