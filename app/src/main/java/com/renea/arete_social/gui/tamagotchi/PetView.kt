package com.renea.arete_social.gui.tamagotchi

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.feature.tamagotchi.model.PetMood
import com.renea.arete_social.feature.tamagotchi.model.PetStage
import com.renea.arete_social.gui.tamagotchi.theme.DangerRed
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.sin

/**
 * La mascota "viva": respira, camina suave, parpadea y reacciona al tacto.
 * @param onTap se llama cada vez que la persona completa una tanda de caricias RASCANDO la pantalla
 *   (arrastrar el dedo sobre la mascota). No se llama si duerme o está fuera de línea.
 */
@Composable
fun PetView(
    pet: PetEntity,
    mood: PetMood,
    modifier: Modifier = Modifier,
    activeAnimation: PetActionType? = null,
    onAnimationEnd: () -> Unit = {},
    onTap: () -> Unit = {},
    habitatFacing: HabitatFacing? = null,
    habitatWalkFrame: Int? = null,
    habitatAction: String? = null,
    habitatActionFrame: Int = 0,
    onPettingChanged: (Boolean) -> Unit = {},
    pettingEnabled: Boolean = true,
    compactHabitatTouch: Boolean = false,
    previewAdultPixelArt: Boolean = false,
    ambientMotion: Boolean = true,
    visualIntent: MichiVisualIntent? = null
) {
    val latestTap by rememberUpdatedState(onTap)
    val latestPetting by rememberUpdatedState(onPettingChanged)
    var actionFrame by remember { mutableStateOf(0) }
    LaunchedEffect(activeAnimation, pet.isSleeping, habitatWalkFrame != null, ambientMotion) {
        actionFrame = 0
        if ((pet.isSleeping && ambientMotion) || (activeAnimation == PetActionType.FEED && habitatWalkFrame == null)) {
            while (true) {
                delay(if (pet.isSleeping) 320L else 120L)
                actionFrame = (actionFrame + 1) % (if (pet.isSleeping) 6 else 8)
            }
        }
    }
    val scope = rememberCoroutineScope()
    var isTapped by remember { mutableStateOf(false) }
    var rascando by remember { mutableStateOf(false) }

    val animTime = if (ambientMotion) {
        val infinite = rememberInfiniteTransition(label = "petLoop")
        val phase by infinite.animateFloat(
            initialValue = 0f, targetValue = 6.283185f,
            animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Restart),
            label = "animTime"
        )
        phase
    } else 0f

    val quieta = pet.isSleeping || pet.isCorrupted || pet.stage == PetStage.HUEVO
    val walkX = if (!quieta && habitatFacing == null) sin(animTime * 0.8f) * 10f else 0f
    // Raster frames already contain their own local motion. Keep the habitat anchor fixed.
    val fixedRasterAnchor = pet.petType == com.renea.arete_social.feature.tamagotchi.model.PetType.GATO &&
        habitatFacing != null && !pet.isCorrupted && pet.health > 0 &&
        (pet.isSleeping || habitatAction != null || habitatWalkFrame != null || activeAnimation == PetActionType.FEED)
    val bounce = if (fixedRasterAnchor) 0f else if (!quieta) sin(animTime * 2.4f) * 3f else sin(animTime) * 1.2f
    val sway = if (!quieta && habitatFacing == null) sin(animTime * 1.6f) * 2f else 0f
    val parpadea = !pet.isSleeping && animTime > 5.95f && animTime < 6.2f

    val gestureMood = mood.gestureMood()
    val gestureEnabled = MichiGesturePolicy.enabled(
        visibleMotion = ambientMotion,
        stationary = habitatFacing != null && habitatWalkFrame == null && habitatAction == null && activeAnimation == null && !rascando && !isTapped,
        bornCat = pet.petType == com.renea.arete_social.feature.tamagotchi.model.PetType.GATO && pet.stage != PetStage.HUEVO,
        healthy = !pet.isSleeping && !pet.isCorrupted && !pet.isSick && pet.health > 0,
        intent = visualIntent, mood = gestureMood
    )
    // Reset synchronously on identity, direction, intent or eligibility changes.
    var idlePose by remember(pet.ownerId, pet.personajeId, pet.birthMillis, pet.stage, habitatFacing, visualIntent, gestureMood, gestureEnabled) {
        mutableStateOf<MichiGesturePose?>(null)
    }
    LaunchedEffect(pet.ownerId, pet.personajeId, pet.birthMillis, pet.stage, habitatFacing, visualIntent, gestureMood, gestureEnabled) {
        val intent = visualIntent ?: return@LaunchedEffect
        if (!gestureEnabled) return@LaunchedEffect
        var cycle = 0
        while (true) {
            delay(MichiGesturePolicy.interval(intent))
            val pose = MichiGesturePolicy.pose(intent, gestureMood, habitatFacing == HabitatFacing.NORTH, cycle++) ?: continue
            idlePose = pose
            delay(MichiGesturePolicy.duration(pose))
            idlePose = null
        }
    }

    val jump by animateFloatAsState(
        targetValue = if (isTapped) -18f else 0f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 380f),
        label = "tapJump"
    )

    val aura = when {
        pet.isCorrupted -> PetPalette.NeonMagenta
        pet.isSick -> DangerRed
        else -> colorDeAnimo(mood)
    }

    val pettingInput = Modifier.pointerInput(pet.isSleeping, pet.isCorrupted, pettingEnabled) {
                if (pettingEnabled && !pet.isSleeping && !pet.isCorrupted) {
                    val distanciaPorTanda = 90.dp.toPx()
                    var recorrido = 0f
                    detectDragGestures(
                        onDragStart = { recorrido = 0f; rascando = true; latestPetting(true) },
                        onDragEnd = { rascando = false; latestPetting(false) },
                        onDragCancel = { rascando = false; latestPetting(false) },
                        onDrag = { change, delta ->
                            change.consume()
                            recorrido += delta.getDistance()
                            if (recorrido >= distanciaPorTanda) {
                                recorrido = 0f
                                latestTap()
                                scope.launch {
                                    isTapped = true
                                    delay(450)
                                    isTapped = false
                                }
                            }
                        }
                    )
                }
            }
    Box(
        modifier = modifier.fillMaxSize().then(if (compactHabitatTouch) Modifier else pettingInput),
        contentAlignment = Alignment.Center
    ) {
        // Halo ambiental suave detrás de la mascota
        Box(
            modifier = Modifier
                .size(110.dp)
                .graphicsLayer {
                    alpha = 0.16f + sin(animTime * 1.8f) * 0.05f
                    val pulso = 1f + sin(animTime) * 0.06f
                    scaleX = pulso
                    scaleY = pulso
                }
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(aura.copy(alpha = 0.7f), Color.Transparent)))
        )

    val context = androidx.compose.ui.platform.LocalContext.current
    val colorRevision = MichiColorBus.revision.intValue
    val furPalette = remember(pet.ownerId, pet.personajeId, pet.birthMillis, colorRevision) {
        MichiColorStore(context, pet).readOrAssign()
    }

    PetCanvas(
            pet = pet,
            animTime = animTime,
            isBlinking = parpadea,
            mood = mood,
            previewAdultPixelArt = previewAdultPixelArt,
            habitatFacing = habitatFacing, habitatWalkFrame = habitatWalkFrame,
            activeAction = activeAnimation, actionFrame = actionFrame,
            habitatAction = habitatAction, habitatActionFrame = habitatActionFrame,
            idleGesture = if (gestureEnabled) idlePose else null,
            furPalette = furPalette,
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(walkX.dp.roundToPx(), (bounce + if (fixedRasterAnchor) 0f else jump).dp.roundToPx()) }
                .graphicsLayer { rotationZ = sway }
        )

        if (ambientMotion && !pet.isCorrupted && !pet.isSleeping) {
            PetSoftSparkles(animTime, aura)
        }

        if (isTapped || rascando) {
            PetIcons.Heart(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = (-64).dp)
                    .size(20.dp),
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (pet.isSleeping) SleepingZs(animTime)

        // The raster occupies ~48% of the 3-tile canvas (PetCanvas: .14 * 3.4).
        // Keep a small margin for idle motion, without making the transparent canvas clickable.
        if (compactHabitatTouch) {
            BoxWithConstraints(Modifier.matchParentSize()) {
                Box(Modifier.offset(x = maxWidth * .24f, y = maxHeight * .12f)
                    .size(width = maxWidth * .52f, height = maxHeight * .55f)
                    .then(pettingInput))
            }
        }
        PetActionOverlay(actionType = activeAnimation, onAnimationEnd = onAnimationEnd)
    }
}

