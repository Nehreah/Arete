package com.renea.arete_social.gui.auth.perfil

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import com.renea.arete_social.gui.theme.pixelCorners
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal const val PESTANA_BITACORA = 0
internal const val PESTANA_AMIGOS = 1
internal const val PESTANA_MENSAJES = 2
internal const val PESTANA_CARTAS = 3
internal const val PESTANA_LIBRERIA = 4

// Medidas de la cabecera, compartidas con el perfil de otras personas para que se vean igual.
internal val AlturaPortadaPerfil = 248.dp
internal val SolapePestanasPerfil = 30.dp
internal val AlturaPestanasPerfil = 62.dp

/** Divisor suave entre secciones del perfil. */
@Composable
internal fun DivisorOndulado(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
    Canvas(modifier = modifier) {
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = 0.8.dp.toPx()
        )
    }
}

/**
 * Fondo sutil de anillos concéntricos detrás del avatar cuando se requiere.
 */
@Composable
internal fun FondoRadarReticle(
    modifier: Modifier = Modifier
) {
    val reticleColorBase = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier) {
        val maxR = minOf(size.width, size.height) / 2f
        val reticleColor = reticleColorBase.copy(alpha = 0.08f)
        val stroke = Stroke(width = 1.dp.toPx())
        drawCircle(color = reticleColor, radius = maxR * 0.45f, style = stroke)
        drawCircle(color = reticleColor, radius = maxR * 0.78f, style = stroke)
    }
}

/**
 * Contenedor minimalista moderno para tarjetas del perfil.
 */
@Composable
internal fun TarjetaTacticalBox(
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
    cornerColor: Color = MaterialTheme.colorScheme.primary,
    backgroundColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit
) {
    val forma = RoundedCornerShape(20.dp)
    Surface(
        modifier = modifier.fillMaxWidth().pixelCorners(cornerColor.copy(alpha = .35f)),
        shape = forma,
        color = backgroundColor,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, borderColor)
    ) {
        content()
    }
}

/**
 * Ícono minimalista de pulso suave para tarjetas.
 */
@Composable
internal fun IconoOndaCardiaca(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
) {
    Canvas(modifier = modifier.size(width = 32.dp, height = 14.dp)) {
        val stroke = 1.4.dp.toPx()
        val h = size.height
        val w = size.width
        val cy = h / 2f
        drawLine(color, Offset(0f, cy), Offset(w * 0.32f, cy), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.32f, cy), Offset(w * 0.44f, cy - h * 0.4f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.44f, cy - h * 0.4f), Offset(w * 0.56f, cy + h * 0.4f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.56f, cy + h * 0.4f), Offset(w * 0.68f, cy), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.68f, cy), Offset(w, cy), stroke, StrokeCap.Round)
    }
}

