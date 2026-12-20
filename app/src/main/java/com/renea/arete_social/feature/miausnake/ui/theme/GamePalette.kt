package com.renea.arete_social.feature.miausnake.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Paleta visual del juego y su interfaz. Ningún estado se comunica solo con el color
 * (la comida es circular, los muros tienen borde marcado, los túneles muestran flechas).
 */
class GamePalette(
    val background: Color,
    val floorA: Color,
    val floorB: Color,
    val wall: Color,
    val wallEdge: Color,
    val body: Color,
    val bodyShade: Color,
    val head: Color,
    val eye: Color,
    val food: Color,
    val foodHighlight: Color,
    val frameSolid: Color,
    val frameWrap: Color,
    val tunnel: Color,
    val panel: Color,
    val text: Color,
    val textDim: Color,
    /** Sombra del rival en los retos (cian; magenta en contraste alto). */
    val ghost: Color = Color(0xFF6FD3E8),
    val surfaceSubtle: Color = panel,
    val borderSubtle: Color = wallEdge.copy(alpha = 0.28f),
    val accentSoft: Color = food.copy(alpha = 0.14f),
    val onAccent: Color = background,
    val danger: Color = Color(0xFFF87171),
    val success: Color = Color(0xFF4ADE80)
) {
    companion object {
        val Olive = GamePalette(
            background = Color(0xFF0E1310),
            floorA = Color(0xFF141B16),
            floorB = Color(0xFF19221C),
            wall = Color(0xFF28362C),
            wallEdge = Color(0xFF53705B),
            body = Color(0xFF74C69D),
            bodyShade = Color(0xFF52B788),
            head = Color(0xFFB7E4C7),
            eye = Color(0xFF0E1310),
            food = Color(0xFFF4C44E),
            foodHighlight = Color(0xFFFFF3C4),
            frameSolid = Color(0xFF6B8E74),
            frameWrap = Color(0xFF394D3F),
            tunnel = Color(0xFFF4C44E),
            panel = Color(0xFF171E1A),
            text = Color(0xFFF1F5F2),
            textDim = Color(0xFF93A599),
            ghost = Color(0xFF6FD3E8),
            surfaceSubtle = Color(0xFF202A24),
            borderSubtle = Color(0xFF2D3A31),
            accentSoft = Color(0x26F4C44E),
            onAccent = Color(0xFF0E1310),
            danger = Color(0xFFF87171),
            success = Color(0xFF4ADE80)
        )

        /** Contraste alto (ajustes): fondo negro, trazos blancos y comida amarilla. */
        val HighContrast = GamePalette(
            background = Color(0xFF000000),
            floorA = Color(0xFF080808),
            floorB = Color(0xFF141414),
            wall = Color(0xFF4A4A4A),
            wallEdge = Color(0xFFFFFFFF),
            body = Color(0xFF00E676),
            bodyShade = Color(0xFF00B85C),
            head = Color(0xFFFFFFFF),
            eye = Color(0xFF000000),
            food = Color(0xFFFFEB3B),
            foodHighlight = Color(0xFFFFFFFF),
            frameSolid = Color(0xFFFFFFFF),
            frameWrap = Color(0xFFB0B0B0),
            tunnel = Color(0xFFFFEB3B),
            panel = Color(0xFF181818),
            text = Color(0xFFFFFFFF),
            textDim = Color(0xFFD0D0D0),
            ghost = Color(0xFFFF4DFF),
            surfaceSubtle = Color(0xFF242424),
            borderSubtle = Color(0xFF6E6E6E),
            accentSoft = Color(0x29FFEB3B),
            onAccent = Color(0xFF000000),
            danger = Color(0xFFFF5252),
            success = Color(0xFF00E676)
        )

        /** Paleta conectada al tema universal Aréte Nocturno (normal y alto contraste). */
        fun fromNeon(
            neon: com.renea.arete_social.gui.theme.AreteNeonColors,
            highContrast: Boolean = false
        ): GamePalette = if (highContrast) {
            GamePalette(
                background = Color(0xFF000000),
                floorA = Color(0xFF050508),
                floorB = Color(0xFF121218),
                wall = Color(0xFF343440),
                wallEdge = Color(0xFFFFFFFF),
                body = neon.accentBright,
                bodyShade = neon.accent,
                head = Color(0xFFFFFFFF),
                eye = Color(0xFF000000),
                food = neon.neonRed,
                foodHighlight = Color(0xFFFFFFFF),
                frameSolid = Color(0xFFFFFFFF),
                frameWrap = neon.accentBright,
                tunnel = neon.neonRed,
                panel = Color(0xFF0E0E14),
                text = Color(0xFFFFFFFF),
                textDim = Color(0xFFE4E0EE),
                ghost = neon.accentBright,
                surfaceSubtle = Color(0xFF1A1A24),
                borderSubtle = Color(0xFFFFFFFF),
                accentSoft = neon.neonRedFill.copy(alpha = 0.28f),
                onAccent = Color(0xFFFFFFFF),
                danger = Color(0xFFFF5252),
                success = neon.success
            )
        } else {
            GamePalette(
                background = neon.background,
                floorA = neon.surfaceDeep,
                floorB = neon.surfaceElevated,
                wall = neon.accentSoft,
                wallEdge = neon.accentBright,
                body = neon.accent,
                bodyShade = neon.borderSubtle,
                head = neon.neonRed,
                eye = neon.textOnRed,
                food = neon.neonRedFill,
                foodHighlight = neon.textPrimary,
                frameSolid = neon.neonRed,
                frameWrap = neon.accent,
                tunnel = neon.accentBright,
                panel = neon.surfaceDeep,
                text = neon.textPrimary,
                textDim = neon.textSecondary,
                ghost = neon.info,
                surfaceSubtle = neon.surfaceElevated,
                borderSubtle = neon.borderSubtle,
                accentSoft = neon.accentSoft,
                onAccent = neon.textOnRed,
                danger = neon.danger,
                success = neon.success
            )
        }
    }
}
