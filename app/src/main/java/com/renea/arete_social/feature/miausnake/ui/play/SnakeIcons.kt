package com.renea.arete_social.feature.miausnake.ui.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Íconos vectoriales minimalistas dibujados con Canvas para Miau Snake (sin assets externos). */
internal object SnakeIcons {

    @Composable
    fun Close(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
        Canvas(modifier) {
            val stroke = size.minDimension * 0.13f
            val pad = size.minDimension * 0.24f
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
                moveTo(w * 0.60f, h * 0.22f)
                lineTo(w * 0.30f, h * 0.50f)
                lineTo(w * 0.60f, h * 0.78f)
            }
            drawPath(p, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun ChevronLeft(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val stroke = size.minDimension * 0.12f
            val p = Path().apply {
                moveTo(w * 0.62f, h * 0.24f)
                lineTo(w * 0.36f, h * 0.50f)
                lineTo(w * 0.62f, h * 0.76f)
            }
            drawPath(p, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun ChevronRight(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val stroke = size.minDimension * 0.12f
            val p = Path().apply {
                moveTo(w * 0.38f, h * 0.24f)
                lineTo(w * 0.64f, h * 0.50f)
                lineTo(w * 0.38f, h * 0.76f)
            }
            drawPath(p, color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    @Composable
    fun Play(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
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
    fun MapGrid(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
        Canvas(modifier) {
            val w = size.width
            val gap = w * 0.14f
            val cell = (w - gap * 3f) / 2f
            val r = CornerRadius(cell * 0.28f)
            drawRoundRect(color, Offset(gap, gap), Size(cell, cell), r)
            drawRoundRect(color, Offset(gap * 2f + cell, gap), Size(cell, cell), r)
            drawRoundRect(color, Offset(gap, gap * 2f + cell), Size(cell, cell), r)
            drawRoundRect(color, Offset(gap * 2f + cell, gap * 2f + cell), Size(cell, cell), r)
        }
    }

    @Composable
    fun Trophy(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val stroke = size.minDimension * 0.10f
            val cup = Path().apply {
                moveTo(w * 0.28f, h * 0.18f)
                lineTo(w * 0.72f, h * 0.18f)
                lineTo(w * 0.66f, h * 0.50f)
                quadraticTo(w * 0.50f, h * 0.66f, w * 0.34f, h * 0.50f)
                close()
            }
            drawPath(cup, color, style = Stroke(width = stroke, join = StrokeJoin.Round))
            drawLine(color, Offset(w * 0.50f, h * 0.60f), Offset(w * 0.50f, h * 0.78f), stroke, StrokeCap.Round)
            drawLine(color, Offset(w * 0.32f, h * 0.80f), Offset(w * 0.68f, h * 0.80f), stroke, StrokeCap.Round)
        }
    }

    @Composable
    fun Sliders(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val stroke = size.minDimension * 0.10f
            val r = size.minDimension * 0.10f
            val rows = listOf(0.26f to 0.35f, 0.50f to 0.68f, 0.74f to 0.42f)
            for ((yFrac, knobFrac) in rows) {
                val y = h * yFrac
                drawLine(color, Offset(w * 0.14f, y), Offset(w * 0.86f, y), stroke, StrokeCap.Round)
                drawCircle(color, r, Offset(w * knobFrac, y))
            }
        }
    }

    @Composable
    fun Cat(color: Color, modifier: Modifier = Modifier.size(22.dp)) {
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
    fun Signal(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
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
    fun QrBadge(color: Color, modifier: Modifier = Modifier.size(20.dp)) {
        Canvas(modifier) {
            val w = size.width
            val stroke = size.minDimension * 0.09f
            val box = w * 0.28f
            val pad = w * 0.14f
            drawRect(color, Offset(pad, pad), Size(box, box), style = Stroke(stroke))
            drawRect(color, Offset(w - pad - box, pad), Size(box, box), style = Stroke(stroke))
            drawRect(color, Offset(pad, w - pad - box), Size(box, box), style = Stroke(stroke))
            drawRect(color, Offset(w * 0.58f, w * 0.58f), Size(w * 0.14f, w * 0.14f))
            drawRect(color, Offset(w * 0.74f, w * 0.74f), Size(w * 0.12f, w * 0.12f))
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
                    val x = (cx + r * kotlin.math.cos(angle)).toFloat()
                    val y = (cy + r * kotlin.math.sin(angle)).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            drawPath(path, color)
        }
    }

    @Composable
    fun Pause(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            val barW = w * 0.24f
            val r = CornerRadius(barW / 2f)
            drawRoundRect(color, Offset(w * 0.20f, h * 0.15f), Size(barW, h * 0.70f), r)
            drawRoundRect(color, Offset(w * 0.56f, h * 0.15f), Size(barW, h * 0.70f), r)
        }
    }
}
