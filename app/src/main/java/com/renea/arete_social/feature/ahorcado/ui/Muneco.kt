package com.renea.arete_social.feature.ahorcado.ui

import androidx.compose.foundation.Canvas
import com.renea.arete_social.feature.ahorcado.core.Fin
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * Terminal digital y Michi pixel art.
 * [etapa] va de 0 a [ETAPAS_MUNECO]: intensidad visual de corrupción, sin modificar las reglas.
 */
@Composable
fun Muneco(
    etapa: Int,
    colorHorca: Color,
    colorFigura: Color,
    descripcion: String,
    modifier: Modifier = Modifier,
    fin: Fin? = null,
    animacionActiva: Boolean = true,
    expresion: String = "normal"
) {
    val floor = pixelAsset("floor")
    val neon = pixelAsset("floor_neon")
    val wall = pixelAsset("wall")
    val terminal = pixelAsset("terminal")
    val cat = pixelAsset("michi_idle")
    val retrato = when (fin) {
        Fin.RESUELTO -> "victory"
        Fin.SIN_INTENTOS, Fin.SIN_TIEMPO -> "defeat"
        null -> expresion.takeIf { it in setOf("normal", "thinking", "correct", "error") } ?: "normal"
    }
    val face = pixelAsset("face_$retrato") ?: pixelAsset("face_normal")
    val corruption = pixelAsset("corruption_${etapa.coerceIn(0,6)}")
    val tick = remember { mutableIntStateOf(0) }
    LaunchedEffect(fin, animacionActiva) {
        if (fin != null) tick.intValue = 0
        while (fin == null && animacionActiva) {
            delay(120L)
            tick.intValue = (tick.intValue + 1) % 120
        }
    }
    val areteNeon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    Canvas(modifier = modifier.aspectRatio(1f).semantics { contentDescription = descripcion }) {
        val n = size.width.toInt()
        if (n < 4) return@Canvas
        val tile = n / 4
        for (y in 0..3) for (x in 0..3) {
            pixel(if (y < 2) wall else if (y == 2 && x >= 2) neon else floor, x*tile, y*tile, if(x==3) n-x*tile else tile, if(y==3) n-y*tile else tile)
        }
        drawOval(Color.Black.copy(alpha = 0.30f), topLeft = Offset(n * 0.08f, n * 0.82f), size = androidx.compose.ui.geometry.Size(n * 0.36f, n * 0.07f))
        pixel(terminal, n*3/8, n/8, n*5/8, n*5/8)
        if (etapa > 0 && fin != Fin.RESUELTO) pixel(corruption, n*3/8, n/8, n*5/8, n*5/8)
        if (fin == null) {
            val phase = tick.intValue
            val unit = (n / 64).coerceAtLeast(1)
            val level = etapa.coerceIn(0, 6)
            // Keep effects inside the terminal display; never distort the cat sprite.
            val left = n * 49 / 100
            val top = n * 23 / 100
            val span = (n * 35 / 100).coerceAtLeast(1)
            val height = (n * 27 / 100).coerceAtLeast(1)
            val scan = top + (phase * unit * 2) % height
            drawRect(Color(0xFF78E5DF).copy(alpha = 0.24f), Offset(left.toFloat(), scan.toFloat()), androidx.compose.ui.geometry.Size(span.toFloat(), minOf(unit, top + height - scan).toFloat()))
            for (j in 0 until level) {
                val x = left + ((phase * 7 + j * 19) % span)
                val y = top + ((phase * 3 + j * 11) % height)
                val width = minOf(unit * (2 + j), left + span - x)
                drawRect(Color(0xFFFF91BA).copy(alpha = 0.35f + level * 0.05f), Offset(x.toFloat(), y.toFloat()), androidx.compose.ui.geometry.Size(width.toFloat(), minOf(unit, top + height - y).toFloat()))
            }
        }
        if (fin != null) {
            val left = n * 49 / 100f
            val top = n * 23 / 100f
            val w = n * 35 / 100f
            val h = n * 27 / 100f
            val u = (n / 64).coerceAtLeast(1).toFloat()
            val success = fin == Fin.RESUELTO
            val accent = if (success) Color(0xFF7CE6C4) else Color(0xFFFF91BA)
            drawRect(Color(0xFF152033), Offset(left, top), androidx.compose.ui.geometry.Size(w, h))
            val cx = left + w / 2
            val cy = top + h / 2
            if (success) {
                // Pixelated recovery check, independent of the game engine.
                for (j in 0..2) drawRect(accent, Offset(cx - 5*u + j*u, cy + j*u), androidx.compose.ui.geometry.Size(2*u, 2*u))
                for (j in 0..6) drawRect(accent, Offset(cx - 2*u + j*u, cy + 2*u - j*u), androidx.compose.ui.geometry.Size(2*u, 2*u))
            } else if (fin == Fin.SIN_TIEMPO) {
                drawRect(accent, Offset(cx-4*u, cy-4*u), androidx.compose.ui.geometry.Size(8*u, 8*u), style = Stroke(u))
                drawRect(accent, Offset(cx, cy-3*u), androidx.compose.ui.geometry.Size(u, 4*u))
                drawRect(accent, Offset(cx, cy), androidx.compose.ui.geometry.Size(3*u, u))
            } else {
                for (j in 0..6) {
                    drawRect(accent, Offset(cx-3*u+j*u, cy-3*u+j*u), androidx.compose.ui.geometry.Size(u,u))
                    drawRect(accent, Offset(cx+3*u-j*u, cy-3*u+j*u), androidx.compose.ui.geometry.Size(u,u))
                }
            }
        }
        pixel(cat, 0, n*3/8, n/2, n/2)
        pixel(face, n/16, n/16, n/4, n/4)
        val status = when (fin) {
            Fin.RESUELTO -> areteNeon.success
            Fin.SIN_INTENTOS, Fin.SIN_TIEMPO -> areteNeon.neonRed
            null -> areteNeon.accentBright
        }
        for (i in 0 until 6) {
            drawRect(if (fin == Fin.RESUELTO) status else if (i < etapa.coerceIn(0,6)) areteNeon.neonRed else status.copy(alpha = 0.55f),
                topLeft = Offset(n * (0.53f + i * 0.065f), n * 0.83f),
                size = androidx.compose.ui.geometry.Size(n * 0.045f, n * 0.025f))
        }
    }
}
