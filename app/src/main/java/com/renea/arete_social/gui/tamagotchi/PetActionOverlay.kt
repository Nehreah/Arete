package com.renea.arete_social.gui.tamagotchi

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.gui.tamagotchi.theme.DangerRed
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

/**
 * Acciones con animación. Textos cortos y claros con efectos visuales ligeros y orgánicos.
 */
enum class PetActionType(val title: String, val subtitle: String, val color: Color) {
    FEED("¡Ñam ñam!", "Se está llenando de energía", PetPalette.Health),
    PLAY("¡A jugar!", "Se divierte contigo (+XP)", PetPalette.NeonCyan),
    CLEAN("Análisis completo", "Quedó como nueva", PetPalette.Hygiene),
    SLEEP("Descansando", "Recargando energía", PetPalette.RestIndigo),
    HEAL("Medicina", "Se siente mucho mejor", DangerRed),
    TRAIN("¡Modo turbo!", "Gana el doble de XP un rato", PetPalette.NeonGold),
    REBOOT("Reiniciando…", "Vuelve a estar en línea", PetPalette.NeonMagenta)
}

/**
 * Capa animada ligera que acompaña una acción sin tapar ni oscurecer a la mascota.
 */
@Composable
fun PetActionOverlay(
    actionType: PetActionType?,
    onAnimationEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(actionType) {
        if (actionType != null) {
            visible = true
            delay(1900L)
            visible = false
            delay(250L)
            onAnimationEnd()
        } else {
            visible = false
        }
    }

    AnimatedVisibility(
        visible = visible && actionType != null,
        enter = fadeIn(tween(220)),
        exit = fadeOut(tween(250)),
        modifier = modifier.fillMaxSize()
    ) {
        if (actionType == null) return@AnimatedVisibility
        val scheme = MaterialTheme.colorScheme

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            when (actionType) {
                PetActionType.FEED -> GentleParticlesAnimation(actionType.color)
                PetActionType.PLAY, PetActionType.REBOOT -> OrbitAnimation(actionType.color)
                PetActionType.CLEAN -> BubbleSweepAnimation(actionType.color)
                PetActionType.SLEEP -> CalmHaloAnimation(actionType.color)
                PetActionType.HEAL -> HealHaloAnimation(actionType.color)
                PetActionType.TRAIN -> BurstHaloAnimation(actionType.color)
            }

            // Pill limpio del tema en la base del escenario
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.surface.copy(alpha = 0.94f))
                    .border(1.dp, actionType.color.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = actionType.title,
                        color = actionType.color,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = actionType.subtitle,
                        color = scheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun GentleParticlesAnimation(color: Color) {
    val infinite = rememberInfiniteTransition(label = "particlesAnim")
    val progress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "p"
    )
    Canvas(Modifier.fillMaxSize()) {
        val cols = listOf(0.26f, 0.38f, 0.50f, 0.62f, 0.74f)
        cols.forEachIndexed { i, rx ->
            val p = (progress + i * 0.2f) % 1f
            val y = size.height * (0.25f + p * 0.45f)
            drawCircle(
                color = color.copy(alpha = (1f - p) * 0.7f),
                radius = 4.dp.toPx(),
                center = Offset(size.width * rx, y)
            )
        }
    }
}

@Composable
private fun OrbitAnimation(color: Color) {
    val infinite = rememberInfiniteTransition(label = "orbitAnim")
    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "rot"
    )
    Canvas(Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.30f
        val base = Math.toRadians(rotation.toDouble())
        for (i in 0 until 5) {
            val a = base + i * (2 * Math.PI / 5)
            drawCircle(
                color = color.copy(alpha = 0.65f),
                radius = 4.5.dp.toPx(),
                center = Offset(cx + r * cos(a).toFloat(), cy + r * 0.55f * sin(a).toFloat())
            )
        }
    }
}

@Composable
private fun BubbleSweepAnimation(color: Color) {
    val infinite = rememberInfiniteTransition(label = "bubbleAnim")
    val progress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "bub"
    )
    Canvas(Modifier.fillMaxSize()) {
        val xs = listOf(0.32f, 0.44f, 0.56f, 0.68f)
        xs.forEachIndexed { i, rx ->
            val p = (progress + i * 0.25f) % 1f
            val y = size.height * (0.72f - p * 0.48f)
            drawCircle(
                color = color.copy(alpha = (1f - p) * 0.65f),
                radius = (4 + i % 3 * 2).dp.toPx(),
                center = Offset(size.width * rx, y),
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
    }
}

@Composable
private fun CalmHaloAnimation(color: Color) {
    val infinite = rememberInfiniteTransition(label = "calmHalo")
    val scale by infinite.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "scale"
    )
    Canvas(Modifier.fillMaxSize()) {
        drawCircle(
            color = color.copy(alpha = 0.16f),
            radius = size.minDimension * 0.32f * scale,
            center = Offset(size.width / 2f, size.height / 2f)
        )
    }
}

@Composable
private fun HealHaloAnimation(color: Color) {
    val infinite = rememberInfiniteTransition(label = "healHalo")
    val pulse by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pulse"
    )
    Canvas(Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawCircle(
            color = color.copy(alpha = pulse * 0.35f),
            radius = size.minDimension * 0.30f,
            center = Offset(cx, cy),
            style = Stroke(width = 2.5.dp.toPx())
        )
    }
}

@Composable
private fun BurstHaloAnimation(color: Color) {
    val infinite = rememberInfiniteTransition(label = "burstHalo")
    val alpha by infinite.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(tween(400), RepeatMode.Reverse),
        label = "burst"
    )
    Canvas(Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.35f
        drawCircle(
            brush = Brush.radialGradient(
                listOf(color.copy(alpha = alpha * 0.45f), Color.Transparent),
                center = Offset(cx, cy),
                radius = r
            ),
            center = Offset(cx, cy),
            radius = r
        )
    }
}
