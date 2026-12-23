package com.renea.arete_social.gui.tamagotchi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.feature.tamagotchi.logic.xpParaSubir
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import com.renea.arete_social.gui.tamagotchi.theme.spriteMichiEnReposo
import com.renea.arete_social.gui.theme.LocalAreteNeonColors
import com.renea.arete_social.gui.theme.PixelArtImage

/**
 * HUD visual inmersivo de Michi dividido por esquinas para dejar el hábitat libre.
 * Puramente presentacional: recibe estado y callbacks sin lógica de dominio ni IO.
 */
@Composable
internal fun BoxScope.MichiHudOverlay(
    pet: PetEntity,
    status: String,
    free: Boolean,
    awake: Boolean,
    feed: Boolean,
    analyze: Boolean,
    snakeOpen: Boolean,
    hangmanOpen: Boolean,
    fullRoomView: Boolean,
    onToggleRoomView: () -> Unit,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    gamesExpanded: Boolean,
    onGamesExpandedChange: (Boolean) -> Unit,
    parcheActivo: Boolean,
    onExit: () -> Unit,
    onSpaces: () -> Unit,
    onProgress: () -> Unit,
    onRename: () -> Unit,
    onPublicStatus: () -> Unit,
    onOpenChat: () -> Unit,
    onEditHabitat: () -> Unit = {},
    onMessages: () -> Unit,
    onOpenPersonality: () -> Unit,
    onOpenRoutine: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenAmbient: () -> Unit,
    onParche: () -> Unit,
    onReload: () -> Unit,
    onReboot: () -> Unit,
    onSnake: () -> Unit,
    onHangman: () -> Unit
) {
    val neon = LocalAreteNeonColors.current
    val panelColor = neon.hudPanel
    val borderBrush = remember(neon) {
        Brush.linearGradient(listOf(neon.neonRed.copy(alpha = 0.72f), neon.accent.copy(alpha = 0.80f)))
    }
    val xpTarget = xpParaSubir(pet.nivel).coerceAtLeast(1)
    val xpFraction = (pet.experiencia.toFloat() / xpTarget.toFloat()).coerceIn(0f, 1f)

    // Franja superior por esquinas: izquierda (Atrás + identidad) y derecha (6 necesidades + vista + menú)
    Row(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        // Esquina superior izquierda
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f, fill = false)
        ) {
            MichiHudCircleButton(
                onClick = onExit,
                contentDescription = "Volver a Areté",
                panelColor = panelColor,
                borderBrush = borderBrush
            ) {
                PetIcons.Back(Modifier.size(20.dp), neon.textPrimary)
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = panelColor,
                contentColor = neon.textPrimary,
                border = androidx.compose.foundation.BorderStroke(1.dp, borderBrush),
                modifier = Modifier.widthIn(min = 148.dp, max = 230.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(neon.background.copy(alpha = 0.7f))
                            .border(1.dp, neon.accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        PixelArtImage(
                            resource = spriteMichiEnReposo(pet.stage, HabitatFacing.SOUTH),
                            modifier = Modifier.size(32.dp),
                            contentScale = ContentScale.Fit
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pet.name,
                            color = neon.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Nv. ${pet.nivel} · ${pet.stage.displayName}",
                            color = neon.textSecondary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        PetThinBar(xpFraction, neon.hudXp)
                        Text(
                            text = "${pet.experiencia} / $xpTarget XP",
                            color = neon.textSecondary,
                            fontSize = 9.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(Modifier.width(8.dp))

        // Esquina superior derecha
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = panelColor,
                contentColor = neon.textPrimary,
                border = androidx.compose.foundation.BorderStroke(1.dp, neon.borderSubtle.copy(alpha = 0.85f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MichiHudStat("Comida", pet.hunger, PetPalette.Hunger) { PetIcons.Feed(Modifier.size(16.dp), it) }
                    MichiHudStat("Energía", pet.energy, PetPalette.Energy) { PetIcons.Battery(Modifier.size(16.dp), it) }
                    MichiHudStat("Ánimo", pet.happiness, PetPalette.Mood) { PetIcons.Heart(Modifier.size(16.dp), it) }
                    MichiHudStat("Agua", pet.hydration, Color(0xFF70D7FF)) { PetIcons.Clean(Modifier.size(16.dp), it) }
                    MichiHudStat("Limpieza", pet.hygiene, PetPalette.Hygiene) { PetIcons.Spark(Modifier.size(16.dp), it) }
                    MichiHudStat("Salud", pet.health, PetPalette.Health) { PetIcons.Heal(Modifier.size(16.dp), it) }
                }
            }

            MichiHudCircleButton(
                onClick = onToggleRoomView,
                contentDescription = if (fullRoomView) "Cambiar a vista cercana" else "Ver panorama completo de la sala",
                panelColor = panelColor,
                borderBrush = if (fullRoomView) borderBrush else Brush.linearGradient(listOf(neon.borderSubtle, neon.borderSubtle)),
                selected = fullRoomView
            ) {
                RoomViewToggleIcon(
                    fullRoom = fullRoomView,
                    tint = if (fullRoomView) neon.neonRed else neon.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Box {
                MichiHudCircleButton(
                    onClick = { onMenuExpandedChange(true) },
                    enabled = free,
                    contentDescription = "Menú de Michi",
                    panelColor = panelColor,
                    borderBrush = borderBrush
                ) {
                    Text("☰", color = neon.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { onMenuExpandedChange(false) },
                    modifier = Modifier.heightIn(max = 260.dp)
                ) {
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Espacios", action = onSpaces)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Editar hábitat", action = onEditHabitat)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Progreso · ${pet.experiencia} / $xpTarget XP", action = onProgress)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Renombrar", action = onRename)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Estado público", action = onPublicStatus)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Conversar con Michi", action = onOpenChat)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Notas de Michi", action = onMessages)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Personalidad y autonomía", action = onOpenPersonality)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Rutinas y hábitos", action = onOpenRoutine)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Recuerdos", action = onOpenMemory)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Ambiente, movimiento y sonido", action = onOpenAmbient)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = if (parcheActivo) "Desactivar Parche" else "Activar Parche", action = onParche)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Recargar", action = onReload)
                    MichiHudMenuItem(onDismiss = { onMenuExpandedChange(false) }, label = "Volver a Areté", action = onExit)
                }
            }
        }
    }

    // Franja inferior por esquinas: izquierda (estado dinámico) y derecha (Minijuegos / Reiniciar)
    Row(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = panelColor,
            contentColor = neon.textPrimary,
            border = androidx.compose.foundation.BorderStroke(1.dp, neon.borderSubtle.copy(alpha = 0.85f)),
            modifier = Modifier.weight(1f, fill = false).widthIn(max = 320.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
                Text(
                    text = "Cuidados de Michi",
                    color = neon.textSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = status,
                    color = neon.textPrimary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        Box {
            if (pet.isCorrupted) {
                Button(
                    onClick = onReboot,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = neon.neonRedFill,
                        contentColor = neon.textOnRed
                    ),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Reiniciar", fontWeight = FontWeight.Bold)
                }
            } else {
                val gameEnabled = free && awake
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(
                            if (gameEnabled) Brush.horizontalGradient(listOf(neon.neonRedFill, neon.accent))
                            else Brush.horizontalGradient(listOf(panelColor, panelColor))
                        )
                        .border(
                            1.dp,
                            if (gameEnabled) neon.neonRed.copy(alpha = 0.7f) else neon.borderSubtle,
                            RoundedCornerShape(24.dp)
                        )
                        .clickable(enabled = gameEnabled, role = Role.Button) {
                            onGamesExpandedChange(true)
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val fg = if (gameEnabled) neon.textOnRed else neon.textSecondary.copy(alpha = 0.6f)
                    PetIcons.Play(Modifier.size(18.dp), fg)
                    Text("Minijuegos", color = fg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                DropdownMenu(
                    expanded = gamesExpanded,
                    onDismissRequest = { onGamesExpandedChange(false) }
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(if (feed) "Snake · Alimentación activa" else "Snake · Modo práctica")
                        },
                        enabled = free && awake && !snakeOpen,
                        onClick = { onGamesExpandedChange(false); onSnake() }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(if (analyze) "Hangman · Desfragmentación" else "Hangman · Modo práctica")
                        },
                        enabled = free && awake && !hangmanOpen,
                        onClick = { onGamesExpandedChange(false); onHangman() }
                    )
                }
            }
        }
    }
}

