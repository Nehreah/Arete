package com.renea.arete_social.gui.mapa

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month

/**
 * Lógica pura de activación estacional para la capa decorativa de diciembre en el mapa.
 * Se activa durante todo el mes de diciembre y permanece desactivada el resto del año.
 * Sin dependencias de Android para poder probarla de forma determinista con [Clock].
 */
object ResolutorTemporadaDiciembre {

    fun estaActiva(fecha: LocalDate): Boolean = fecha.month == Month.DECEMBER

    fun estaActiva(clock: Clock): Boolean = estaActiva(LocalDate.now(clock))

    /**
     * Duración exacta hasta el próximo cambio de estado estacional:
     * - Si estamos en diciembre: hasta el 1 de enero del próximo año a las 00:00.
     * - Si estamos entre enero y noviembre: hasta el 1 de diciembre del año en curso a las 00:00.
     */
    fun duracionHastaProximoCambio(ahora: LocalDateTime): Duration {
        val proximoCambio = if (ahora.month == Month.DECEMBER) {
            LocalDate.of(ahora.year + 1, Month.JANUARY, 1).atStartOfDay()
        } else {
            LocalDate.of(ahora.year, Month.DECEMBER, 1).atStartOfDay()
        }
        return Duration.between(ahora, proximoCambio)
    }
}

/**
 * Resolución segura de la temporada de diciembre con fallback a `false` si no es posible leer el reloj.
 */
fun resolverTemporadaDiciembreSegura(clock: Clock = Clock.systemDefaultZone()): Boolean =
    runCatching { ResolutorTemporadaDiciembre.estaActiva(clock) }
        .getOrDefault(false)

/**
 * Estado reactivo que indica si la capa decorativa de diciembre debe estar activa.
 * Se recalcula automáticamente al cruzar medianoche hacia diciembre o enero sin polling continuo.
 */
@Composable
fun rememberTemporadaDiciembreActiva(
    clock: Clock = Clock.systemDefaultZone()
): State<Boolean> {
    val activaState = remember(clock) { mutableStateOf(resolverTemporadaDiciembreSegura(clock)) }

    LaunchedEffect(clock) {
        while (true) {
            val ahora = LocalDateTime.now(clock)
            val milisHastaCambio = ResolutorTemporadaDiciembre
                .duracionHastaProximoCambio(ahora)
                .toMillis()
                // Se despierta como máximo una vez cada 24 h para evitar timers excesivamente largos en Android.
                .coerceIn(1_000L, 86_400_000L)
            delay(milisHastaCambio)
            activaState.value = resolverTemporadaDiciembreSegura(clock)
        }
    }

    return activaState
}
