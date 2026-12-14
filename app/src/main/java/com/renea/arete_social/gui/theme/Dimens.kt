package com.renea.arete_social.gui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Tokens de espaciado y geometría para Aréte.
 *
 * Esta primera versión centraliza valores existentes sin cambiar su apariencia.
 * Las migraciones visuales posteriores deben preferir estos tokens en vez de
 * introducir nuevos números mágicos.
 */
object AreteDimens {
    val space0: Dp = 0.dp
    val space1: Dp = 4.dp
    val space2: Dp = 8.dp
    val space3: Dp = 12.dp
    val space4: Dp = 16.dp
    val space5: Dp = 20.dp
    val space6: Dp = 24.dp
    val space7: Dp = 32.dp

    val touchMinimum: Dp = 48.dp
    val pixelUnit: Dp = 3.dp
    val controlSmall: Dp = 34.dp
    val controlModern: Dp = 36.dp
    val borderHairline: Dp = 0.5.dp
    val borderDefault: Dp = 1.dp

    val radiusSmall: Dp = 8.dp
    val radiusMedium: Dp = 12.dp
    val radiusLarge: Dp = 16.dp
    val radiusExtraLarge: Dp = 24.dp
}

val AreteShapes = Shapes(
    extraSmall = RoundedCornerShape(AreteDimens.radiusSmall),
    small = RoundedCornerShape(AreteDimens.radiusMedium),
    medium = RoundedCornerShape(AreteDimens.radiusLarge),
    large = RoundedCornerShape(AreteDimens.radiusExtraLarge),
    extraLarge = RoundedCornerShape(28.dp)
)
