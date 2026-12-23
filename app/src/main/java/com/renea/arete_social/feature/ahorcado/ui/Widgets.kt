package com.renea.arete_social.feature.ahorcado.ui

import com.renea.arete_social.gui.theme.pixelCorners
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.ahorcado.match.AhorcadoPeer
import com.renea.arete_social.feature.ahorcado.match.MotivoCierre

/** Botón del Ahorcado: ≥ 48 dp de alto, estilo moderno y texto claro. */
@Composable
fun BotonAhorcado(
    texto: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    principal: Boolean = false,
    habilitado: Boolean = true,
    leadingIcon: (@Composable (Color) -> Unit)? = null
) {
    val esquema = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val m = modifier.defaultMinSize(minHeight = 48.dp)
    val pad = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
    if (principal) {
        Button(
            onClick = onClick,
            enabled = habilitado,
            modifier = m,
            shape = shape,
            contentPadding = pad
        ) {
            if (leadingIcon != null) {
                leadingIcon(esquema.onPrimary)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                texto,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            enabled = habilitado,
            modifier = m,
            shape = shape,
            border = BorderStroke(1.dp, esquema.outline.copy(alpha = if (habilitado) 0.7f else 0.3f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = esquema.onSurface),
            contentPadding = pad
        ) {
            if (leadingIcon != null) {
                leadingIcon(esquema.onSurface)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                texto,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Botón cuadrado de icono con área táctil mínima de 48 dp. */
@Composable
internal fun BotonIconoAhorcado(
    onClick: () -> Unit,
    descripcion: String,
    modifier: Modifier = Modifier,
    habilitado: Boolean = true,
    content: @Composable () -> Unit
) {
    val esquema = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .background(esquema.surfaceVariant.copy(alpha = if (habilitado) 0.55f else 0.25f))
            .border(1.dp, esquema.outline.copy(alpha = 0.45f), shape)
            .clickable(enabled = habilitado, role = Role.Button, onClickLabel = descripcion, onClick = onClick)
            .semantics {
                contentDescription = descripcion
                if (!habilitado) disabled()
            },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** Tarjeta moderna con bordes limpios y jerarquía suave. */
@Composable
internal fun TarjetaAhorcado(
    modifier: Modifier = Modifier,
    destacada: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    val shape = RoundedCornerShape(18.dp)
    val fondo = if (neon.isDark) {
        if (destacada) neon.surfaceElevated else neon.surfaceDeep
    } else {
        if (destacada) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface
    }
    val borde = if (destacada) {
        androidx.compose.ui.graphics.Brush.linearGradient(listOf(neon.neonRed, neon.accent))
    } else {
        androidx.compose.ui.graphics.Brush.linearGradient(listOf(neon.borderSubtle, neon.borderSubtle))
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fondo)
            .border(if (destacada) 1.5.dp else 1.dp, borde, shape)
            .pixelCorners(neon.accent.copy(alpha = 0.26f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

/** Etiqueta compacta tipo pill. */
@Composable
internal fun EtiquetaAhorcado(
    texto: String,
    destacada: Boolean = false,
    modifier: Modifier = Modifier
) {
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    val shape = RoundedCornerShape(99.dp)
    val bg = if (destacada) neon.accentSoft else neon.surfaceElevated
    val fg = if (destacada) neon.textPrimary else neon.textSecondary
    Box(
        modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, if (destacada) neon.neonRed.copy(alpha = 0.55f) else neon.borderSubtle, shape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(texto, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Cabecera limpia reutilizable para menús y hubs. */
@Composable
internal fun EncabezadoAhorcado(
    titulo: String,
    subtitulo: String,
    onCerrar: () -> Unit,
    iconoAtras: Boolean = false,
    descripcionCerrar: String = "Volver",
    trailing: (@Composable () -> Unit)? = null
) {
    val esquema = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BotonIconoAhorcado(onClick = onCerrar, descripcion = descripcionCerrar) {
                if (iconoAtras) AhorcadoIcons.Back(esquema.onSurface) else AhorcadoIcons.Close(esquema.onSurface)
            }
            Column {
                Text(
                    titulo,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = esquema.onSurface,
                    modifier = Modifier.semantics { heading() }
                )
                Text(subtitulo, fontSize = 12.sp, color = esquema.onSurfaceVariant)
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}

/**
 * Tarjeta de elección (dificultad). La selección se indica con texto («✓»), borde de acento y estado
 * «seleccionado» de accesibilidad.
 */
@Composable
fun TarjetaOpcion(
    titulo: String,
    detalle: String,
    elegida: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val esquema = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(forma)
            .background(if (elegida) esquema.primary.copy(alpha = 0.10f) else esquema.surface)
            .border(
                if (elegida) 1.5.dp else 1.dp,
                if (elegida) esquema.primary else esquema.outline.copy(alpha = 0.45f),
                forma
            )
            .semantics {
                contentDescription = "$titulo. $detalle" + if (elegida) ". Elegida" else ""
                selected = elegida
            }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = if (elegida) "✓ $titulo" else titulo,
                fontSize = 15.sp,
                fontWeight = if (elegida) FontWeight.Bold else FontWeight.SemiBold,
                color = if (elegida) esquema.primary else esquema.onSurface
            )
            Text(
                text = detalle,
                fontSize = 12.sp,
                color = esquema.onSurfaceVariant
            )
        }
        if (elegida) {
            AhorcadoIcons.Check(esquema.primary, Modifier.size(18.dp))
        }
    }
}

@Composable
internal fun CajaAviso(texto: String, onEntendido: (() -> Unit)? = null) {
    val esquema = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(esquema.surfaceVariant.copy(alpha = 0.6f))
            .border(1.dp, esquema.outline.copy(alpha = 0.4f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(texto, fontSize = 13.sp, color = esquema.onSurface)
        if (onEntendido != null) BotonAhorcado("Entendido", onEntendido, Modifier.fillMaxWidth())
    }
}

@Composable
internal fun ListaParesCercanos(
    peers: List<AhorcadoPeer>,
    enlazados: Int,
    sinEnlaceTexto: String,
    buscandoTexto: String,
    accionEtiqueta: (String) -> String,
    onElegir: (AhorcadoPeer) -> Unit
) {
    when {
        enlazados <= 0 -> CajaAviso(sinEnlaceTexto)
        peers.isEmpty() -> CajaAviso(buscandoTexto)
        else -> for (p in peers) {
            TarjetaAhorcado(destacada = true) {
                Text(
                    p.displayName.ifBlank { "Teléfono cercano" },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                BotonAhorcado(
                    texto = accionEtiqueta(p.displayName.ifBlank { "un teléfono cercano" }),
                    onClick = { onElegir(p) },
                    modifier = Modifier.fillMaxWidth(),
                    principal = true
                )
            }
        }
    }
}

internal fun textoCierreCercano(m: MotivoCierre?, otro: String, nombreModo: String, textoContenido: String): String = when (m) {
    MotivoCierre.RECHAZADO_POR_MI -> "Rechazaste el $nombreModo."
    MotivoCierre.RECHAZADO_POR_RIVAL -> "$otro rechazó el $nombreModo."
    MotivoCierre.CANCELADO_POR_MI -> "Saliste del $nombreModo."
    MotivoCierre.CANCELADO_POR_RIVAL -> "$otro salió del $nombreModo."
    MotivoCierre.OCUPADO -> "$otro está en otra partida ahora mismo."
    MotivoCierre.SIN_RESPUESTA -> "$otro no respondió a tiempo."
    MotivoCierre.PROTOCOLO -> "Algo salió mal con la conexión del $nombreModo. Inténtalo de nuevo."
    MotivoCierre.CONTENIDO_DISTINTO ->
        "Los dos teléfonos tienen versiones distintas de $textoContenido. Actualiza la app en los dos e inténtalo de nuevo."
    MotivoCierre.JUGADA_INVALIDA -> "Se recibió una jugada no válida y se cerró la partida."
    null -> ""
}
