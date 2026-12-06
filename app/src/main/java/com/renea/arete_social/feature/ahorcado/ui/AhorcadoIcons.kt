package com.renea.arete_social.feature.ahorcado.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Íconos vectoriales minimalistas dibujados con Canvas para el Ahorcado de Michi. */
internal object AhorcadoIcons {

    @Composable
    fun Close(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
        Canvas(modifier) {
            val stroke = size.minDimension * 0.13f
            val pad = size.minDimension * 0.25f
            drawLine(color, Offset(pad, pad), Offset(size.width - pad, size.height - pad), stroke, StrokeCap.Round)
            drawLine(color, Offset(size.width - pad, pad), Offset(pad, size.height - pad), stroke, StrokeCap.Round)
        }
    }

    @Composable
    fun Back(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val stroke = size.minDimension * 0.11f
            val p = Path().apply {
                moveTo(w * 0.62f, h * 0.22f)
                lineTo(w * 0.32f, h * 0.50f)
                lineTo(w * 0.62f, h * 0.78f)
            }
            drawPath(p, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Pause(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val barW = w * 0.24f
            val r = CornerRadius(barW / 2f)
            drawRoundRect(color, Offset(w * 0.20f, h * 0.16f), Size(barW, h * 0.68f), r)
            drawRoundRect(color, Offset(w * 0.56f, h * 0.16f), Size(barW, h * 0.68f), r)
        }
    }

    @Composable
    fun Play(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val p = Path().apply {
                moveTo(w * 0.28f, h * 0.18f)
                lineTo(w * 0.82f, h * 0.50f)
                lineTo(w * 0.28f, h * 0.82f)
                close()
            }
            drawPath(p, color)
        }
    }

    @Composable
    fun Letters(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val stroke = size.minDimension * 0.10f
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.14f, h * 0.18f),
                size = Size(w * 0.72f, h * 0.64f),
                cornerRadius = CornerRadius(w * 0.16f),
                style = Stroke(width = stroke)
            )
            drawLine(color, Offset(w * 0.30f, h * 0.44f), Offset(w * 0.70f, h * 0.44f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.30f, h * 0.62f), Offset(w * 0.56f, h * 0.62f), stroke, StrokeCap.Round)
        }
    }

    @Composable
    fun Campaign(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val stroke = size.minDimension * 0.10f
            drawLine(color, Offset(w * 0.24f, h * 0.16f), Offset(w * 0.24f, h * 0.86f), stroke, StrokeCap.Round)
            val flag = Path().apply {
                moveTo(w * 0.24f, h * 0.18f)
                lineTo(w * 0.80f, h * 0.32f)
                lineTo(w * 0.24f, h * 0.52f)
                close()
            }
            drawPath(flag, color, style = Stroke(width = stroke, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Nearby(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val stroke = size.minDimension * 0.10f
            drawCircle(color, size.minDimension * 0.08f, Offset(w * 0.50f, h * 0.74f))
            drawArc(
                color = color,
                startAngle = 225f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(w * 0.28f, h * 0.44f),
                size = Size(w * 0.44f, h * 0.44f),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = color,
                startAngle = 220f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(w * 0.12f, h * 0.24f),
                size = Size(w * 0.76f, h * 0.76f),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
    }

    @Composable
    fun Star(color: Color, modifier: Modifier = Modifier.size(16.dp)) {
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

    @Composable
    fun Cat(color: Color, modifier: Modifier = Modifier.size(16.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val stroke = size.minDimension * 0.09f
            val head = Path().apply {
                moveTo(w * 0.20f, h * 0.44f)
                lineTo(w * 0.24f, h * 0.18f)
                lineTo(w * 0.40f, h * 0.32f)
                lineTo(w * 0.60f, h * 0.32f)
                lineTo(w * 0.76f, h * 0.18f)
                lineTo(w * 0.80f, h * 0.44f)
                quadraticTo(w * 0.82f, h * 0.82f, w * 0.50f, h * 0.82f)
                quadraticTo(w * 0.18f, h * 0.82f, w * 0.20f, h * 0.44f)
                close()
            }
            drawPath(head, color, style = Stroke(width = stroke, join = StrokeJoin.Round))
            drawCircle(color, size.minDimension * 0.055f, Offset(w * 0.38f, h * 0.54f))
            drawCircle(color, size.minDimension * 0.055f, Offset(w * 0.62f, h * 0.54f))
        }
    }

    @Composable
    fun Check(color: Color, modifier: Modifier = Modifier.size(16.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val stroke = size.minDimension * 0.13f
            val p = Path().apply {
                moveTo(w * 0.22f, h * 0.52f)
                lineTo(w * 0.42f, h * 0.72f)
                lineTo(w * 0.78f, h * 0.30f)
            }
            drawPath(p, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