/** Destellos sutiles y suaves cuando la mascota está despierta y sana. */
@Composable
private fun PetSoftSparkles(animTime: Float, accent: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val puntos = listOf(
            0.24f to 0.28f,
            0.78f to 0.30f,
            0.82f to 0.62f,
            0.18f to 0.60f
        )
        puntos.forEachIndexed { i, (fx, fy) ->
            val fase = sin(animTime * 1.4f + i * 1.6f)
            val alpha = (0.18f + 0.30f * fase).coerceIn(0.05f, 0.50f)
            val r = (2.5.dp.toPx() + 1.5.dp.toPx() * fase.coerceAtLeast(0f))
            val cx = size.width * fx
            val cy = size.height * fy
            val star = Path().apply {
                moveTo(cx, cy - r * 1.8f)
                lineTo(cx + r * 0.45f, cy - r * 0.45f)
                lineTo(cx + r * 1.8f, cy)
                lineTo(cx + r * 0.45f, cy + r * 0.45f)
                lineTo(cx, cy + r * 1.8f)
                lineTo(cx - r * 0.45f, cy + r * 0.45f)
                lineTo(cx - r * 1.8f, cy)
                lineTo(cx - r * 0.45f, cy - r * 0.45f)
                close()
            }
            drawPath(star, color = accent.copy(alpha = alpha))
        }
    }
}

/** "z Z z" sereno mientras descansa. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.SleepingZs(animTime: Float) {
    val subida = (animTime / 6.283185f)
    val tone = PetPalette.Energy
    listOf(0f, 0.33f, 0.66f).forEachIndexed { i, desfase ->
        val t = (subida + desfase) % 1f
        Text(
            text = if (i == 1) "Z" else "z",
            color = tone.copy(alpha = (0.9f - t).coerceIn(0f, 0.85f)),
            fontSize = (13 + i * 2).sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = (28 + i * 9).dp, y = (-54 - t * 30f).dp)
        )
    }
}
