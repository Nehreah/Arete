package com.renea.arete_social.gui.tamagotchi

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.tamagotchi.logic.modoSuperActivo
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.feature.tamagotchi.model.PetMood
import com.renea.arete_social.feature.tamagotchi.model.PetType
import com.renea.arete_social.feature.tamagotchi.model.PetStage
import com.renea.arete_social.gui.tamagotchi.theme.DangerRed
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import com.renea.arete_social.gui.theme.CicloDia
import com.renea.arete_social.gui.theme.LocalCicloDia
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * Escenario minimalista "Santuario Táctico":
 *  - Lienzo limpio con esquinas de 24 dp, sin marcos ni etiquetas técnicas falsas.
 *  - Atmósfera suave que respeta el tema (Claro/Oscuro) y el ciclo solar (Día/Noche).
 *  - Arriba: botón de estado y píldora discreta (ánimo o Modo Súper), seguidos de las 5 necesidades.
 *  - Centro: hábitat amplio con Michi interactiva.
 *  - Base: mensaje breve integrado y barra fina de nivel/XP.
 */
@Composable
internal fun PetScene(
    pet: PetEntity,
    mood: PetMood,
    mensaje: String?,
    activeAnimation: PetActionType?,
    onAnimationEnd: () -> Unit,
    onCuddle: () -> Unit,
    modifier: Modifier = Modifier,
    accionEstado: @Composable () -> Unit = {},
    barraNivel: @Composable () -> Unit = {},
    onHabitatAction: (String) -> Unit = {},
    habitatOwner: Boolean = false
) {
    var ultimoMensaje by remember { mutableStateOf("") }
    LaunchedEffect(mensaje) { if (mensaje != null) ultimoMensaje = mensaje }

    val ahoraSuper by produceState(System.currentTimeMillis(), pet.superDesdeMillis) {
        while (true) {
            value = System.currentTimeMillis()
            delay(30.seconds)
        }
    }
    val superActivo = pet.modoSuperActivo(ahoraSuper)
    val scheme = MaterialTheme.colorScheme
    val esOscuro = scheme.background.luminance() < 0.5f
    val esNoche = LocalCicloDia.current == CicloDia.NOCHE

    val (fondoTop, fondoBottom) = when {
        esOscuro && esNoche -> PetPalette.HabitatNightDarkTop to PetPalette.HabitatNightDarkBottom
        esOscuro -> PetPalette.HabitatDayDarkTop to PetPalette.HabitatDayDarkBottom
        esNoche -> PetPalette.HabitatNightLightTop to PetPalette.HabitatNightLightBottom
        else -> PetPalette.HabitatDayLightTop to PetPalette.HabitatDayLightBottom
    }

    val formaEscenario = RoundedCornerShape(24.dp)
    val colorBorde = if (superActivo) {
        PetPalette.NeonGold.copy(alpha = 0.65f)
    } else {
        scheme.outline.copy(alpha = if (esOscuro) 0.28f else 0.35f)
    }
    val colorSuelo = if (superActivo) {
        PetPalette.NeonGold.copy(alpha = 0.16f)
    } else if (esOscuro) {
        Color.White.copy(alpha = 0.05f)
    } else {
        Color.Black.copy(alpha = 0.045f)
    }

    Box(
        modifier = modifier
            .clip(formaEscenario)
            .background(Brush.verticalGradient(listOf(fondoTop, fondoBottom)))
            .border(if (superActivo) 1.25.dp else 0.75.dp, colorBorde, formaEscenario)
    ) {
        // Atmósfera de fondo muy sutil (halo dorado en Modo Súper o estrellitas tenues de noche)
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (superActivo) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(PetPalette.NeonGold.copy(alpha = 0.20f), Color.Transparent),
                        center = Offset(size.width / 2f, size.height * 0.52f),
                        radius = size.minDimension * 0.55f
                    ),
                    center = Offset(size.width / 2f, size.height * 0.52f),
                    radius = size.minDimension * 0.55f
                )
            } else if (esNoche) {
                val starColor = if (esOscuro) Color.White.copy(alpha = 0.22f) else Color(0xFF475569).copy(alpha = 0.20f)
                val estrellas = listOf(
                    0.16f to 0.24f, 0.34f to 0.18f, 0.68f to 0.20f, 0.85f to 0.28f, 0.22f to 0.38f
                )
                estrellas.forEach { (fx, fy) ->
                    drawCircle(starColor, 1.5.dp.toPx(), Offset(size.width * fx, size.height * fy))
                }
            }

            // Plataforma suave bajo la mascota
            val ovalW = size.width * 0.56f
            val ovalH = 18.dp.toPx()
            drawOval(
                color = colorSuelo,
                topLeft = Offset((size.width - ovalW) / 2f, size.height * 0.66f),
                size = Size(ovalW, ovalH)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // ── Franja superior: Estado + píldora discreta + 5 necesidades ────────
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    accionEstado()

                    PildoraEstadoEscenario(
                        pet = pet,
                        mood = mood,
                        superActivo = superActivo,
                        esNoche = esNoche
                    )
                }

                if (pet.stage != PetStage.HUEVO) {
                    PetStatsBar(pet, modifier = Modifier.fillMaxWidth())
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(scheme.surface.copy(alpha = 0.72f))
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Incubando · Pronto nacerá tu compañero",
                            color = scheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // ── Área central despejada: la mascota ───────────────────────────────
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (pet.petType == PetType.GATO && pet.stage != PetStage.HUEVO) {
                    PixelHabitatBackground(
                        habitat = if (pet.isSleeping) "lounge" else "sanctuary",
                        modifier = Modifier.fillMaxSize(), night = esNoche,
                        movable = habitatOwner && !pet.isSleeping && !pet.isCorrupted && activeAnimation == null,
                        onPropAction = onHabitatAction
                    ) { facing, walkFrame, contextAction, contextFrame ->
                PetView(
                    pet = pet,
                    mood = mood,
                    activeAnimation = activeAnimation,
                    onAnimationEnd = onAnimationEnd,
                    onTap = onCuddle,
                    habitatFacing = facing, habitatWalkFrame = walkFrame,
                    habitatAction = contextAction, habitatActionFrame = contextFrame
                )
                    }
                } else {
                PetView(
                    pet = pet,
                    mood = mood,
                    activeAnimation = activeAnimation,
                    onAnimationEnd = onAnimationEnd,
                    onTap = onCuddle,
                    previewAdultPixelArt = habitatOwner && pet.petType == PetType.GATO && pet.stage == PetStage.HUEVO
                )
                }
            }

            // ── Franja inferior: mensaje contextual + barra de nivel ultra-fina ──
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GloboMensaje(
                    mensaje = mensaje,
                    ultimoMensaje = ultimoMensaje,
                    accent = colorDeAnimo(mood)
                )
                barraNivel()
            }
        }
    }
}

