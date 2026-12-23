package com.renea.arete_social.gui.mapa

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Controles de navegación y orientación del mapa en Jetpack Compose puro
 * (Software Libre, sin dependencias privativas).
 */

/**
 * Brújula interactiva minimalista. Muestra la orientación actual del mapa y rota su aguja
 * apuntando al Norte magnético. Al pulsarla, orienta la cámara de nuevo hacia el Norte (bearing = 0°).
 */
@Composable
fun BrujulaTactico(
    bearing: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    siempreVisible: Boolean = false
) {
    val rotacionAguja by animateFloatAsState(
        targetValue = -bearing,
        animationSpec = spring(stiffness = 300f),
        label = "rotacion_brujula"
    )
    val desviadoDelNorte = abs(bearing) > 1.5f && abs(bearing - 360f) > 1.5f
    val colorSuperficie = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
    val colorBorde = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
    val colorAcento = MaterialTheme.colorScheme.primary
    val colorSur = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    AnimatedVisibility(
        visible = siempreVisible || desviadoDelNorte,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .shadow(6.dp, CircleShape, spotColor = Color.Black.copy(alpha = 0.25f))
                .clip(CircleShape)
                .background(colorSuperficie)
                .border(1.dp, colorBorde, CircleShape)
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(26.dp)
                    .rotate(rotacionAguja)
            ) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val radio = size.width * 0.44f

                drawCircle(
                    color = colorBorde,
                    radius = radio,
                    style = Stroke(width = 1.dp.toPx())
                )

                val agujaNorte = Path().apply {
                    moveTo(cx, cy - radio + 2.dp.toPx())
                    lineTo(cx + 3.2.dp.toPx(), cy)
                    lineTo(cx - 3.2.dp.toPx(), cy)
                    close()
                }
                drawPath(path = agujaNorte, color = colorAcento)

                val agujaSur = Path().apply {
                    moveTo(cx, cy + radio - 2.dp.toPx())
                    lineTo(cx + 3.2.dp.toPx(), cy)
                    lineTo(cx - 3.2.dp.toPx(), cy)
                    close()
                }
                drawPath(path = agujaSur, color = colorSur)

                drawCircle(color = colorSuperficie, radius = 1.6.dp.toPx())
            }
        }
    }
}

/**
 * Cápsula flotante de cámara: **Alejar · Brújula/Centrar · Acercar**.
 * Diseño translúcido limpio con iconografía vectorial trazada con precisión geométrica.
 */
@Composable
fun BarraControlesCamara(
    bearing: Float,
    siguiendoUsuario: Boolean,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onCentrar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorSuperficie = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
    val colorBorde = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)

    Row(
        modifier = modifier
            .shadow(8.dp, CircleShape, spotColor = Color.Black.copy(alpha = 0.18f))
            .clip(CircleShape)
            .background(colorSuperficie)
            .border(0.8.dp, colorBorde, CircleShape)
            .padding(horizontal = 5.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BotonZoomVectorial(esMas = false, descripcion = "Alejar", onClick = onZoomOut)
        BotonBrujulaCentrar(bearing = bearing, siguiendoUsuario = siguiendoUsuario, onClick = onCentrar)
        BotonZoomVectorial(esMas = true, descripcion = "Acercar", onClick = onZoomIn)
    }
}

