package com.renea.arete_social.feature.ahorcado.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * Horca minimalista y figura de gato con trazos redondeados.
 * [etapa] va de 0 a [ETAPAS_MUNECO]: 1 cabeza, 2 cuerpo, 3 y 4 brazos, 5 y 6 piernas.
 */
@Composable
fun Muneco(
    etapa: Int,
    colorHorca: Color,
    colorFigura: Color,
    descripcion: String,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.aspectRatio(1f).semantics { contentDescription = descripcion }) {
        val w = size.width
        val h = size.height
        val trazoHorca = (w * 0.026f).coerceAtLeast(3f)
        val trazoFigura = (w * 0.030f).coerceAtLeast(3.2f)

        // Horca con refuerzo diagonal sutil
        drawLine(color = colorHorca, start = Offset(w * 0.12f, h * 0.93f), end = Offset(w * 0.54f, h * 0.93f), strokeWidth = trazoHorca, cap = StrokeCap.Round)
        drawLine(color = colorHorca, start = Offset(w * 0.26f, h * 0.93f), end = Offset(w * 0.26f, h * 0.08f), strokeWidth = trazoHorca, cap = StrokeCap.Round)
        drawLine(color = colorHorca, start = Offset(w * 0.26f, h * 0.08f), end = Offset(w * 0.68f, h * 0.08f), strokeWidth = trazoHorca, cap = StrokeCap.Round)
        drawLine(color = colorHorca, start = Offset(w * 0.26f, h * 0.22f), end = Offset(w * 0.40f, h * 0.08f), strokeWidth = trazoHorca, cap = StrokeCap.Round)
        drawLine(color = colorHorca, start = Offset(w * 0.68f, h * 0.08f), end = Offset(w * 0.68f, h * 0.19f), strokeWidth = trazoHorca, cap = StrokeCap.Round)

        val cx = w * 0.68f
        val radio = w * 0.075f
        val cabezaY = h * 0.19f + radio
        val cuelloY = cabezaY + radio
        val caderaY = h * 0.62f

        if (etapa >= 1) {
            drawCircle(color = colorFigura, radius = radio, center = Offset(cx, cabezaY), style = Stroke(width = trazoFigura))
            for (lado in listOf(-1f, 1f)) {
                val oreja = Path().apply {
                    moveTo(cx + lado * radio * 0.92f, cabezaY - radio * 0.35f)
                    lineTo(cx + lado * radio * 0.82f, cabezaY - radio * 1.42f)
                    lineTo(cx + lado * radio * 0.18f, cabezaY - radio * 0.94f)
                    close()
                }
                drawPath(path = oreja, color = colorFigura, style = Stroke(width = trazoFigura, join = StrokeJoin.Round))
            }
        }
        if (etapa >= 2) {
            drawLine(color = colorFigura, start = Offset(cx, cuelloY), end = Offset(cx, caderaY), strokeWidth = trazoFigura, cap = StrokeCap.Round)
        }
        if (etapa >= 3) {
            drawLine(color = colorFigura, start = Offset(cx, h * 0.43f), end = Offset(cx - w * 0.12f, h * 0.54f), strokeWidth = trazoFigura, cap = StrokeCap.Round)
        }
        if (etapa >= 4) {
            drawLine(color = colorFigura, start = Offset(cx, h * 0.43f), end = Offset(cx + w * 0.12f, h * 0.54f), strokeWidth = trazoFigura, cap = StrokeCap.Round)
        }
        if (etapa >= 5) {
            drawLine(color = colorFigura, start = Offset(cx, caderaY), end = Offset(cx - w * 0.10f, h * 0.79f), strokeWidth = trazoFigura, cap = StrokeCap.Round)
        }
        if (etapa >= 6) {
            drawLine(color = colorFigura, start = Offset(cx, caderaY), end = Offset(cx + w * 0.10f, h * 0.79f), strokeWidth = trazoFigura, cap = StrokeCap.Round)
        }
    }
}
