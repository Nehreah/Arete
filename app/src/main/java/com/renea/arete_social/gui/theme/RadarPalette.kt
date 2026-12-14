package com.renea.arete_social.gui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class RadarColors(
    val fondo: Color,
    val panel: Color,
    val verde: Color,
    val verdeBrillante: Color,
    val verdeOscuro: Color,
    val texto: Color,
    val muted: Color,
    val error: Color,
    val advertencia: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val scrimSubtle: Color
)

val RadarNightColors = RadarColors(
    fondo             = AntiredDarkBackground,
    panel             = AntiredDarkSurface,
    verde             = AntiredDarkPrimary, // nombre heredado; ahora representa el acento de marca
    verdeBrillante    = AntiredDarkPrimaryStrong,
    verdeOscuro       = AntiredDarkPrimaryStrong,
    texto             = AntiredDarkOnBackground,
    muted             = AntiredDarkOnSurfaceMuted,
    error             = AntiredDarkError,
    advertencia       = AntiredAmbar,
    successContainer  = Color(0xFF173A27),
    onSuccessContainer = Color(0xFF8BE0A7),
    dangerContainer   = Color(0xFF4A171B),
    onDangerContainer = AntiredDarkError,
    scrimSubtle       = AntiredDarkPrimary.copy(alpha = 0.14f)
)

val RadarDayColors = RadarColors(
    fondo             = AntiredLightBackground,
    panel             = AntiredLightSurface,
    verde             = AntiredLightPrimary, // nombre heredado; ahora representa el acento de marca
    verdeBrillante    = AntiredLightPrimaryStrong,
    verdeOscuro       = AntiredLightPrimaryStrong,
    texto             = AntiredLightOnBackground,
    muted             = AntiredLightOnSurfaceMuted,
    error             = AntiredLightError,
    advertencia       = AntiredAmbar,
    successContainer  = Color(0xFFE8F5EC),
    onSuccessContainer = Color(0xFF185C32),
    dangerContainer   = AntiredLightError.copy(alpha = 0.12f),
    onDangerContainer = AntiredLightError,
    scrimSubtle       = AntiredLightPrimary.copy(alpha = 0.09f)
)

val LocalRadarColors = staticCompositionLocalOf { RadarNightColors }
