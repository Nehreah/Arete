package com.renea.arete_social.gui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Fondo base Aréte Nocturno con destellos sutiles en esquinas.
 * Puramente visual: no intercepta gestos ni modifica la navegación.
 */
@Composable
fun AreteNightBackground(
    modifier: Modifier = Modifier,
    showCornerGlow: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val neon = LocalAreteNeonColors.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(neon.background)
    ) {
        if (neon.isDark && showCornerGlow) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val topRadius = size.minDimension * 0.58f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(neon.neonRed.copy(alpha = 0.08f), Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.06f),
                        radius = topRadius
                    ),
                    radius = topRadius,
                    center = Offset(size.width * 0.92f, size.height * 0.06f)
                )
                val bottomRadius = size.minDimension * 0.65f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(neon.accent.copy(alpha = 0.10f), Color.Transparent),
                        center = Offset(size.width * 0.08f, size.height * 0.92f),
                        radius = bottomRadius
                    ),
                    radius = bottomRadius,
                    center = Offset(size.width * 0.08f, size.height * 0.92f)
                )
                // Arcos sutiles decorativos en esquinas de baja opacidad
                drawArc(
                    color = neon.borderSubtle.copy(alpha = 0.22f),
                    startAngle = 180f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(size.width - 140f, -60f),
                    size = androidx.compose.ui.geometry.Size(200f, 200f),
                    style = Stroke(width = 1.5f)
                )
            }
        }
        content()
    }
}
