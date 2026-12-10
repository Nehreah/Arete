package com.renea.arete_social.feature.miausnake.ui.play

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.CompetitiveEngine
import com.renea.arete_social.feature.miausnake.core.CompetitiveState
import com.renea.arete_social.feature.miausnake.core.CompetitiveStatus
import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.core.Level
import com.renea.arete_social.feature.miausnake.core.TurnInput
import com.renea.arete_social.feature.miausnake.levels.formatTime
import com.renea.arete_social.feature.miausnake.match.LiveCompetitiveSnapshot
import com.renea.arete_social.feature.miausnake.ui.input.DirectionPad
import com.renea.arete_social.feature.miausnake.ui.input.swipeControls
import com.renea.arete_social.feature.miausnake.ui.render.BoardBackdropCache
import com.renea.arete_social.feature.miausnake.ui.render.Mood
import com.renea.arete_social.feature.miausnake.ui.render.RenderModel
import com.renea.arete_social.feature.miausnake.ui.render.drawCompetitiveGame
import com.renea.arete_social.feature.miausnake.ui.render.rivalThemeFor
import com.renea.arete_social.feature.miausnake.ui.theme.GamePalette
import com.renea.arete_social.feature.miausnake.ui.theme.GameTheme
import com.renea.arete_social.feature.miausnake.ui.theme.ProgrammaticTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

class CompetitiveResult(
    val score: Int,
    val bites: Int,
    val rivalBites: Int,
    val won: Boolean,
    val elapsedMs: Long,
    val seed: Long,
    val snakeCollision: Boolean,
    val playerInputs: List<TurnInput>
)

/**
 * Pantalla del Modo Competitivo (campaña contra IA o duelo en vivo).
 */
