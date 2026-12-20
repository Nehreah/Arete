package com.renea.arete_social.gui.theme.icons

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

/** Trazos comunes; cada juego conserva sus tamaños y proporciones originales. */
internal object IconosJuegos {
    @Composable
    fun Cerrar(color: Color, modifier: Modifier, margen: Float) {
        Canvas(modifier) {
            val stroke = size.minDimension * 0.13f
            val pad = size.minDimension * margen
            drawLine(color, Offset(pad, pad), Offset(size.width - pad, size.height - pad), stroke, StrokeCap.Round)
            drawLine(color, Offset(size.width - pad, pad), Offset(pad, size.height - pad), stroke, StrokeCap.Round)
        }
    }

    @Composable
    fun Volver(color: Color, modifier: Modifier, borde: Float, punta: Float) {
        Canvas(modifier) {
            val stroke = size.minDimension * 0.11f
            val path = Path().apply {
                moveTo(size.width * borde, size.height * 0.22f)
                lineTo(size.width * punta, size.height * 0.50f)
                lineTo(size.width * borde, size.height * 0.78f)
            }
            drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Pausar(color: Color, modifier: Modifier, margenVertical: Float, alturaBarras: Float) {
        Canvas(modifier) {
            val anchoBarra = size.width * 0.24f
            val radio = CornerRadius(anchoBarra / 2f)
            val tamano = Size(anchoBarra, size.height * alturaBarras)
            val y = size.height * margenVertical
            drawRoundRect(color, Offset(size.width * 0.20f, y), tamano, radio)
            drawRoundRect(color, Offset(size.width * 0.56f, y), tamano, radio)
        }
    }

    @Composable
    fun Jugar(color: Color, modifier: Modifier) {
        Canvas(modifier) {
            val path = Path().apply {
                moveTo(size.width * 0.28f, size.height * 0.18f)
                lineTo(size.width * 0.82f, size.height * 0.50f)
                lineTo(size.width * 0.28f, size.height * 0.82f)
                close()
            }
            drawPath(path, color)
        }
    }

    @Composable
    fun Estrella(color: Color, modifier: Modifier) {
        Canvas(modifier) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outer = size.minDimension * 0.46f
            val inner = size.minDimension * 0.20f
            val path = Path().apply {
                for (i in 0 until 10) {
                    val r = if (i % 2 == 0) outer else inner
                    val angle = Math.toRadians((-90 + i * 36).toDouble())
                    val x = (cx + r * cos(angle)).toFloat()
                    val y = (cy + r * sin(angle)).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(path, color)
        }
    }
}
