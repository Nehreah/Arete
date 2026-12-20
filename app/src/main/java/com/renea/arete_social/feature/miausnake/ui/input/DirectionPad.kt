package com.renea.arete_social.feature.miausnake.ui.input

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.ui.theme.GamePalette

/**
 * Cruceta táctil minimalista. Cada zona mide [zone] dp (≥ 56 dp) y reacciona al presionar.
 */
@Composable
fun DirectionPad(
    onDirection: (Direction) -> Unit,
    modifier: Modifier = Modifier,
    palette: GamePalette = GamePalette.Olive,
    zone: Dp = 64.dp
) {
    Box(modifier.size(zone * 3)) {
        Box(
            Modifier
                .align(Alignment.Center)
                .size(zone * 0.42f)
                .clip(CircleShape)
                .background(palette.surfaceSubtle)
                .border(1.dp, palette.borderSubtle, CircleShape)
        )
        PadZone(Direction.UP, "Arriba", Alignment.TopCenter, zone, palette, onDirection)
        PadZone(Direction.DOWN, "Abajo", Alignment.BottomCenter, zone, palette, onDirection)
        PadZone(Direction.LEFT, "Izquierda", Alignment.CenterStart, zone, palette, onDirection)
        PadZone(Direction.RIGHT, "Derecha", Alignment.CenterEnd, zone, palette, onDirection)
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.PadZone(
    dir: Direction,
    label: String,
    align: Alignment,
    zone: Dp,
    palette: GamePalette,
    onDirection: (Direction) -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val current by rememberUpdatedState(onDirection)
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .align(align)
            .size(zone)
            .clip(shape)
            .border(1.dp, if (pressed) palette.food else palette.borderSubtle, shape)
            .background(if (pressed) palette.accentSoft else palette.panel)
            .semantics {
                contentDescription = label
                role = Role.Button
                onClick(label = label) { current(dir); true }
            }
            .pointerInput(dir) {
                detectTapGestures(onPress = {
                    pressed = true
                    current(dir)
                    tryAwaitRelease()
                    pressed = false
                })
            }
    ) {
        Canvas(Modifier.size(zone)) {
            val s = size.width
            val deg = when (dir) {
                Direction.UP -> 0f
                Direction.RIGHT -> 90f
                Direction.DOWN -> 180f
                Direction.LEFT -> 270f
            }
            rotate(deg, pivot = center) {
                val path = Path().apply {
                    moveTo(s * 0.34f, s * 0.58f)
                    lineTo(s * 0.50f, s * 0.38f)
                    lineTo(s * 0.66f, s * 0.58f)
                }
                drawPath(
                    path,
                    if (pressed) palette.food else palette.text,
                    style = Stroke(width = s * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    }
}