@Composable
private fun BotonZoomVectorial(
    esMas: Boolean,
    descripcion: String,
    onClick: () -> Unit
) {
    val colorIcono = MaterialTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable { onClick() }
            .semantics { contentDescription = descripcion },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(14.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val trazo = 1.8.dp.toPx()
            drawLine(
                color = colorIcono,
                start = Offset(1.dp.toPx(), cy),
                end = Offset(size.width - 1.dp.toPx(), cy),
                strokeWidth = trazo,
                cap = StrokeCap.Round
            )
            if (esMas) {
                drawLine(
                    color = colorIcono,
                    start = Offset(cx, 1.dp.toPx()),
                    end = Offset(cx, size.height - 1.dp.toPx()),
                    strokeWidth = trazo,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

/**
 * Brújula y botón de centrado unificado:
 * La aguja indica dónde queda el norte del mapa y el anillo se ilumina suavemente
 * mientras la cámara sigue al usuario. Al pulsarla, centra la posición en el usuario.
 */
@Composable
private fun BotonBrujulaCentrar(
    bearing: Float,
    siguiendoUsuario: Boolean,
    onClick: () -> Unit
) {
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    val colorPrimario = if (neon.isDark) neon.neonRed else MaterialTheme.colorScheme.primary
    val colorPivote = neon.textPrimary
    val colorSecundario = neon.textSecondary.copy(alpha = 0.55f)
    val colorFondo = if (siguiendoUsuario) colorPrimario.copy(alpha = 0.16f) else Color.Transparent
    val colorAnillo = if (siguiendoUsuario) colorPrimario.copy(alpha = 0.85f) else neon.borderSubtle

    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(colorFondo)
            .border(
                width = if (siguiendoUsuario) 1.5.dp else 1.dp,
                color = colorAnillo,
                shape = CircleShape
            )
            .clickable { onClick() }
            .semantics { contentDescription = "Brújula y centrar en mi posición" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(22.dp)
                .rotate(-bearing)
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val radio = size.width * 0.46f

            val agujaNorte = Path().apply {
                moveTo(cx, cy - radio)
                lineTo(cx + 3.dp.toPx(), cy)
                lineTo(cx - 3.dp.toPx(), cy)
                close()
            }
            drawPath(path = agujaNorte, color = colorPrimario)

            val agujaSur = Path().apply {
                moveTo(cx, cy + radio)
                lineTo(cx + 3.dp.toPx(), cy)
                lineTo(cx - 3.dp.toPx(), cy)
                close()
            }
            drawPath(path = agujaSur, color = colorSecundario)

            drawCircle(
                color = if (siguiendoUsuario) colorPrimario else colorPivote,
                radius = 1.6.dp.toPx()
            )
        }
    }
}

/** Botón "Agregar evento" minimalista con signo '+' vectorial. */
@Composable
fun BotonCrearEvento(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    val colorFondo = if (neon.isDark) neon.neonRedFill else MaterialTheme.colorScheme.primary
    val colorContenido = neon.textOnRed
    Box(
        modifier = modifier
            .size(48.dp)
            .shadow(8.dp, CircleShape, spotColor = neon.neonRed.copy(alpha = 0.45f))
            .clip(CircleShape)
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    if (neon.isDark) listOf(neon.neonRedFill, neon.accent) else listOf(colorFondo, colorFondo)
                )
            )
            .border(1.dp, neon.neonRed.copy(alpha = 0.7f), CircleShape)
            .clickable { onClick() }
            .semantics { contentDescription = "Agregar evento" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(16.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val trazo = 2.dp.toPx()
            drawLine(colorContenido, Offset(1.dp.toPx(), cy), Offset(size.width - 1.dp.toPx(), cy), trazo, StrokeCap.Round)
            drawLine(colorContenido, Offset(cx, 1.dp.toPx()), Offset(cx, size.height - 1.dp.toPx()), trazo, StrokeCap.Round)
        }
    }
}

/** Un acceso rápido del mapa (Mapa, Cercanos, Sala general, Librería). */
data class AccesoMapa(val id: String, val icono: String, val etiqueta: String)

/**
 * Accesos rápidos del mapa agrupados en reposo con estética minimalista.
 * Al pulsar se despliegan en fila con etiquetas en cápsula legible sobre cualquier tesela,
 * y vuelven a recogerse al elegir uno o tras 4 segundos sin interacción.
 */
@Composable
fun AccesosMapaApilados(
    accesos: List<AccesoMapa>,
    idActivo: String?,
    onSeleccionar: (String) -> Unit,
    modifier: Modifier = Modifier,
    desdeLaDerecha: Boolean = true
) {
    var expandido by remember { mutableStateOf(false) }
    val progreso by animateFloatAsState(
        targetValue = if (expandido) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "accesos_apilados"
    )
    LaunchedEffect(expandido) {
        if (expandido) {
            delay(4000)
            expandido = false
        }
    }

    val tamano = 42.dp
    val solape = 10.dp
    val separacion = 52.dp
    val alturaEtiqueta = 22.dp
    val huecos = (accesos.size - 1).coerceAtLeast(0)
    val anchoTotal = tamano + lerp(solape * huecos, separacion * huecos, progreso)

    val porRango = remember(accesos, idActivo) { accesos.sortedByDescending { it.id == idActivo } }
    val colorPanel = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
    val colorBordeBase = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
    val colorPrimario = MaterialTheme.colorScheme.primary
    val colorOnSurface = MaterialTheme.colorScheme.onSurface

    Box(
        modifier = modifier
            .width(anchoTotal)
            .height(tamano + alturaEtiqueta)
    ) {
        porRango.withIndex().reversed().forEach { (rango, acceso) ->
            val indice = accesos.indexOf(acceso)
            val activo = acceso.id == idActivo

            val x: Dp = if (desdeLaDerecha) {
                val xReposado = anchoTotal - tamano - (solape * rango)
                val xDesplegado = anchoTotal - tamano - (separacion * indice)
                lerp(xReposado, xDesplegado, progreso)
            } else {
                lerp(solape * rango, separacion * indice, progreso)
            }

            Column(
                modifier = Modifier.offset(x = x).width(tamano),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(tamano)
                        .shadow(6.dp, CircleShape, spotColor = Color.Black.copy(alpha = 0.16f))
                        .clip(CircleShape)
                        .background(
                            if (activo) colorPrimario.copy(alpha = 0.16f).compositeOver(colorPanel)
                            else colorPanel
                        )
                        .border(
                            width = if (activo) 1.3.dp else 0.8.dp,
                            color = if (activo) colorPrimario.copy(alpha = 0.85f) else colorBordeBase,
                            shape = CircleShape
                        )
                        .clickable {
                            if (expandido) {
                                expandido = false
                                onSeleccionar(acceso.id)
                            } else {
                                expandido = true
                            }
                        }
                        .semantics { contentDescription = acceso.etiqueta },
                    contentAlignment = Alignment.Center
                ) {
                    IconoAccesoMapa(
                        id = acceso.id,
                        simboloFallback = acceso.icono,
                        color = if (activo) colorPrimario else colorOnSurface,
                        modifier = Modifier.size(19.dp)
                    )
                }
                if (progreso > 0.05f) {
                    Surface(
                        color = colorPanel,
                        shape = RoundedCornerShape(8.dp),
                        shadowElevation = 2.dp,
                        border = androidx.compose.foundation.BorderStroke(0.6.dp, colorBordeBase),
                        modifier = Modifier
                            .wrapContentWidth(unbounded = true)
                            .padding(top = 4.dp)
                            .alpha(progreso)
                    ) {
                        Text(
                            text = acceso.etiqueta,
                            color = if (activo) colorPrimario else colorOnSurface,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Iconografía vectorial limpia y consistente para los accesos del mapa.
 */
@Composable
private fun IconoAccesoMapa(
    id: String,
    simboloFallback: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    when (id) {
        "mapa", "personas", "salas", "libreria" -> {
            Canvas(modifier = modifier) {
                val w = size.width
                val h = size.height
                val stroke = 1.65.dp.toPx()

                when (id) {
                    "mapa" -> {
                        val p = Path().apply {
                            moveTo(w * 0.14f, h * 0.24f)
                            lineTo(w * 0.38f, h * 0.14f)
                            lineTo(w * 0.62f, h * 0.24f)
                            lineTo(w * 0.86f, h * 0.14f)
                            lineTo(w * 0.86f, h * 0.76f)
                            lineTo(w * 0.62f, h * 0.86f)
                            lineTo(w * 0.38f, h * 0.76f)
                            lineTo(w * 0.14f, h * 0.86f)
                            close()
                        }
                        drawPath(p, color = color, style = Stroke(stroke, join = StrokeJoin.Round))
                        drawLine(color, Offset(w * 0.38f, h * 0.14f), Offset(w * 0.38f, h * 0.76f), stroke * 0.85f)
                        drawLine(color, Offset(w * 0.62f, h * 0.24f), Offset(w * 0.62f, h * 0.86f), stroke * 0.85f)
                    }

                    "personas" -> {
                        val c = Offset(w / 2f, h / 2f)
                        drawCircle(color, radius = w * 0.40f, center = c, style = Stroke(stroke))
                        drawCircle(color.copy(alpha = 0.6f), radius = w * 0.24f, center = c, style = Stroke(stroke * 0.85f))
                        drawCircle(color, radius = w * 0.08f, center = c)
                    }

                    "salas" -> {
                        val rect = Rect(w * 0.14f, h * 0.18f, w * 0.86f, h * 0.74f)
                        val r = 3.5.dp.toPx()
                        val bubble = Path().apply {
                            addRoundRect(RoundRect(rect, CornerRadius(r, r)))
                        }
                        drawPath(bubble, color = color, style = Stroke(stroke))
                        val dotR = 1.15.dp.toPx()
                        val cy = h * 0.46f
                        drawCircle(color, dotR, Offset(w * 0.36f, cy))
                        drawCircle(color, dotR, Offset(w * 0.50f, cy))
                        drawCircle(color, dotR, Offset(w * 0.64f, cy))
                    }

                    "libreria" -> {
                        // Libro abierto minimalista
                        val libro = Path().apply {
                            moveTo(w * 0.50f, h * 0.28f)
                            cubicTo(w * 0.36f, h * 0.20f, w * 0.20f, h * 0.22f, w * 0.12f, h * 0.28f)
                            lineTo(w * 0.12f, h * 0.78f)
                            cubicTo(w * 0.22f, h * 0.72f, w * 0.36f, h * 0.72f, w * 0.50f, h * 0.80f)
                            cubicTo(w * 0.64f, h * 0.72f, w * 0.78f, h * 0.72f, w * 0.88f, h * 0.78f)
                            lineTo(w * 0.88f, h * 0.28f)
                            cubicTo(w * 0.80f, h * 0.22f, w * 0.64f, h * 0.20f, w * 0.50f, h * 0.28f)
                            close()
                        }
                        drawPath(libro, color = color, style = Stroke(stroke, join = StrokeJoin.Round))
                        drawLine(color, Offset(w * 0.50f, h * 0.28f), Offset(w * 0.50f, h * 0.80f), stroke * 0.9f, StrokeCap.Round)
                    }
                }
            }
        }
        else -> Text(text = simboloFallback, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}
