package com.renea.arete_social.gui.tamagotchi

import com.renea.arete_social.gui.theme.pixelCorners
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.tamagotchi.model.PetBalance
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.feature.tamagotchi.model.PetMood
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette

// ============================================================================
// Piezas reutilizables minimalistas de la pantalla de la mascota.
// Leen los tokens semánticos de MaterialTheme.colorScheme para integrarse
// limpiamente tanto en modo claro como en modo oscuro.
// ============================================================================

/** Radio estándar de tarjetas y contenedores de Michi. */
internal val RADIO_TARJETA = 16.dp

/** "12:05" para esperas cortas, "1 h 05 min" para las largas. */
internal fun formatearEspera(segundos: Long): String {
    val s = segundos.coerceAtLeast(0L)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "$h h ${m.toString().padStart(2, '0')} min"
    else "$m:${sec.toString().padStart(2, '0')}"
}

/**
 * Una necesidad como anillo fino de 0 a 100 %: ícono al centro y porcentaje debajo.
 * Se adapta al tema claro/oscuro usando `onSurface` para texto y `error` si es crítica.
 */
@Composable
internal fun PetStatRing(
    label: String,
    value: Int,
    color: Color,
    modifier: Modifier = Modifier,
    ringSize: Dp = 28.dp,
    icon: @Composable (Color) -> Unit
) {
    val v = value.coerceIn(0, 100)
    val progress by animateFloatAsState(targetValue = v / 100f, animationSpec = tween(500), label = "stat-$label")
    val critica = v <= PetBalance.CRITICAL_THRESHOLD
    val scheme = MaterialTheme.colorScheme
    val tono = if (critica) scheme.error else color

    Column(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = "$label: $v por ciento" },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(ringSize), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val grosor = 2.6.dp.toPx()
                val margen = grosor / 2f
                val tamano = Size(size.width - grosor, size.height - grosor)
                val origen = Offset(margen, margen)
                drawArc(
                    color = tono.copy(alpha = 0.20f),
                    startAngle = 0f, sweepAngle = 360f, useCenter = false,
                    topLeft = origen, size = tamano, style = Stroke(width = grosor)
                )
                if (progress > 0.005f) {
                    drawArc(
                        color = tono,
                        startAngle = -90f, sweepAngle = 360f * progress, useCenter = false,
                        topLeft = origen, size = tamano,
                        style = Stroke(width = grosor, cap = StrokeCap.Round)
                    )
                }
            }
            icon(tono)
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = "$v%",
            color = if (critica) tono else scheme.onSurface,
            fontSize = 10.sp,
            fontWeight = if (critica) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/**
 * Fila horizontal y minimalista con las cinco necesidades.
 */
@Composable
internal fun PetStatsBar(
    pet: PetEntity,
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.SpaceEvenly
) {
    Row(
        modifier = modifier,
        horizontalArrangement = horizontalArrangement,
        verticalAlignment = Alignment.CenterVertically
    ) {
        PetStatRing("Comida", pet.hunger, PetPalette.Hunger) { PetIcons.Feed(Modifier.size(12.dp), it) }
        PetStatRing("Energía", pet.energy, PetPalette.Energy) { PetIcons.Battery(Modifier.size(12.dp), it) }
        PetStatRing("Ánimo", pet.happiness, PetPalette.Mood) { PetIcons.Heart(Modifier.size(12.dp), it) }
        PetStatRing("Limpieza", pet.hygiene, PetPalette.Hygiene) { PetIcons.Clean(Modifier.size(12.dp), it) }
        PetStatRing("Salud", pet.health, PetPalette.Health) { PetIcons.Heal(Modifier.size(12.dp), it) }
    }
}

