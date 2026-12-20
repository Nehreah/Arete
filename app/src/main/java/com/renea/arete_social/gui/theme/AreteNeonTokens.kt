package com.renea.arete_social.gui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Variantes curadas de acento secundario para Aréte Nocturno.
 * El negro de fondo (#060509) y el rojo neón (#FF1757) permanecen constantes.
 */
enum class AreteAccent(
    val storageId: String,
    val displayName: String
) {
    VIOLET("violet", "Violeta"),
    MAGENTA("magenta", "Magenta"),
    ELECTRIC_BLUE("electric_blue", "Azul eléctrico"),
    PINK("pink", "Rosa"),
    TEAL("teal", "Turquesa");

    companion object {
        fun fromStorageId(id: String?): AreteAccent =
            entries.firstOrNull { it.storageId == id } ?: VIOLET
    }
}

/**
 * Tokens visuales reactivos de Aréte Nocturno (y respaldo legible en modo claro legado).
 */
@Immutable
data class AreteNeonColors(
    val accentId: AreteAccent,
    val isDark: Boolean,
    val background: Color,
    val surfaceDeep: Color,
    val surfaceElevated: Color,
    val borderSubtle: Color,
    val neonRed: Color,
    val neonRedFill: Color,
    val accent: Color,
    val accentBright: Color,
    val accentSoft: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textOnRed: Color,
    val hudPanel: Color,
    val hudXp: Color,
    val success: Color = Color(0xFF4ADE80),
    val warning: Color = Color(0xFFF9A825),
    val danger: Color = Color(0xFFFFB4AB),
    val info: Color = Color(0xFF70D7FF)
)

/** Construye la paleta completa a partir del acento secundario elegido y el modo claro/oscuro. */
fun areteNeonPalette(accent: AreteAccent, isDark: Boolean = true): AreteNeonColors {
    if (!isDark) {
        val lightAccent = when (accent) {
            AreteAccent.VIOLET -> Color(0xFF6824D0)
            AreteAccent.MAGENTA -> Color(0xFF9C1E96)
            AreteAccent.ELECTRIC_BLUE -> Color(0xFF1D52B8)
            AreteAccent.PINK -> Color(0xFFA63A76)
            AreteAccent.TEAL -> Color(0xFF0E7482)
        }
        return AreteNeonColors(
            accentId = accent,
            isDark = false,
            background = PixelUiTokens.LightBackground,
            surfaceDeep = PixelUiTokens.LightSurface,
            surfaceElevated = PixelUiTokens.LightSurfaceVariant,
            borderSubtle = PixelUiTokens.LightOutlineVariant,
            neonRed = Color(0xFFD92332),
            neonRedFill = Color(0xFFB81828),
            accent = lightAccent,
            accentBright = lightAccent,
            accentSoft = lightAccent.copy(alpha = 0.12f),
            textPrimary = PixelUiTokens.LightText,
            textSecondary = PixelUiTokens.LightMuted,
            textOnRed = Color.White,
            hudPanel = Color(0xFF1A1128).copy(alpha = 0.88f),
            hudXp = lightAccent,
            danger = AntiredLightError
        )
    }

    val background = Color(0xFF060509)
    val neonRed = Color(0xFFFF1757)
    val neonRedFill = Color(0xFFC20C42)
    val textPrimary = Color(0xFFF7F2FF)

    return when (accent) {
        AreteAccent.VIOLET -> AreteNeonColors(
            accentId = accent,
            isDark = true,
            background = background,
            surfaceDeep = Color(0xFF110B1C),
            surfaceElevated = Color(0xFF1A1128),
            borderSubtle = Color(0xFF39234C),
            neonRed = neonRed,
            neonRedFill = neonRedFill,
            accent = Color(0xFF7839C8),
            accentBright = Color(0xFFB477F0),
            accentSoft = Color(0xFF281642),
            textPrimary = textPrimary,
            textSecondary = Color(0xFFC2B0D5),
            textOnRed = Color.White,
            hudPanel = Color(0xFF21132F).copy(alpha = 0.88f),
            hudXp = Color(0xFFB477F0)
        )
        AreteAccent.MAGENTA -> AreteNeonColors(
            accentId = accent,
            isDark = true,
            background = background,
            surfaceDeep = Color(0xFF190B1B),
            surfaceElevated = Color(0xFF251128),
            borderSubtle = Color(0xFF4C224E),
            neonRed = neonRed,
            neonRedFill = neonRedFill,
            accent = Color(0xFFC329BD),
            accentBright = Color(0xFFF18CDE),
            accentSoft = Color(0xFF3A143B),
            textPrimary = textPrimary,
            textSecondary = Color(0xFFD6B3D8),
            textOnRed = Color.White,
            hudPanel = Color(0xFF241028).copy(alpha = 0.88f),
            hudXp = Color(0xFFF18CDE)
        )
        AreteAccent.ELECTRIC_BLUE -> AreteNeonColors(
            accentId = accent,
            isDark = true,
            background = background,
            surfaceDeep = Color(0xFF0B101F),
            surfaceElevated = Color(0xFF121A30),
            borderSubtle = Color(0xFF22335C),
            neonRed = neonRed,
            neonRedFill = neonRedFill,
            accent = Color(0xFF2866DB),
            accentBright = Color(0xFF77AEFF),
            accentSoft = Color(0xFF15264A),
            textPrimary = textPrimary,
            textSecondary = Color(0xFFB2C3E4),
            textOnRed = Color.White,
            hudPanel = Color(0xFF10182E).copy(alpha = 0.88f),
            hudXp = Color(0xFF77AEFF)
        )
        AreteAccent.PINK -> AreteNeonColors(
            accentId = accent,
            isDark = true,
            background = background,
            surfaceDeep = Color(0xFF1A0D16),
            surfaceElevated = Color(0xFF271422),
            borderSubtle = Color(0xFF4E2640),
            neonRed = neonRed,
            neonRedFill = neonRedFill,
            accent = Color(0xFFB94E8C),
            accentBright = Color(0xFFFFADD8),
            accentSoft = Color(0xFF3C1930),
            textPrimary = textPrimary,
            textSecondary = Color(0xFFD9B6C9),
            textOnRed = Color.White,
            hudPanel = Color(0xFF251220).copy(alpha = 0.88f),
            hudXp = Color(0xFFFFADD8)
        )
        AreteAccent.TEAL -> AreteNeonColors(
            accentId = accent,
            isDark = true,
            background = background,
            surfaceDeep = Color(0xFF09181B),
            surfaceElevated = Color(0xFF10252A),
            borderSubtle = Color(0xFF1E4850),
            neonRed = neonRed,
            neonRedFill = neonRedFill,
            accent = Color(0xFF128C9C),
            accentBright = Color(0xFF6CE1DF),
            accentSoft = Color(0xFF11353D),
            textPrimary = textPrimary,
            textSecondary = Color(0xFFAFD2D6),
            textOnRed = Color.White,
            hudPanel = Color(0xFF0D2024).copy(alpha = 0.88f),
            hudXp = Color(0xFF6CE1DF)
        )
    }
}

val LocalAreteNeonColors = staticCompositionLocalOf {
    areteNeonPalette(AreteAccent.VIOLET, isDark = true)
}
