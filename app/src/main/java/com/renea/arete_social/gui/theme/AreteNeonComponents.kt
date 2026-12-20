package com.renea.arete_social.gui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Pincel de borde neón rojo -> acento secundario para elementos activos o focales. */
@Composable
fun rememberNeonBorderBrush(
    neon: AreteNeonColors = LocalAreteNeonColors.current,
    active: Boolean = true
): Brush = remember(neon, active) {
    if (active) {
        Brush.linearGradient(listOf(neon.neonRed, neon.accent))
    } else {
        Brush.linearGradient(listOf(neon.borderSubtle, neon.borderSubtle))
    }
}

/** Superficie oscura Aréte Nocturno con borde discreto o neón activo. */
@Composable
fun NeonSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    selected: Boolean = false,
    elevated: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val neon = LocalAreteNeonColors.current
    val fillBrush = remember(neon, elevated) {
        if (neon.isDark) {
            Brush.verticalGradient(
                listOf(
                    if (elevated) neon.surfaceElevated else neon.surfaceDeep,
                    neon.background.copy(alpha = 0.96f)
                )
            )
        } else {
            val base = if (elevated) neon.surfaceElevated else neon.surfaceDeep
            Brush.verticalGradient(listOf(base, base))
        }
    }
    val borderBrush = rememberNeonBorderBrush(neon = neon, active = selected)
    val borderWidth = if (selected) 1.5.dp else 1.dp

    Column(
        modifier = modifier
            .clip(shape)
            .background(fillBrush)
            .border(borderWidth, borderBrush, shape)
            .padding(contentPadding),
        content = content
    )
}

/** Botón principal de acción con degradado rojo relleno -> acento secundario. */
@Composable
fun NeonPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(24.dp),
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val neon = LocalAreteNeonColors.current
    val brush = remember(neon, enabled) {
        if (enabled) {
            Brush.horizontalGradient(listOf(neon.neonRedFill, neon.accent))
        } else {
            Brush.horizontalGradient(listOf(neon.surfaceElevated, neon.surfaceElevated))
        }
    }
    val borderColor = if (enabled) neon.neonRed.copy(alpha = 0.65f) else neon.borderSubtle

    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(brush)
            .border(1.dp, borderColor, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) neon.textOnRed else neon.textSecondary.copy(alpha = 0.6f)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (leadingIcon != null) leadingIcon()
                Text(
                    text = text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Botón secundario con contorno discreto del sistema nocturno. */
@Composable
fun NeonSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(24.dp)
) {
    val neon = LocalAreteNeonColors.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
        shape = shape,
        border = BorderStroke(1.dp, if (enabled) neon.borderSubtle else neon.borderSubtle.copy(alpha = 0.4f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = neon.surfaceDeep,
            contentColor = neon.textPrimary,
            disabledContentColor = neon.textSecondary.copy(alpha = 0.5f)
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Botón circular con objetivo táctil mínimo de 48 dp. */
@Composable
fun NeonIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    size: Dp = 48.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val neon = LocalAreteNeonColors.current
    val borderBrush = rememberNeonBorderBrush(neon = neon, active = selected)
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .size(size)
            .clip(CircleShape)
            .background(if (selected) neon.accentSoft else neon.surfaceDeep.copy(alpha = 0.92f))
            .border(if (selected) 1.5.dp else 1.dp, borderBrush, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (enabled) neon.textPrimary else neon.textSecondary.copy(alpha = 0.5f)
        ) {
            content()
        }
    }
}

/** Chip o píldora de filtro/estado con semántica accesible. */
@Composable
fun NeonChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable RowScope.() -> Unit)? = null
) {
    val neon = LocalAreteNeonColors.current
    val borderBrush = rememberNeonBorderBrush(neon = neon, active = selected)
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) neon.accentSoft else neon.surfaceElevated)
            .border(if (selected) 1.5.dp else 1.dp, borderBrush, RoundedCornerShape(24.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CompositionLocalProvider(
            LocalContentColor provides if (selected) neon.textPrimary else neon.textSecondary
        ) {
            if (leadingIcon != null) leadingIcon()
            Text(
                text = text,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Campo de texto adaptado al esquema nocturno y acento activo. */
@Composable
fun NeonTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    val neon = LocalAreteNeonColors.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        maxLines = maxLines,
        isError = isError,
        visualTransformation = visualTransformation,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = neon.neonRed,
            unfocusedBorderColor = neon.borderSubtle,
            focusedLabelColor = neon.accentBright,
            unfocusedLabelColor = neon.textSecondary,
            focusedTextColor = neon.textPrimary,
            unfocusedTextColor = neon.textPrimary,
            focusedContainerColor = neon.surfaceElevated,
            unfocusedContainerColor = neon.surfaceDeep,
            cursorColor = neon.neonRed
        )
    )
}