/** Barra fina de progreso (experiencia, incubación, Camino al Súper). */
@Composable
internal fun PetThinBar(progress: Float, color: Color, modifier: Modifier = Modifier) {
    val p by animateFloatAsState(targetValue = progress.coerceIn(0f, 1f), animationSpec = tween(500), label = "thinBar")
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(color.copy(alpha = 0.16f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(p)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
    }
}

/** Pulso suave (0.5 → 1) para indicar urgencia sin ruido visual. */
@Composable
private fun alfaLatido(activo: Boolean): Float {
    if (!activo) return 1f
    val transicion = rememberInfiniteTransition(label = "latido")
    val alfa by transicion.animateFloat(
        initialValue = 0.5f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "latido-alfa"
    )
    return alfa
}

/**
 * Botón del dock inferior de cuidados: superficie limpia del tema, área táctil generosa,
 * etiqueta clara y una línea de apoyo opcional (espera o aviso urgente).
 */
@Composable
internal fun PetDockAction(
    label: String,
    hint: String?,
    disponible: Boolean,
    modifier: Modifier = Modifier,
    destacado: Boolean = false,
    acentoBase: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val resalta = destacado && disponible
    val acento = if (resalta) PetPalette.Hunger else acentoBase
    val latido = alfaLatido(resalta)
    val fondo = when {
        resalta -> acento.copy(alpha = 0.14f)
        disponible -> scheme.surface
        else -> scheme.surface.copy(alpha = 0.65f)
    }
    val borde = when {
        resalta -> acento.copy(alpha = latido)
        disponible -> scheme.outline.copy(alpha = 0.35f)
        else -> scheme.outline.copy(alpha = 0.18f)
    }
    val colorIcono = if (disponible) acento else scheme.onSurfaceVariant.copy(alpha = 0.45f)
    val forma = RoundedCornerShape(16.dp)

    Column(
        modifier = modifier
            .clip(forma)
            .background(fondo)
            .border(if (resalta) 1.5.dp else 0.75.dp, borde, forma)
            .pixelCorners(borde.copy(alpha = 0.25f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(colorIcono.copy(alpha = if (disponible) 0.12f else 0.06f)),
            contentAlignment = Alignment.Center
        ) {
            icon(colorIcono)
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = label,
            color = if (disponible) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.6f),
            fontSize = 11.sp,
            fontWeight = if (resalta) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Box(Modifier.height(12.dp), contentAlignment = Alignment.Center) {
            if (hint != null) {
                Text(
                    text = hint,
                    color = if (resalta) acento else scheme.onSurfaceVariant.copy(alpha = 0.75f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Selector segmentado minimalista para alternar entre las vistas de Michi
 * (Compañero · Espacios · Progreso).
 */
@Composable
internal fun <T> PetSegmentedTabs(
    opciones: List<Pair<T, String>>,
    seleccionada: T,
    onSeleccionar: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val formaContenedor = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(formaContenedor)
            .background(scheme.surfaceVariant)
            .border(1.dp, scheme.outlineVariant, formaContenedor)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        opciones.forEach { (valor, titulo) ->
            val activo = valor == seleccionada
            val formaItem = RoundedCornerShape(11.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(formaItem)
                    .background(if (activo) scheme.primaryContainer else Color.Transparent)
                    .then(
                        if (activo) Modifier.border(0.5.dp, scheme.outline.copy(alpha = 0.25f), formaItem)
                        else Modifier
                    )
                    .clickable(role = Role.Tab) { onSeleccionar(valor) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = titulo,
                    color = if (activo) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = if (activo) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Símbolo compacto del estado actual. */
@Composable
private fun IconoEstado(mood: PetMood, corrupta: Boolean, tamano: Dp) {
    Text(
        text = if (corrupta) "⚠" else mood.badgeEmoji,
        fontSize = (tamano.value * 0.85f).sp,
        textAlign = TextAlign.Center
    )
}

/**
 * Botón compacto de estado: muestra el icono del ánimo actual y cambia a la pestaña de Progreso o detalla el estado.
 */
@Composable
internal fun PetStatusButton(
    mood: PetMood,
    corrupta: Boolean,
    abierto: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val alerta = corrupta || mood == PetMood.ENFERMO
    val color = if (corrupta) PetPalette.NeonMagenta else colorDeAnimo(mood)
    val latido = alfaLatido(alerta && !abierto)
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (abierto) color.copy(alpha = 0.18f) else scheme.surface.copy(alpha = 0.85f))
            .border(if (alerta) 1.5.dp else 0.75.dp, color.copy(alpha = if (alerta) latido else 0.55f), CircleShape)
            .semantics { contentDescription = "Estado de la mascota" }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { IconoEstado(mood, corrupta, 18.dp) }
}

/**
 * Tarjeta de lectura del estado: diagnóstico actual, visitas del día, rasgos y acción de Reiniciar si aplica.
 */
@Composable
internal fun PetEstadoPanel(
    visible: Boolean,
    titulo: String,
    texto: String,
    mood: PetMood,
    corrupta: Boolean,
    rasgos: List<Pair<String, String>>,
    accion: String?,
    onAccion: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val color = if (corrupta) PetPalette.NeonMagenta else colorDeAnimo(mood)
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = expandVertically(tween(220)) + fadeIn(tween(220)),
        exit = shrinkVertically(tween(180)) + fadeOut(tween(180))
    ) {
        val forma = RoundedCornerShape(RADIO_TARJETA)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(forma)
                .background(scheme.surface)
                .border(0.75.dp, scheme.outline.copy(alpha = 0.35f), forma)
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) { IconoEstado(mood, corrupta, 16.dp) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Estado actual", color = scheme.onSurfaceVariant, fontSize = 11.sp)
                    Text(titulo, color = scheme.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(texto, color = scheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 19.sp)
            if (rasgos.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("Rasgos desbloqueados", color = scheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rasgos.forEach { (nombre, descripcion) ->
                        Column {
                            PetPill(nombre, PetPalette.Energy)
                            Spacer(Modifier.height(3.dp))
                            Text(descripcion, color = scheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                    }
                }
            }
            if (accion != null) {
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(color)
                        .clickable(role = Role.Button, onClick = onAccion)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) { Text(accion, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
            }
        }
    }
}

/** Etiqueta pequeña redondeada (etapa, turbo, rasgo). */
@Composable
internal fun PetPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .border(0.75.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(5.dp))
        }
        Text(text = text, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