@Composable
fun MiauSnakeCompetitiveScreen(
    level: Level,
    settings: PlaySettings,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    onResult: (CompetitiveResult) -> Unit = {},
    onRestart: (() -> Unit)? = null,
    resultFooter: (@Composable ColumnScope.() -> Unit)? = null,
    theme: GameTheme = remember { ProgrammaticTheme() },
    levelTitle: String? = null,
    prevLevelTitle: String? = null,
    nextLevelTitle: String? = null,
    onPrevLevel: (() -> Unit)? = null,
    onNextLevel: (() -> Unit)? = null,
    onOpenMaps: (() -> Unit)? = null,
    autoAdvanceOnWin: Boolean = false,
    holdAutoAdvance: Boolean = false,
    fixedSeed: Long? = null,
    rivalLabel: String = "RIVAL",
    snakeCollisionOverride: Boolean? = null,
    remoteControlledRival: Boolean = false,
    remoteRivalTurns: Flow<Direction>? = null,
    onLocalTurn: ((Direction) -> Unit)? = null,
    onPublishSnapshot: ((LiveCompetitiveSnapshot, Boolean) -> Unit)? = null,
    allowPause: Boolean = true
) {
    val palette = theme.palette
    val effectiveCollision = snakeCollisionOverride ?: settings.competitiveCollision
    val rivalTheme = remember(palette, effectiveCollision) {
        rivalThemeFor(palette, passThrough = !effectiveCollision)
    }
    var runId by remember { mutableIntStateOf(0) }
    val seed = remember(level, runId, fixedSeed) { fixedSeed ?: ((System.nanoTime() xor System.currentTimeMillis()) and 0xFFFFFFL) }
    val controller = remember(level, runId, effectiveCollision, remoteControlledRival, seed) {
        CompetitivePlayController(level, seed, effectiveCollision, remoteControlledRival = remoteControlledRival)
    }
    val model = remember(level) { RenderModel(level) }
    val backdropCache = remember(model, theme) { BoardBackdropCache() }

    val haptic = LocalHapticFeedback.current
    val vibrate by rememberUpdatedState(settings.vibration)
    val resultCallback by rememberUpdatedState(onResult)
    val publishSnapshotCallback by rememberUpdatedState(onPublishSnapshot)
    val restartHost by rememberUpdatedState(onRestart)
    val restart: () -> Unit = {
        val host = restartHost
        if (host != null) host() else runId++
    }

    LaunchedEffect(controller, remoteRivalTurns) {
        remoteRivalTurns?.collect { dir ->
            controller.remoteRivalTurn(dir)
        }
    }

    LaunchedEffect(controller, remoteControlledRival) {
        if (remoteControlledRival) {
            publishSnapshotCallback?.invoke(
                LiveCompetitiveSnapshot.fromState(
                    controller.engine.state,
                    controller.engine.currentPlayerAccMs,
                    controller.engine.currentRivalAccMs
                ),
                true
            )
            delay(120L)
            if (controller.engine.state.elapsedMs < 300L) {
                publishSnapshotCallback?.invoke(
                    LiveCompetitiveSnapshot.fromState(
                        controller.engine.state,
                        controller.engine.currentPlayerAccMs,
                        controller.engine.currentRivalAccMs
                    ),
                    true
                )
            }
        }
    }

    SideEffect {
        controller.onLocalTurn = onLocalTurn
        controller.onSnapshotStep = publishSnapshotCallback?.let { cb ->
            { snap, important -> cb(snap, important) }
        }
        controller.onEvent = { e ->
            when (e) {
                CompetitivePlayEvent.PlayerBite -> if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                CompetitivePlayEvent.PlayerCrash,
                CompetitivePlayEvent.WonPlayer,
                CompetitivePlayEvent.WonRival -> {
                    if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (e == CompetitivePlayEvent.WonPlayer || e == CompetitivePlayEvent.WonRival) {
                        resultCallback(
                            CompetitiveResult(
                                score = controller.playerScore,
                                bites = controller.playerBites,
                                rivalBites = controller.rivalBites,
                                won = e == CompetitivePlayEvent.WonPlayer,
                                elapsedMs = controller.elapsedMs,
                                seed = controller.seed,
                                snakeCollision = controller.snakeCollision,
                                playerInputs = controller.playerInputs.toList()
                            )
                        )
                    }
                }
                CompetitivePlayEvent.RivalBite,
                CompetitivePlayEvent.RivalCrash -> Unit
            }
        }
    }

    var resumed by remember { mutableStateOf(true) }
    LifecycleResumeEffect(controller, allowPause) {
        resumed = true
        onPauseOrDispose {
            resumed = false
            if (allowPause) controller.pause()
        }
    }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    var hadFocus by remember { mutableStateOf(false) }
    LaunchedEffect(controller, windowFocused, allowPause) {
        if (windowFocused) hadFocus = true else if (hadFocus && allowPause) controller.pause()
    }
    LaunchedEffect(controller, resumed) {
        if (!resumed) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0L else now - last
                last = now
                controller.onFrame(now, dt)
            }
        }
    }
    BackHandler(enabled = true) {
        when (controller.phase) {
            PlayPhase.Playing, PlayPhase.Countdown -> if (allowPause) controller.pause() else onExit()
            PlayPhase.Paused -> controller.requestResume()
            PlayPhase.Finished -> onExit()
        }
    }

    val swipeThreshold = with(LocalDensity.current) { 24.dp.toPx() }
    val onDirection = remember(controller) { { d: Direction -> controller.turn(d) } }

    Column(
        modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .swipeControls(swipeThreshold, enabled = settings.control == ControlMode.SWIPE, onDirection = onDirection)
    ) {
        CompetitiveHudBox(
            goal = controller.engine.goalBites,
            playerBites = controller.playerBites,
            playerLength = controller.playerLength,
            playerTickMs = controller.playerTickMs,
            rivalLabel = rivalLabel,
            rivalBites = controller.rivalBites,
            rivalLength = controller.rivalLength,
            rivalTickMs = controller.rivalTickMs,
            collisionEnabled = effectiveCollision,
            settings = settings,
            palette = palette,
            levelTitle = levelTitle,
            onAction = { if (allowPause) controller.pause() else onExit() },
            actionIsExit = !allowPause
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(
                Modifier.fillMaxSize().semantics {
                    contentDescription = "Tablero competitivo de Miau Snake"
                    stateDescription = "Tú ${controller.playerBites}, Rival ${controller.rivalBites} de ${controller.engine.goalBites}"
                }
            ) {
                if (controller.frame < 0L) return@Canvas
                val layout = backdropCache.layoutFor(size.width, size.height, level.cols, level.rows)
                drawCompetitiveGame(
                    model = model,
                    state = controller.engine.state,
                    layout = layout,
                    playerTheme = theme,
                    rivalTheme = rivalTheme,
                    playerAlpha = controller.engine.playerAlpha,
                    rivalAlpha = controller.engine.rivalAlpha,
                    prevPlayerTail = controller.prevPlayerTail,
                    prevRivalTail = controller.prevRivalTail,
                    playerMood = controller.playerMood,
                    rivalMood = controller.rivalMood,
                    interpolate = settings.interpolate && !controller.snapPose,
                    backdropCache = backdropCache
                )
            }

            controller.crashBanner?.takeIf { controller.phase == PlayPhase.Playing }?.let { aviso ->
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .border(1.dp, palette.food.copy(alpha = 0.7f), RoundedCornerShape(99.dp))
                        .background(palette.panel.copy(alpha = 0.94f))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    SnakeText(aviso, palette, size = 12, bold = true)
                }
            }

            when (controller.phase) {
                PlayPhase.Countdown -> Column(
                    Modifier.align(Alignment.Center).padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BasicText(
                        controller.countdown.toString(),
                        style = TextStyle(color = palette.food, fontSize = 96.sp, fontWeight = FontWeight.Bold)
                    )
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.dp, palette.borderSubtle, RoundedCornerShape(16.dp))
                            .background(palette.panel.copy(alpha = 0.94f))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (!levelTitle.isNullOrBlank()) {
                            SnakeText(levelTitle, palette, size = 14, bold = true)
                        }
                        val regla = if (effectiveCollision) "Chocan entre sí" else "Pueden atravesarse"
                        SnakeText("Competitivo · Meta ${controller.engine.goalBites} · $regla", palette, size = 12, dim = true)
                    }
                }

                PlayPhase.Paused -> CompetitiveScrim(palette) {
                    SnakeBadge("EN PAUSA", palette)
                    Spacer(Modifier.height(8.dp))
                    SnakeText("Duelo pausado", palette, size = 22, bold = true)
                    if (!levelTitle.isNullOrBlank()) {
                        Spacer(Modifier.height(4.dp))
                        SnakeText(levelTitle, palette, size = 13, dim = true)
                    }
                    Spacer(Modifier.height(16.dp))
                    SnakeButton("Continuar", { controller.requestResume() }, palette, Modifier.fillMaxWidth(), primary = true)
                    Spacer(Modifier.height(8.dp))
                    SnakeButton("Reiniciar duelo", restart, palette, Modifier.fillMaxWidth())
                    if (onPrevLevel != null || onNextLevel != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SnakeButton("← Anterior", { onPrevLevel?.invoke() }, palette, Modifier.weight(1f), enabled = onPrevLevel != null, compact = true)
                            SnakeButton("Siguiente →", { onNextLevel?.invoke() }, palette, Modifier.weight(1f), enabled = onNextLevel != null, compact = true)
                        }
                    }
                    if (onOpenMaps != null) {
                        Spacer(Modifier.height(8.dp))
                        SnakeButton("Explorar mapas", onOpenMaps, palette, Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(8.dp))
                    SnakeButton("Volver al menú", onExit, palette, Modifier.fillMaxWidth())
                }

                PlayPhase.Finished -> {
                    val won = controller.engine.state.status == CompetitiveStatus.WonPlayer
                    val autoAdvancing = won && autoAdvanceOnWin && onNextLevel != null && !holdAutoAdvance
                    if (autoAdvancing) {
                        CompetitiveScrim(palette) {
                            SnakeBadge("DUELO GANADO", palette, highlight = true)
                            Spacer(Modifier.height(10.dp))
                            SnakeText("Tú ${controller.playerBites} vs Rival ${controller.rivalBites} · ${formatTime(controller.elapsedMs)}", palette, size = 16, bold = true)
                            Spacer(Modifier.height(6.dp))
                            SnakeText(
                                nextLevelTitle?.let { "Cargando $it…" } ?: "Cargando siguiente nivel…",
                                palette, size = 13, dim = true
                            )
                        }
                    } else {
                        val campaignDone = won && onNextLevel == null && !levelTitle.isNullOrBlank()
                        CompetitiveScrim(palette) {
                            SnakeBadge(
                                when {
                                    campaignDone -> "CAMPAÑA COMPETITIVA"
                                    won -> "VICTORIA"
                                    else -> "DERROTA"
                                },
                                palette,
                                highlight = won
                            )
                            Spacer(Modifier.height(8.dp))
                            SnakeText(
                                when {
                                    campaignDone -> "¡Campeón de la campaña!"
                                    won -> "Primero en llegar a ${controller.engine.goalBites}"
                                    else -> "El rival llegó primero a ${controller.engine.goalBites}"
                                },
                                palette, size = 19, bold = true
                            )
                            if (!levelTitle.isNullOrBlank()) {
                                Spacer(Modifier.height(2.dp))
                                SnakeText(levelTitle, palette, size = 13, dim = true)
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.surfaceSubtle)
                                    .border(1.dp, palette.borderSubtle, RoundedCornerShape(14.dp))
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    SnakeText("${controller.playerBites}/${controller.engine.goalBites}", palette, size = 20, bold = true)
                                    SnakeText("Tú (${controller.playerCrashes} choques)", palette, size = 12, dim = true)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    SnakeText("${controller.rivalBites}/${controller.engine.goalBites}", palette, size = 20, bold = true)
                                    SnakeText("$rivalLabel (${controller.rivalCrashes} choques)", palette, size = 12, dim = true)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            SnakeText("Tiempo: ${formatTime(controller.elapsedMs)}", palette, size = 12, dim = true)
                            resultFooter?.let {
                                Spacer(Modifier.height(10.dp))
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.surfaceSubtle)
                                        .padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    it()
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            if (won && onNextLevel != null) {
                                SnakeButton(
                                    nextLevelTitle?.let { "Siguiente: $it →" } ?: "Siguiente nivel →",
                                    onNextLevel, palette, Modifier.fillMaxWidth(), primary = true
                                )
                                Spacer(Modifier.height(8.dp))
                                SnakeButton("Jugar revancha", restart, palette, Modifier.fillMaxWidth())
                            } else {
                                SnakeButton("Reintentar nivel", restart, palette, Modifier.fillMaxWidth(), primary = true)
                            }
                            if (onOpenMaps != null) {
                                Spacer(Modifier.height(8.dp))
                                SnakeButton("Explorar mapas", onOpenMaps, palette, Modifier.fillMaxWidth())
                            }
                            Spacer(Modifier.height(8.dp))
                            SnakeButton("Volver al menú", onExit, palette, Modifier.fillMaxWidth())
                        }
                    }
                }

                PlayPhase.Playing -> Unit
            }
        }

        if (settings.control == ControlMode.DPAD) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                DirectionPad(
                    onDirection = onDirection,
                    palette = palette,
                    modifier = Modifier.align(if (settings.leftHanded) Alignment.CenterStart else Alignment.CenterEnd)
                )
            }
        } else {
            Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) {
                SnakeText("Desliza sobre el tablero para girar", palette, size = 12, dim = true)
            }
        }
    }
}