@Composable
private fun MichiHudCircleButton(
    onClick: () -> Unit,
    contentDescription: String,
    panelColor: Color,
    borderBrush: Brush,
    enabled: Boolean = true,
    selected: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .size(48.dp)
            .clip(CircleShape)
            .background(if (selected) panelColor.copy(alpha = 0.96f) else panelColor)
            .border(if (selected) 1.5.dp else 1.dp, borderBrush, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun MichiHudStat(
    label: String,
    value: Int,
    tint: Color,
    icon: @Composable (Color) -> Unit
) {
    val neon = LocalAreteNeonColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.semantics { contentDescription = "$label: $value por ciento" }
    ) {
        icon(tint)
        Text("$value%", fontSize = 11.sp, color = neon.textPrimary, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun MichiHudMenuItem(
    onDismiss: () -> Unit,
    label: String,
    enabled: Boolean = true,
    action: () -> Unit
) {
    DropdownMenuItem(text = { Text(label) }, enabled = enabled, onClick = { onDismiss(); action() })
}

@Composable
private fun RoomViewToggleIcon(
    fullRoom: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.minDimension * 0.11f)
        if (fullRoom) {
            // Ícono de lupa/enfoque cercano
            val pad = size.minDimension * 0.18f
            drawRect(
                color = tint,
                topLeft = Offset(pad, pad),
                size = Size(size.width - pad * 2f, size.height - pad * 2f),
                style = stroke
            )
            drawCircle(color = tint, radius = size.minDimension * 0.14f, center = center)
        } else {
            // Ícono de expandir a sala completa (4 esquinas)
            val m = size.minDimension * 0.16f
            val len = size.minDimension * 0.24f
            val w = size.width
            val h = size.height
            drawLine(tint, Offset(m, m), Offset(m + len, m), stroke.width)
            drawLine(tint, Offset(m, m), Offset(m, m + len), stroke.width)
            drawLine(tint, Offset(w - m, m), Offset(w - m - len, m), stroke.width)
            drawLine(tint, Offset(w - m, m), Offset(w - m, m + len), stroke.width)
            drawLine(tint, Offset(m, h - m), Offset(m + len, h - m), stroke.width)
            drawLine(tint, Offset(m, h - m), Offset(m, h - m - len), stroke.width)
            drawLine(tint, Offset(w - m, h - m), Offset(w - m - len, h - m), stroke.width)
            drawLine(tint, Offset(w - m, h - m), Offset(w - m, h - m - len), stroke.width)
        }
    }
}
