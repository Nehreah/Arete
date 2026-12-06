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
 * Horca y muñeco con orejas de gato. [etapa] va de 0 a [ETAPAS_MUNECO]: 1 cabeza, 2 cuerpo,
 * 3 y 4 brazos, 5 y 6 piernas. Todo se dibuja con trazos (sin imágenes). El avance del muñeco
 * nunca es lo único que informa de los errores: la pantalla también los escribe y los anuncia.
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
        val trazo = (w * 0.028f).coerceAtLeast(3f)

        // Horca (siempre)
        drawLine(color = colorHorca, start = Offset(w * 0.10f, h * 0.95f), end = Offset(w * 0.60f, h * 0.95f), strokeWidth = trazo, cap = StrokeCap.Round)
        drawLine(color = colorHorca, start = Offset(w * 0.25f, h * 0.95f), end = Offset(w * 0.25f, h * 0.05f), strokeWidth = trazo, cap = StrokeCap.Round)
        drawLine(color = colorHorca, start = Offset(w * 0.25f, h * 0.05f), end = Offset(w * 0.70f, h * 0.05f), strokeWidth = trazo, cap = StrokeCap.Round)
        drawLine(color = colorHorca, start = Offset(w * 0.70f, h * 0.05f), end = Offset(w * 0.70f, h * 0.17f), strokeWidth = trazo, cap = StrokeCap.Round)

        val cx = w * 0.70f
        val radio = w * 0.07f
        val cabezaY = h * 0.17f + radio
        val cuelloY = cabezaY + radio
        val caderaY = h * 0.62f

        if (etapa >= 1) {
            drawCircle(color = colorFigura, radius = radio, center = Offset(cx, cabezaY), style = Stroke(width = trazo))
            // Orejas de gato (dos triángulos sobre la cabeza)
            for (lado in listOf(-1f, 1f)) {
                val oreja = Path().apply {
                    moveTo(cx + lado * radio * 0.95f, cabezaY - radio * 0.35f)
                    lineTo(cx + lado * radio * 0.85f, cabezaY - radio * 1.45f)
                    lineTo(cx + lado * radio * 0.15f, cabezaY - radio * 0.95f)
                    close()
                }
                drawPath(path = oreja, color = colorFigura, style = Stroke(width = trazo, join = StrokeJoin.Round))
            }
        }
        if (etapa >= 2) {
            drawLine(color = colorFigura, start = Offset(cx, cuelloY), end = Offset(cx, caderaY), strokeWidth = trazo, cap = StrokeCap.Round)
        }
        if (etapa >= 3) {
            drawLine(color = colorFigura, start = Offset(cx, h * 0.42f), end = Offset(cx - w * 0.12f, h * 0.53f), strokeWidth = trazo, cap = StrokeCap.Round)
        }
        if (etapa >= 4) {
            drawLine(color = colorFigura, start = Offset(cx, h * 0.42f), end = Offset(cx + w * 0.12f, h * 0.53f), strokeWidth = trazo, cap = StrokeCap.Round)
        }
        if (etapa >= 5) {
            drawLine(color = colorFigura, start = Offset(cx, caderaY), end = Offset(cx - w * 0.10f, h * 0.80f), strokeWidth = trazo, cap = StrokeCap.Round)
        }
        if (etapa >= 6) {
            drawLine(color = colorFigura, start = Offset(cx, caderaY), end = Offset(cx + w * 0.10f, h * 0.80f), strokeWidth = trazo, cap = StrokeCap.Round)
        }
    }
}