private const val GUEST_RENDER_DELAY_MS = 110L
private const val GUEST_PENDING_TURN_TTL_MS = 550L
private const val GUEST_PENDING_RESEND_GAP_MS = 100L

/** Un giro local aceptado que aún no se ha visto ejecutado en el anfitrión. */
private data class PendingTurn(val dir: Direction, val sentAtMs: Long)

/** Fotograma del motor guardado para renderizar el invitado con un pequeño retraso fijo. */
private data class GuestRenderFrame(
    val atNs: Long,
    val state: CompetitiveState,
    val playerAlpha: Float,
    val rivalAlpha: Float,
    val prevPlayerTail: Cell?,
    val prevRivalTail: Cell?
)

private class GuestClockState {
    var subMsNs: Long = 0L
    var guestEatingUntilNs: Long = 0L
    var hostEatingUntilNs: Long = 0L
    var initialized: Boolean = false
    var lastFrameNs: Long = 0L
    val pendingTurns = ArrayDeque<PendingTurn>(3)
    var lastPendingResendAtMs: Long = 0L
    private val renderFrames = ArrayDeque<GuestRenderFrame>(8)

    fun captureRenderFrame(nowNs: Long, engine: CompetitiveEngine) {
        val st = engine.state
        renderFrames.addLast(
            GuestRenderFrame(
                atNs = nowNs,
                state = st,
                playerAlpha = engine.playerAlpha,
                rivalAlpha = engine.rivalAlpha,
                prevPlayerTail = engine.prevPlayerTail,
                prevRivalTail = engine.prevRivalTail
            )
        )
        val cutoff = nowNs - 1_000_000_000L
        while (renderFrames.size > 2 && renderFrames.first().atNs < cutoff) renderFrames.removeFirst()
    }