@Composable
private fun PildoraEstadoEscenario(
    pet: PetEntity,
    mood: PetMood,
    superActivo: Boolean,
    esNoche: Boolean
) {
    val scheme = MaterialTheme.colorScheme
    val (texto, color) = when {
        superActivo -> "Modo Súper" to PetPalette.NeonGold
        pet.isCorrupted -> "Fuera de línea" to PetPalette.NeonMagenta
        pet.stage == PetStage.HUEVO -> "Huevo" to PetPalette.Energy
        pet.isSleeping -> "Durmiendo" to PetPalette.Energy
        else -> "${mood.label}${if (esNoche) " · Noche" else ""}" to colorDeAnimo(mood)
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(scheme.surface.copy(alpha = 0.86f))
            .border(0.75.dp, scheme.outline.copy(alpha = 0.28f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = texto,
            color = scheme.onSurface,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun GloboMensaje(
    mensaje: String?,
    ultimoMensaje: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = mensaje != null,
        enter = fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 2 },
        exit = fadeOut(tween(180)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(scheme.surface.copy(alpha = 0.92f))
                .border(0.75.dp, scheme.outline.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PetIcons.Chat(Modifier.size(14.dp), accent)
            Spacer(Modifier.width(8.dp))
            Text(
                text = mensaje ?: ultimoMensaje,
                color = scheme.onSurface,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun colorDeAnimo(mood: PetMood): Color = when (mood) {
    PetMood.FELIZ -> PetPalette.Health
    PetMood.NORMAL -> PetPalette.Energy
    PetMood.DORMIDO -> PetPalette.Hygiene
    PetMood.ENFERMO -> DangerRed
    PetMood.HAMBRIENTO -> PetPalette.Hunger
    PetMood.SUCIO -> Color(0xFF65A30D)
    PetMood.CANSADO -> Color(0xFF7C3AED)
    PetMood.TRISTE -> PetPalette.NeonCyan
}
