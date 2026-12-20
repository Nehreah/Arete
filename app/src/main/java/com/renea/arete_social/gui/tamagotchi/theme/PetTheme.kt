package com.renea.arete_social.gui.tamagotchi.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Colores semánticos de aviso (se usan también en el dibujo de la mascota).
val DangerRed = Color(0xFFE5484D)
val WarningAmber = Color(0xFFF5A623)
val SuccessGreen = Color(0xFF2EA043)

/** Forma de tarjetas y opciones de cuidado de Michi. */
internal val FormaTarjetaMichi = RoundedCornerShape(16.dp)

/**
 * Paleta propia de la mascota en el sistema "Santuario Táctico".
 * La interfaz general (fondos, tarjetas, botones, textos) lee siempre MaterialTheme.colorScheme
 * para respetar los modos Claro y Oscuro de Aréte.
 * Esta paleta aporta:
 *  - tonos atmosféricos suaves para el hábitat (día / noche),
 *  - un acento limpio por cada necesidad, legible tanto en fondo claro como oscuro.
 */
object PetPalette {
    // Acentos suaves para estados y detalles del hábitat
    val NeonCyan = Color(0xFF0EA5E9)
    val NeonMint = Color(0xFF10B981)
    val NeonMagenta = Color(0xFFEC4899)
    val NeonGold = Color(0xFFEAB308)
    val RestIndigo = Color(0xFF6366F1)

    // Fondos atmosféricos del hábitat (noche / fallback)
    val SceneTop = Color(0xFF131B2E)
    val SceneBottom = Color(0xFF1C2541)

    // Fondos atmosféricos suaves para hábitat de día
    val HabitatDayLightTop = Color(0xFFF4F7FB)
    val HabitatDayLightBottom = Color(0xFFE9EFF7)
    val HabitatDayDarkTop = Color(0xFF1A2234)
    val HabitatDayDarkBottom = Color(0xFF151B28)

    // Fondos atmosféricos serenos para hábitat nocturno
    val HabitatNightLightTop = Color(0xFFE8EEF7)
    val HabitatNightLightBottom = Color(0xFFDDE6F4)
    val HabitatNightDarkTop = Color(0xFF111827)
    val HabitatNightDarkBottom = Color(0xFF1E1B3A)

    // Una gama reconocible y equilibrada por necesidad
    val Hunger = Color(0xFFD97706)
    val Energy = Color(0xFF0D9488)
    val Mood = Color(0xFFDB2777)
    val Hygiene = Color(0xFF0284C7)
    val Health = Color(0xFF16A34A)
}

/**
 * La pantalla hereda el tema global (Arete_SocialTheme) para respetar los modos
 * Claro y Oscuro de toda la aplicación.
 */
@Composable
fun PetGameTheme(content: @Composable () -> Unit) {
    content()
}