    fun clearRenderFrames() = renderFrames.clear()

    /**
     * Estado de hace ~[GUEST_RENDER_DELAY_MS] ms. El retraso absorbe los saltos de reconciliación
     * sin congelar la partida: el motor sigue simulando en tiempo real.
     */
    fun frameToRender(nowNs: Long): GuestRenderFrame? {
        if (renderFrames.isEmpty()) return null
        val target = nowNs - GUEST_RENDER_DELAY_MS * 1_000_000L
        var chosen: GuestRenderFrame? = null
        for (f in renderFrames) {
            if (f.atNs <= target) chosen = f else break
        }
        return chosen ?: renderFrames.first()
    }
}

@Composable
fun MiauSnakeLiveGuestScreen(
    level: Level,
    settings: PlaySettings,
    snakeCollision: Boolean,
    seed: Long,
    hostName: String,
    snapshot: LiveCompetitiveSnapshot? = null,
    onSendTurn: (Direction) -> Unit,
    onFinished: (wonByGuest: Boolean, guestBites: Int, hostBites: Int, elapsedMs: Long) -> Unit,
    onExit: () -> Unit,
    theme: GameTheme = remember { ProgrammaticTheme() },
    levelTitle: String? = null,
    remoteHostTurns: Flow<Direction>? = null,
    liveSnapshots: StateFlow<LiveCompetitiveSnapshot?>? = null
) {
    val palette = theme.palette
    val rivalTheme = remember(palette, snakeCollision) {
        rivalThemeFor(palette, passThrough = !snakeCollision)
    }
    val guestEngine = remember(level, seed, snakeCollision) {
        CompetitiveEngine(level, seed, snakeCollision) { st, _ -> st.rival.direction }
    }
    val goal = guestEngine.goalBites
    val model = remember(level) { RenderModel(level) }
    val backdropCache = remember(model, theme) { BoardBackdropCache() }
    val clockState = remember(guestEngine) { GuestClockState() }
    val haptic = LocalHapticFeedback.current
    val vibrate by rememberUpdatedState(settings.vibration)
    val finishedCallback by rememberUpdatedState(onFinished)
    val sendTurn by rememberUpdatedState(onSendTurn)

    var prevGuestCrashes by remember(guestEngine) { mutableIntStateOf(0) }
    var prevHostCrashes by remember(guestEngine) { mutableIntStateOf(0) }
    var prevGuestBites by remember(guestEngine) { mutableIntStateOf(0) }
    var prevHostBites by remember(guestEngine) { mutableIntStateOf(0) }
    var hasSnapshot by remember(guestEngine) { mutableStateOf(snapshot != null) }
    var guestBites by remember(guestEngine) { mutableIntStateOf(snapshot?.guest?.foodEaten ?: 0) }
    var hostBites by remember(guestEngine) { mutableIntStateOf(snapshot?.host?.foodEaten ?: 0) }
    var guestLength by remember(guestEngine) { mutableIntStateOf(snapshot?.guest?.targetLength ?: guestEngine.state.rival.targetLength) }
    var hostLength by remember(guestEngine) { mutableIntStateOf(snapshot?.host?.targetLength ?: guestEngine.state.player.targetLength) }
    var guestTickMs by remember(guestEngine) { mutableIntStateOf(level.speed.tickMs(guestBites)) }
    var hostTickMs by remember(guestEngine) { mutableIntStateOf(level.speed.tickMs(hostBites)) }
    var banner by remember { mutableStateOf<String?>(null) }
    var reportedFinish by remember(guestEngine) { mutableStateOf(false) }
    var frameNanos by remember(guestEngine) { mutableLongStateOf(0L) }

    fun syncHudFromEngine() {
        val st = guestEngine.state
        guestBites = st.rival.foodEaten
        hostBites = st.player.foodEaten
        guestLength = st.rival.targetLength
        hostLength = st.player.targetLength
        guestTickMs = level.speed.tickMs(st.rival.foodEaten)
        hostTickMs = level.speed.tickMs(st.player.foodEaten)
    }

    fun applySnapshot(snap: LiveCompetitiveSnapshot) {
        val firstInit = !clockState.initialized
        clockState.initialized = true
        hasSnapshot = true
        val guestCrashed = snap.guest.crashes > prevGuestCrashes
        if (guestCrashed) {
            clockState.pendingTurns.clear()
        } else {
            // Los giros se confirman en orden: si el anfitrión ya está en una dirección pendiente,
            // esa y todas las anteriores ya se ejecutaron.
            val executed = clockState.pendingTurns.indexOfLast { it.dir == snap.guest.direction }
            if (executed >= 0) {
                repeat(executed + 1) { clockState.pendingTurns.removeFirst() }
            }
            while (clockState.pendingTurns.isNotEmpty() &&
                snap.elapsedMs - clockState.pendingTurns.first().sentAtMs > GUEST_PENDING_TURN_TTL_MS
            ) {
                clockState.pendingTurns.removeFirst()
            }
        }
        val pendingTurn = clockState.pendingTurns.lastOrNull()?.dir
        // Reenvía cualquier giro que el anfitrión no tenga ni ejecutado ni en cola: si se perdieron
        // dos gestos rápidos, se recuperan ambos (no solo el último).
        if (clockState.pendingTurns.isNotEmpty() &&
            snap.elapsedMs - clockState.lastPendingResendAtMs >= GUEST_PENDING_RESEND_GAP_MS
        ) {
            clockState.lastPendingResendAtMs = snap.elapsedMs
            for (pending in clockState.pendingTurns.toList()) {
                if (snap.elapsedMs - pending.sentAtMs > GUEST_PENDING_TURN_TTL_MS) continue
                if (pending.dir == snap.guest.direction) continue
                if (pending.dir in snap.guest.queue) continue
                sendTurn(pending.dir)
            }
        }
        if (snap.status != CompetitiveStatus.Running) clockState.clearRenderFrames()
        guestEngine.reconcileAuthoritative(
            authStatus = snap.status,
            authElapsedMs = snap.elapsedMs,
            authFood = snap.food,
            authPlayer = snap.host,
            authRival = snap.guest,
            maxDriftMs = if (firstInit) 0L else 280L,
            authPlayerAccMs = snap.hostAccMs,
            authRivalAccMs = snap.guestAccMs,
            pendingLocalRivalTurn = pendingTurn
        )
        syncHudFromEngine()

        if (snap.guest.crashes > prevGuestCrashes) {
            prevGuestCrashes = snap.guest.crashes
            banner = "¡Chocaste! -1 bocado · pierdes tamaño y velocidad"
            if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        } else if (snap.host.crashes > prevHostCrashes) {
            prevHostCrashes = snap.host.crashes
            banner = "¡$hostName chocó! -1 bocado · perdió tamaño y velocidad"
        }
        if (snap.guest.foodEaten > prevGuestBites) {
            prevGuestBites = snap.guest.foodEaten
            clockState.guestEatingUntilNs = clockState.lastFrameNs + SnakePlayController.EATING_MOOD_NS
            if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        if (snap.host.foodEaten > prevHostBites) {
            prevHostBites = snap.host.foodEaten
            clockState.hostEatingUntilNs = clockState.lastFrameNs + SnakePlayController.EATING_MOOD_NS
        }
        if (!reportedFinish &&
            (snap.status == CompetitiveStatus.WonRival || snap.status == CompetitiveStatus.WonPlayer)
        ) {
            reportedFinish = true
            if (vibrate) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            finishedCallback(
                snap.status == CompetitiveStatus.WonRival,
                snap.guest.foodEaten,
                snap.host.foodEaten,
                snap.elapsedMs
            )
        }
        frameNanos = maxOf(frameNanos + 1L, clockState.lastFrameNs)
    }

    LaunchedEffect(guestEngine, snapshot) {
        snapshot?.let { applySnapshot(it) }
    }

    LaunchedEffect(guestEngine, liveSnapshots) {
        liveSnapshots?.collect { snap ->
            if (snap != null) applySnapshot(snap)
        }
    }

    LaunchedEffect(guestEngine, remoteHostTurns) {
        remoteHostTurns?.collect { dir ->
            guestEngine.playerTurn(dir)
        }
    }

    LaunchedEffect(guestEngine, hasSnapshot) {
        if (!hasSnapshot) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                clockState.lastFrameNs = now
                val dt = if (last == 0L) 0L else minOf((now - last).coerceAtLeast(0L), 100_000_000L)
                last = now
                if (dt > 0L && guestEngine.state.status == CompetitiveStatus.Running) {
                    clockState.subMsNs += dt
                    val ms = clockState.subMsNs / 1_000_000L
                    if (ms > 0L) {
                        clockState.subMsNs %= 1_000_000L
                        val before = guestEngine.state
                        val stepped = guestEngine.advanceMs(ms)
                        if (stepped.isNotEmpty() || guestEngine.state.isFinished) {
                            val after = guestEngine.state
                            if (after.rival.foodEaten > before.rival.foodEaten) {
                                clockState.guestEatingUntilNs = now + SnakePlayController.EATING_MOOD_NS
                            }
                            if (after.player.foodEaten > before.player.foodEaten) {
                                clockState.hostEatingUntilNs = now + SnakePlayController.EATING_MOOD_NS
                            }
                            syncHudFromEngine()
                        }
                    }
                }
                if (guestEngine.state.isFinished) {
                    clockState.clearRenderFrames()
                } else {
                    clockState.captureRenderFrame(now, guestEngine)
                }
                frameNanos = now
            }
        }
    }

    LaunchedEffect(banner) {
        if (banner != null) {
            delay(2_000L)
            banner = null
        }
    }

    BackHandler(enabled = true) { onExit() }

    val swipeThreshold = with(LocalDensity.current) { 24.dp.toPx() }
    val onDirection = remember(guestEngine, clockState) {
        { d: Direction ->
            if (guestEngine.rivalTurnAccepted(d)) {
                clockState.pendingTurns.addLast(PendingTurn(d, guestEngine.state.elapsedMs))
                while (clockState.pendingTurns.size > 3) clockState.pendingTurns.removeFirst()
                clockState.lastPendingResendAtMs = guestEngine.state.elapsedMs
                sendTurn(d)
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(palette.background)
            .safeDrawingPadding()
            .swipeControls(swipeThreshold, enabled = settings.control == ControlMode.SWIPE, onDirection = onDirection)
    ) {
        CompetitiveHudBox(
            goal = goal,
            playerBites = guestBites,
            playerLength = guestLength,
            playerTickMs = guestTickMs,
            rivalLabel = hostName,
            rivalBites = hostBites,
            rivalLength = hostLength,
            rivalTickMs = hostTickMs,
            collisionEnabled = snakeCollision,
            settings = settings,
            palette = palette,
            levelTitle = levelTitle,
            onAction = onExit,
            actionIsExit = true
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(
                Modifier.fillMaxSize().semantics {
                    contentDescription = "Tablero competitivo en vivo de Miau Snake"
                    stateDescription = "Tú $guestBites, $hostName $hostBites de $goal"
                }
            ) {
                if (frameNanos < 0L) return@Canvas
                val layout = backdropCache.layoutFor(size.width, size.height, level.cols, level.rows)
                val render = clockState.frameToRender(frameNanos)
                val st = render?.state ?: guestEngine.state
                val viewState = st.copy(player = st.rival, rival = st.player)
                val nowNs = clockState.lastFrameNs
                val guestMood = when {
                    st.rival.crashFlashTicks > 0 -> Mood.DEAD
                    nowNs < clockState.guestEatingUntilNs -> Mood.EATING
                    else -> Mood.NORMAL
                }
                val hostMood = when {
                    st.player.crashFlashTicks > 0 -> Mood.DEAD
                    nowNs < clockState.hostEatingUntilNs -> Mood.EATING
                    else -> Mood.NORMAL
                }
                drawCompetitiveGame(
                    model = model,
                    state = viewState,
                    layout = layout,
                    playerTheme = theme,
                    rivalTheme = rivalTheme,
                    playerAlpha = render?.rivalAlpha ?: guestEngine.rivalAlpha,
                    rivalAlpha = render?.playerAlpha ?: guestEngine.playerAlpha,
                    prevPlayerTail = render?.prevRivalTail ?: guestEngine.prevRivalTail,
                    prevRivalTail = render?.prevPlayerTail ?: guestEngine.prevPlayerTail,
                    playerMood = guestMood,
                    rivalMood = hostMood,
                    interpolate = settings.interpolate && hasSnapshot,
                    backdropCache = backdropCache
                )
            }

            if (!hasSnapshot) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(16.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(99.dp))
                        .background(palette.panel.copy(alpha = 0.94f))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    SnakeText("Sincronizando tablero con $hostName…", palette, size = 12, bold = true)
                }
            }

            banner?.let { aviso ->
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .border(1.dp, palette.food.copy(alpha = 0.7f), RoundedCornerShape(99.dp))
                        .background(palette.panel.copy(alpha = 0.94f))
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    SnakeText(aviso, palette, size = 12, bold = true)
                }
            }
        }

        if (settings.control == ControlMode.DPAD) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                DirectionPad(
                    onDirection = onDirection,
                    palette = palette,
                    modifier = Modifier.align(if (settings.leftHanded) Alignment.CenterStart else Alignment.CenterEnd)
                )
            }
        } else {
            Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) {
                SnakeText("Desliza sobre el tablero para girar", palette, size = 12, dim = true)
            }
        }
    }
}

