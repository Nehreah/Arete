package com.renea.arete_social.gui.mapa

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.renea.arete_social.R
import kotlin.math.roundToInt

/** Una sola textura reutilizada en todos los gatos del mapa. No altera sus coordenadas. */
@Composable
internal fun rememberMichiMapaAtlas(): ImageBitmap {
    val resources = androidx.compose.ui.platform.LocalContext.current.resources
    return remember(resources) { ImageBitmap.imageResource(resources, R.drawable.ui_michi_mapa_atlas) }
}

/** Sprite pixel art con sombra discreta y paleta local. Los lambdas se leen al dibujar. */
@Composable
internal fun MichiMapaPixel(
    atlas: ImageBitmap,
    semilla: String,
    paleta: Int,
    tiempoSegundos: () -> Float,
    caminando: () -> Boolean,
    modifier: Modifier = Modifier,
    mirandoDerecha: () -> Boolean = { true },
    frontal: Boolean = false
) {
    Canvas(modifier = modifier) {
        val side = size.minDimension.roundToInt().coerceAtLeast(1)
        val x = ((size.width - side) / 2f).roundToInt()
        val y = ((size.height - side) / 2f).roundToInt()
        val frame = MichiMapPalette.frame(caminando(), mirandoDerecha(), frontal, tiempoSegundos(), semilla)
        drawOval(
            color = Color(0xFF251735).copy(alpha = 0.19f),
            topLeft = Offset(x + side * 0.23f, y + side * 0.87f),
            size = Size(side * 0.54f, side * 0.09f)
        )
        drawImage(
            image = atlas,
            srcOffset = IntOffset(frame * MichiMapPalette.TILE, paleta.coerceIn(0, MichiMapPalette.COUNT - 1) * MichiMapPalette.TILE),
            srcSize = IntSize(MichiMapPalette.TILE, MichiMapPalette.TILE),
            dstOffset = IntOffset(x, y),
            dstSize = IntSize(side, side),
            filterQuality = FilterQuality.None
        )
    }
}