/** Botón circular translúcido de la portada con iconografía limpia. */
@Composable
internal fun PerfilIconButton(texto: String, descripcion: String, onClick: () -> Unit) {
    val colorSuperficie = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
    val colorBorde = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
    val colorContenido = MaterialTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .size(48.dp)
            .shadow(4.dp, CircleShape, spotColor = Color.Black.copy(alpha = 0.18f))
            .clip(CircleShape)
            .background(colorSuperficie)
            .border(0.8.dp, colorBorde, CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = descripcion },
        contentAlignment = Alignment.Center
    ) {
        when (texto) {
            "✕" -> IconoCerrarVectorial(color = colorContenido, modifier = Modifier.size(14.dp))
            "▧" -> IconoFotoVectorial(color = colorContenido, modifier = Modifier.size(16.dp))
            "⚙" -> IconoEngranajeVectorial(color = colorContenido, modifier = Modifier.size(17.dp))
            else -> Text(texto, color = colorContenido, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun IconoCerrarVectorial(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val trazo = 1.7.dp.toPx()
        val m = 2.dp.toPx()
        drawLine(color, Offset(m, m), Offset(size.width - m, size.height - m), trazo, StrokeCap.Round)
        drawLine(color, Offset(size.width - m, m), Offset(m, size.height - m), trazo, StrokeCap.Round)
    }
}

@Composable
internal fun IconoFotoVectorial(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val trazo = 1.5.dp.toPx()
        val rect = Rect(w * 0.1f, h * 0.16f, w * 0.9f, h * 0.84f)
        val r = 2.5.dp.toPx()
        drawPath(Path().apply { addRoundRect(RoundRect(rect, CornerRadius(r, r))) }, color, style = Stroke(trazo))
        drawCircle(color, radius = w * 0.08f, center = Offset(w * 0.34f, h * 0.38f))
        val montana = Path().apply {
            moveTo(w * 0.16f, h * 0.78f)
            lineTo(w * 0.44f, h * 0.52f)
            lineTo(w * 0.62f, h * 0.68f)
            lineTo(w * 0.74f, h * 0.56f)
            lineTo(w * 0.86f, h * 0.78f)
        }
        drawPath(montana, color, style = Stroke(trazo, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun IconoEngranajeVectorial(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val trazo = 1.55.dp.toPx()
        val rExterior = size.minDimension * 0.33f
        val rDiente = size.minDimension * 0.46f
        drawCircle(color, radius = size.minDimension * 0.15f, center = Offset(cx, cy), style = Stroke(trazo))
        drawCircle(color, radius = rExterior, center = Offset(cx, cy), style = Stroke(trazo))
        for (i in 0 until 8) {
            val ang = Math.toRadians(i * 45.0)
            val cosA = kotlin.math.cos(ang).toFloat()
            val sinA = kotlin.math.sin(ang).toFloat()
            drawLine(
                color = color,
                start = Offset(cx + cosA * rExterior, cy + sinA * rExterior),
                end = Offset(cx + cosA * rDiente, cy + sinA * rDiente),
                strokeWidth = trazo,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Barra de pestañas del perfil propio: dock flotante minimalista con iconografía vectorial.
 */
@Composable
internal fun BarraPestanasPerfil(
    pestanaActiva: Int,
    onPestanaCambia: (Int) -> Unit,
    numBitacora: Int,
    numAmigos: Int,
    numSolicitudes: Int,
    numMensajes: Int,
    numCartasSinLeer: Int,
    numObras: Int
) {
    val items = listOf(
        Triple("bitacora", "Bitácora", numBitacora),
        Triple("amigos", "Amigos", numAmigos),
        Triple("mensajes", "Mensajes", numMensajes),
        Triple("cartas", "Cartas", 0),
        Triple("libreria", "Librería", numObras)
    )
    val insignias = mapOf(PESTANA_AMIGOS to numSolicitudes, PESTANA_CARTAS to numCartasSinLeer)
    BarraPestanasSocial(items, insignias, pestanaActiva, onPestanaCambia)
}

/**
 * Barra de pestañas flotante compartida entre el perfil propio y el público.
 * [items] = (clave/icono, título, contador); [insignias] = índice -> avisos pendientes.
 */
@Composable
fun BarraPestanasSocial(
    items: List<Triple<String, String, Int>>,
    insignias: Map<Int, Int>,
    pestanaActiva: Int,
    onPestanaCambia: (Int) -> Unit
) {
    val formaDock = RoundedCornerShape(22.dp)
    val formaTab = RoundedCornerShape(16.dp)
    val colorPrimario = MaterialTheme.colorScheme.primary
    val colorBorde = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)

    Surface(
        modifier = Modifier.fillMaxSize().pixelCorners(colorPrimario.copy(alpha = .35f)),
        shape = formaDock,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        border = androidx.compose.foundation.BorderStroke(0.8.dp, colorBorde)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .selectableGroup()
                .padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, item ->
                val selected = pestanaActiva == index
                val fondoTab by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    animationSpec = tween(200),
                    label = "tab_bg"
                )
                val colorContenido by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(200),
                    label = "tab_fg"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(formaTab)
                        .background(fondoTab)
                        .selectable(selected = selected, role = Role.Tab) { onPestanaCambia(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            IconoPestanaSocial(
                                clave = item.first,
                                titulo = item.second,
                                color = colorContenido,
                                modifier = Modifier.size(16.dp)
                            )
                            if (item.third > 0) {
                                Text(
                                    text = item.third.toString(),
                                    color = colorContenido,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = item.second,
                            color = colorContenido,
                            fontSize = 9.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val pendientes = insignias[index] ?: 0
                    if (pendientes > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 2.dp, end = 4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error)
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = pendientes.toString(),
                                color = MaterialTheme.colorScheme.onError,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun IconoPestanaSocial(
    clave: String,
    titulo: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val tipo = clave.lowercase().ifBlank { titulo.lowercase() }
    val trazo = 1.55f
    when {
        tipo == "bitacora" || titulo.equals("Bitácora", ignoreCase = true) || clave == "▤" -> {
            Canvas(modifier = modifier) {
                val w = size.width; val h = size.height; val sw = trazo.dp.toPx()
                val rect = Rect(w * 0.16f, h * 0.12f, w * 0.84f, h * 0.88f)
                drawPath(Path().apply { addRoundRect(RoundRect(rect, CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()))) }, color, style = Stroke(sw))
                drawLine(color, Offset(w * 0.30f, h * 0.36f), Offset(w * 0.70f, h * 0.36f), sw * 0.9f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.30f, h * 0.54f), Offset(w * 0.70f, h * 0.54f), sw * 0.9f, StrokeCap.Round)
                drawLine(color, Offset(w * 0.30f, h * 0.72f), Offset(w * 0.54f, h * 0.72f), sw * 0.9f, StrokeCap.Round)
            }
        }
        tipo == "amigos" || titulo.equals("Amigos", ignoreCase = true) || clave == "♡" -> {
            Canvas(modifier = modifier) {
                val w = size.width; val h = size.height; val sw = trazo.dp.toPx()
                drawCircle(color, radius = w * 0.18f, center = Offset(w * 0.42f, h * 0.30f), style = Stroke(sw))
                val frente = Path().apply {
                    moveTo(w * 0.14f, h * 0.86f)
                    cubicTo(w * 0.16f, h * 0.60f, w * 0.28f, h * 0.54f, w * 0.42f, h * 0.54f)
                    cubicTo(w * 0.56f, h * 0.54f, w * 0.68f, h * 0.60f, w * 0.70f, h * 0.86f)
                }
                drawPath(frente, color, style = Stroke(sw, cap = StrokeCap.Round))
                drawCircle(color, radius = w * 0.13f, center = Offset(w * 0.72f, h * 0.30f), style = Stroke(sw * 0.9f))
                val atras = Path().apply {
                    moveTo(w * 0.68f, h * 0.56f)
                    cubicTo(w * 0.78f, h * 0.56f, w * 0.86f, h * 0.62f, w * 0.88f, h * 0.82f)
                }
                drawPath(atras, color, style = Stroke(sw * 0.9f, cap = StrokeCap.Round))
            }
        }
        tipo == "mensajes" || titulo.equals("Mensajes", ignoreCase = true) || clave == "✉" -> {
            Canvas(modifier = modifier) {
                val w = size.width; val h = size.height; val sw = trazo.dp.toPx()
                val rect = Rect(w * 0.12f, h * 0.18f, w * 0.88f, h * 0.76f)
                drawPath(Path().apply { addRoundRect(RoundRect(rect, CornerRadius(3.dp.toPx(), 3.dp.toPx()))) }, color, style = Stroke(sw))
                val r = 1.0.dp.toPx()
                drawCircle(color, r, Offset(w * 0.34f, h * 0.47f))
                drawCircle(color, r, Offset(w * 0.50f, h * 0.47f))
                drawCircle(color, r, Offset(w * 0.66f, h * 0.47f))
            }
        }
        tipo == "cartas" || titulo.equals("Cartas", ignoreCase = true) || clave == "✎" -> {
            Canvas(modifier = modifier) {
                val w = size.width; val h = size.height; val sw = trazo.dp.toPx()
                val rect = Rect(w * 0.12f, h * 0.22f, w * 0.88f, h * 0.80f)
                drawPath(Path().apply { addRoundRect(RoundRect(rect, CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()))) }, color, style = Stroke(sw))
                val solapa = Path().apply {
                    moveTo(w * 0.14f, h * 0.26f)
                    lineTo(w * 0.50f, h * 0.54f)
                    lineTo(w * 0.86f, h * 0.26f)
                }
                drawPath(solapa, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        tipo == "libreria" || titulo.equals("Librería", ignoreCase = true) || clave == "❦" -> {
            Canvas(modifier = modifier) {
                val w = size.width; val h = size.height; val sw = trazo.dp.toPx()
                val libro = Path().apply {
                    moveTo(w * 0.50f, h * 0.26f)
                    cubicTo(w * 0.36f, h * 0.18f, w * 0.20f, h * 0.20f, w * 0.12f, h * 0.26f)
                    lineTo(w * 0.12f, h * 0.80f)
                    cubicTo(w * 0.22f, h * 0.74f, w * 0.36f, h * 0.74f, w * 0.50f, h * 0.82f)
                    cubicTo(w * 0.64f, h * 0.74f, w * 0.78f, h * 0.74f, w * 0.88f, h * 0.80f)
                    lineTo(w * 0.88f, h * 0.26f)
                    cubicTo(w * 0.80f, h * 0.20f, w * 0.64f, h * 0.18f, w * 0.50f, h * 0.26f)
                    close()
                }
                drawPath(libro, color, style = Stroke(sw, join = StrokeJoin.Round))
                drawLine(color, Offset(w * 0.50f, h * 0.26f), Offset(w * 0.50f, h * 0.82f), sw * 0.9f, StrokeCap.Round)
            }
        }
        else -> Text(clave, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}
