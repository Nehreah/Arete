package com.renea.arete_social.gui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Selector accesible del acento secundario para Aréte Nocturno.
 * Muestra miniaturas negra + rojo neón + acento, estado seleccionado y botón de restablecer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AreteAccentPicker(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentAccent = AreteAccentPreference.accent
    val neon = LocalAreteNeonColors.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Color del tema",
                    color = neon.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Acento secundario: ${currentAccent.displayName}",
                    color = neon.textSecondary,
                    fontSize = 12.sp
                )
            }
            if (currentAccent != AreteAccent.VIOLET) {
                TextButton(
                    onClick = { AreteAccentPreference.restablecer(context) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = "Restablecer violeta",
                        color = neon.accentBright,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AreteAccent.entries.forEach { option ->
                val palette = areteNeonPalette(option, isDark = true)
                val isSelected = option == currentAccent
                val label = if (option == AreteAccent.VIOLET) "${option.displayName} (original)" else option.displayName

                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) palette.accentSoft else neon.surfaceElevated)
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            brush = if (isSelected) {
                                Brush.linearGradient(listOf(palette.neonRed, palette.accent))
                            } else {
                                Brush.linearGradient(listOf(neon.borderSubtle, neon.borderSubtle))
                            },
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable(role = Role.RadioButton) {
                            AreteAccentPreference.establecer(context, option)
                        }
                        .semantics {
                            selected = isSelected
                            contentDescription = "Tema $label" + if (isSelected) ", seleccionado" else ""
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Mini preview: negro + rojo neón + acento secundario
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(palette.background)
                            .border(
                                width = 2.dp,
                                brush = Brush.linearGradient(listOf(palette.neonRed, palette.accent)),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(palette.accentBright)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = label,
                        color = if (isSelected) Color.White else neon.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}
