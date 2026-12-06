package com.renea.arete_social.feature.miausnake.ui.play

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.miausnake.ui.theme.GamePalette

/** Encabezado de sección limpio y minimalista. */
@Composable
internal fun MenuSection(
    text: String,
    palette: GamePalette,
    subtitle: String? = null
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        BasicText(
            text.uppercase(),
            style = TextStyle(
                color = palette.textDim,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            )
        )
        if (!subtitle.isNullOrBlank()) {
            SnakeText(subtitle, palette, size = 12, dim = true)
        }
    }
}

/** Control segmentado moderno para elegir una opción (modo, control, colisión). */
@Composable
internal fun <T> MenuChoice(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    palette: GamePalette,
    onSelect: (T) -> Unit
) {
    val outerShape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(palette.surfaceSubtle)
            .border(1.dp, palette.borderSubtle, outerShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (o in options) {
            val on = o == selected
            val itemShape = RoundedCornerShape(10.dp)
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(itemShape)
                    .background(if (on) palette.food else palette.surfaceSubtle)
                    .clickable(role = Role.RadioButton) { onSelect(o) }
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicText(
                    label(o),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        color = if (on) palette.onAccent else palette.text,
                        fontSize = 13.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium
                    )
                )
            }
        }
    }
}

/** Interruptor moderno con título y descripción opcional. */
@Composable
internal fun MenuToggle(
    text: String,
    value: Boolean,
    palette: GamePalette,
    subtitle: String? = null,
    onChange: (Boolean) -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(shape)
            .background(palette.panel)
            .border(1.dp, palette.borderSubtle, shape)
            .clickable(role = Role.Switch) { onChange(!value) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            BasicText(
                text,
                style = TextStyle(
                    color = palette.text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            )
            if (!subtitle.isNullOrBlank()) {
                BasicText(
                    subtitle,
                    style = TextStyle(
                        color = palette.textDim,
                        fontSize = 12.sp
                    )
                )
            }
        }
        Box(
            Modifier
                .width(46.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(if (value) palette.food else palette.surfaceSubtle)
                .border(
                    1.dp,
                    if (value) palette.food else palette.borderSubtle,
                    RoundedCornerShape(13.dp)
                )
                .padding(horizontal = 3.dp),
            contentAlignment = if (value) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (value) palette.onAccent else palette.textDim)
            )
        }
    }
}