@Composable
private fun CompetitiveHudBox(
    goal: Int,
    playerBites: Int,
    playerLength: Int,
    playerTickMs: Int,
    rivalLabel: String,
    rivalBites: Int,
    rivalLength: Int,
    rivalTickMs: Int,
    collisionEnabled: Boolean,
    settings: PlaySettings,
    palette: GamePalette,
    levelTitle: String?,
    onAction: () -> Unit,
    actionIsExit: Boolean
) {
    val actionBtn: @Composable () -> Unit = {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .border(1.dp, palette.borderSubtle, CircleShape)
                .background(palette.surfaceSubtle)
                .clickable(onClickLabel = if (actionIsExit) "Salir" else "Pausar") { onAction() }
                .semantics { contentDescription = if (actionIsExit) "Salir" else "Pausa" },
            contentAlignment = Alignment.Center
        ) {
            if (actionIsExit) {
                SnakeIcons.Close(palette.text)
            } else {
                SnakeIcons.Pause(palette.text)
            }
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, palette.borderSubtle, RoundedCornerShape(18.dp))
            .background(palette.panel)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                BasicText(
                    levelTitle.orEmpty(),
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(color = palette.text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                )
                SnakeBadge(
                    if (collisionEnabled) "CHOCAN" else "ATRAVIESAN",
                    palette,
                    highlight = true
                )
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (settings.leftHanded) actionBtn()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SnakeText("TÚ $playerBites/$goal", palette, size = 13, bold = true)
                    SnakeText("Largo $playerLength · ${playerTickMs}ms", palette, size = 12, dim = true)
                    SnakeProgressBar(playerBites.toFloat() / goal.toFloat(), palette)
                }
                Box(Modifier.size(1.dp, 34.dp).background(palette.borderSubtle))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BasicText(
                        "${rivalLabel.take(10)} $rivalBites/$goal",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = palette.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    )
                    SnakeText("Largo $rivalLength · ${rivalTickMs}ms", palette, size = 12, dim = true)
                    SnakeProgressBar(rivalBites.toFloat() / goal.toFloat(), palette)
                }
                if (!settings.leftHanded) actionBtn()
            }
        }
    }
}

@Composable
private fun CompetitiveScrim(
    palette: GamePalette,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        Modifier.fillMaxSize().background(Color(0xD90A0D0B)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .padding(20.dp)
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, palette.borderSubtle, RoundedCornerShape(24.dp))
                .background(palette.panel)
                .padding(22.dp)
                .semantics(mergeDescendants = false) { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            content = content
        )
    }
}
