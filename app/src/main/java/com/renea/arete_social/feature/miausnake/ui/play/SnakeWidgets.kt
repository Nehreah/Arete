package com.renea.arete_social.feature.miausnake.ui.play

import com.renea.arete_social.gui.theme.pixelCorners
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.miausnake.ui.theme.GamePalette
import com.renea.arete_social.gui.theme.AvisoJuego

@Composable
internal fun SnakeNotice(texto: String, palette: GamePalette, opacidadBorde: Float = 0.4f) {
    AvisoJuego(palette.accentSoft, palette.food.copy(alpha = opacidadBorde)) {
        SnakeText(texto, palette, size = 13)
    }
}

/** Botón minimalista del juego: ≥ 48 dp de alto, rol Button y texto legible. */
@Composable
fun SnakeButton(
    text: String,
    onClick: () -> Unit,
    palette: GamePalette,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    compact: Boolean = false,
    leadingIcon: (@Composable (Color) -> Unit)? = null
) {
    val shape = RoundedCornerShape(14.dp)
    val bg = when {
        !enabled && primary -> palette.food.copy(alpha = 0.35f)
        !enabled -> palette.panel.copy(alpha = 0.45f)
        primary -> palette.food
        else -> palette.surfaceSubtle
    }
    val fg = when {
        !enabled -> palette.textDim.copy(alpha = 0.65f)
        primary -> palette.onAccent
        else -> palette.text
    }
    val borderModifier = if (primary) {
        Modifier
    } else {
        Modifier.border(1.dp, palette.borderSubtle, shape)
    }

    Box(
        modifier
            .defaultMinSize(minWidth = if (compact) 84.dp else 120.dp, minHeight = 48.dp)
            .clip(shape)
            .then(borderModifier)
            .background(bg)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = text, onClick = onClick)
            .semantics { if (!enabled) disabled() }
            .padding(horizontal = if (compact) 14.dp else 20.dp, vertical = if (compact) 10.dp else 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leadingIcon != null) {
                leadingIcon(fg)
            }
            BasicText(
                text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    color = fg,
                    fontSize = if (compact) 14.sp else 15.sp,
                    fontWeight = if (primary) FontWeight.Bold else FontWeight.SemiBold
                )
            )
        }
    }
}

@Composable
fun SnakeText(
    text: String,
    palette: GamePalette,
    modifier: Modifier = Modifier,
    size: Int = 14,
    bold: Boolean = false,
    dim: Boolean = false
) {
    val titulo = bold && size >= 20
    BasicText(
        text,
        if (titulo) modifier.semantics { heading() } else modifier,
        style = TextStyle(
            color = if (dim) palette.textDim else palette.text,
            fontSize = size.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            lineHeight = (size + 5).sp
        )
    )
}

/** Tarjeta moderna con bordes sutiles y espaciado limpio. */
@Composable
fun SnakeCard(
    palette: GamePalette,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    highlight: Boolean = false,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val borderCol = if (highlight) palette.food.copy(alpha = 0.7f) else palette.borderSubtle
    val clickModifier = if (onClick != null) {
        Modifier.clickable(role = Role.Button, onClickLabel = "Tarjeta", onClick = onClick)
    } else Modifier

    Box(
        modifier
            .clip(shape)
            .border(if (highlight) 1.5.dp else 1.dp, borderCol, shape)
            .background(palette.panel)
            .then(if (palette === GamePalette.HighContrast) Modifier else Modifier.pixelCorners(borderCol.copy(alpha = 0.30f)))
            .then(clickModifier)
            .padding(16.dp)
    ) {
        content()
    }
}

/** Etiqueta compacta informativa tipo pill (ej. META, INFINITO, ORO). */
@Composable
fun SnakeBadge(
    text: String,
    palette: GamePalette,
    modifier: Modifier = Modifier,
    highlight: Boolean = false
) {
    val bg = if (highlight) palette.accentSoft else palette.surfaceSubtle
    val fg = if (highlight) palette.food else palette.textDim
    val borderCol = if (highlight) palette.food.copy(alpha = 0.45f) else palette.borderSubtle
    Box(
        modifier
            .clip(RoundedCornerShape(99.dp))
            .background(bg)
            .border(1.dp, borderCol, RoundedCornerShape(99.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(color = fg, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        )
    }
}

/** Botón de icono cuadrado/circular con accesibilidad mínima de 48 dp. */
@Composable
fun SnakeIconButton(
    onClick: () -> Unit,
    label: String,
    palette: GamePalette,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(shape)
            .background(if (enabled) palette.surfaceSubtle else palette.panel.copy(alpha = 0.4f))
            .border(1.dp, if (enabled) palette.borderSubtle else palette.borderSubtle.copy(alpha = 0.4f), shape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { if (!enabled) disabled() },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/** Barra de progreso estilizada y minimalista. */
@Composable
fun SnakeProgressBar(
    progress: Float,
    palette: GamePalette,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(99.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(shape)
            .background(palette.surfaceSubtle)
    ) {
        if (clamped > 0f) {
            Box(
                Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(palette.food)
            )
        }
    }
}
