package com.renea.arete_social.feature.miausnake.ui.play

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.CompetitiveEngine
import com.renea.arete_social.feature.miausnake.core.CompetitiveStatus
import com.renea.arete_social.feature.miausnake.core.CompetitorId
import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.core.Level
import com.renea.arete_social.feature.miausnake.core.ScheduledCompetitiveTurn
import com.renea.arete_social.feature.miausnake.core.TurnInput
import com.renea.arete_social.feature.miausnake.core.bot.CompetitiveBot
import com.renea.arete_social.feature.miausnake.match.LiveCompetitiveSnapshot
import com.renea.arete_social.feature.miausnake.match.LiveMatchTiming
import com.renea.arete_social.feature.miausnake.ui.render.Mood

enum class CompetitivePlayEvent { PlayerBite, RivalBite, PlayerCrash, RivalCrash, WonPlayer, WonRival }

/**
 * Orquesta una partida competitiva en el mismo mapa contra la IA o contra un amigo en vivo:
 * cuenta atrás, paso de tiempo virtual para ambas serpientes con velocidades independientes,
 * registro de entradas del jugador y avisos de choque/bocado.
 */
class CompetitivePlayController(
    val level: Level,
    val seed: Long,
    val snakeCollision: Boolean,
    private var liveTiming: LiveMatchTiming? = null,
    private val countdownStepNs: Long = SnakePlayController.COUNTDOWN_STEP_NS,
    private val eatingMoodNs: Long = SnakePlayController.EATING_MOOD_NS,
    skipCountdown: Boolean = liveTiming != null
) {
    val engine = CompetitiveEngine(
        level = level,
        seed = seed,
        snakeCollision = snakeCollision,
        minStepMs = liveTiming?.minStepMs ?: 0,
        rivalDecision = if (liveTiming != null) {
            { st, _ -> st.rival.direction }
        } else {
            { st, lv -> CompetitiveBot.nextDirection(st, lv) }
        }
    )
    private val recordedInputs = ArrayList<TurnInput>()

    var phase by mutableStateOf(if (skipCountdown) PlayPhase.Playing else PlayPhase.Countdown)
        private set

    var countdown by mutableIntStateOf(if (skipCountdown) 0 else SnakePlayController.COUNTDOWN_FROM)
        private set

    var playerBites by mutableIntStateOf(0)
        private set
    var rivalBites by mutableIntStateOf(0)
        private set
    var playerLength by mutableIntStateOf(engine.state.player.snake.size)
        private set
    var rivalLength by mutableIntStateOf(engine.state.rival.snake.size)
        private set
    var playerScore by mutableIntStateOf(0)
        private set
    var playerTickMs by mutableIntStateOf(engine.playerTickMs())
        private set
    var rivalTickMs by mutableIntStateOf(engine.rivalTickMs())
        private set
    var playerCrashes by mutableIntStateOf(0)
        private set
    var rivalCrashes by mutableIntStateOf(0)
        private set
    var elapsedMs by mutableLongStateOf(0L)
        private set

    var crashBanner by mutableStateOf<String?>(null)
        private set

    var frame by mutableLongStateOf(0L)
        private set

    var playerMood: Mood = Mood.NORMAL
        private set
    var rivalMood: Mood = Mood.NORMAL
        private set

    val prevPlayerTail: Cell?
        get() = engine.prevPlayerTail
    val prevRivalTail: Cell?
        get() = engine.prevRivalTail

    val playerRenderAlpha: Float
        get() {
            if (liveTiming == null) return engine.playerAlpha
            if (prevPlayerTail == null) return 1f
            return playerTimingChange?.progress(
                engine.state.player.ticksMoved, engine.currentPlayerAccMs, engine.playerTickMs()
            ) ?: engine.playerAlpha
        }

    val rivalRenderAlpha: Float
        get() {
            if (liveTiming == null) return engine.rivalAlpha
            if (prevRivalTail == null) return 1f
            return rivalTimingChange?.progress(
                engine.state.rival.ticksMoved, engine.currentRivalAccMs, engine.rivalTickMs()
            ) ?: engine.rivalAlpha
        }

    var snapPose: Boolean = true
        private set

    var onEvent: (CompetitivePlayEvent) -> Unit = {}
    var onSnapshotStep: ((LiveCompetitiveSnapshot, Boolean) -> Unit)? = null

    private var dirty = true
    private var countdownAccNs = 0L
    private var subMsAccNs = 0L
    private var playerEatingUntilNs = 0L
    private var rivalEatingUntilNs = 0L
    private var crashBannerUntilNs = 0L
    private var nowNs = 0L
    private var lastSnapshotMs = -LIVE_HEARTBEAT_MS
    private var playerTimingChange: StepTimingChange? = null
    private var rivalTimingChange: StepTimingChange? = null

    /** Conserva la pose al alargar un paso que ya se está dibujando. */
    private data class StepTimingChange(val tick: Long, val accMs: Long, val alpha: Float) {
        fun progress(currentTick: Long, currentAccMs: Long, stepMs: Int): Float? {
            if (currentTick != tick) return null
            val remainingMs = (stepMs - accMs).coerceAtLeast(1L)
            val progress = ((currentAccMs - accMs).toFloat() / remainingMs).coerceIn(0f, 1f)
            return alpha + (1f - alpha) * progress
        }
    }

    val playerInputs: List<TurnInput> get() = recordedInputs

    fun onFrame(nowNs: Long, dtNs: Long) {
        this.nowNs = nowNs
        when (phase) {
            PlayPhase.Countdown -> advanceCountdown(dtNs)
            PlayPhase.Playing -> advanceGame(dtNs)
            else -> Unit
        }
        if (crashBanner != null && nowNs >= crashBannerUntilNs) {
            crashBanner = null
        }
        val st = engine.state
        playerMood = when {
            st.player.crashFlashTicks > 0 -> Mood.DEAD
            nowNs < playerEatingUntilNs -> Mood.EATING
            else -> Mood.NORMAL
        }
        rivalMood = when {
            st.rival.crashFlashTicks > 0 -> Mood.DEAD
            nowNs < rivalEatingUntilNs -> Mood.EATING
            else -> Mood.NORMAL
        }
        if (dirty || phase == PlayPhase.Countdown || phase == PlayPhase.Playing) {
            frame = nowNs
            dirty = false
        }
    }

    fun turn(d: Direction) {
        if (phase == PlayPhase.Paused || phase == PlayPhase.Finished) return
        val p = engine.state.player
        val timing = liveTiming
        if (timing != null) {
            val turn = timing.planTurn(
                p, d, engine.pendingPlayerTurns(), engine.playerTickMs(), engine.currentPlayerAccMs
            ) ?: return
            engine.scheduleTurn(CompetitorId.PLAYER, turn)
            return
        }
        val ref = p.queue.lastOrNull() ?: p.direction
        if (p.queue.size < 2 && d != ref && d != ref.opposite) {
            recordedInputs.add(TurnInput(p.ticksMoved, d))
            engine.playerTurn(d)
        }
    }

    fun remoteRivalTurn(turn: ScheduledCompetitiveTurn) {
        if (liveTiming != null && phase == PlayPhase.Playing) engine.scheduleTurn(CompetitorId.RIVAL, turn)
    }

    fun useBluetoothTiming() {
        if (liveTiming != LiveMatchTiming.WIFI || phase != PlayPhase.Playing) return
        playerTimingChange = StepTimingChange(engine.state.player.ticksMoved, engine.currentPlayerAccMs, engine.playerAlpha)
        rivalTimingChange = StepTimingChange(engine.state.rival.ticksMoved, engine.currentRivalAccMs, engine.rivalAlpha)
        liveTiming = LiveMatchTiming.BLUETOOTH
        engine.increaseMinimumStepMs(LiveMatchTiming.BLUETOOTH.minStepMs)
        playerTickMs = engine.playerTickMs()
        rivalTickMs = engine.rivalTickMs()
        publishSnapshot(important = true)
    }

    fun pause() {
        when (phase) {
            PlayPhase.Playing -> {
                engine.pause()
                phase = PlayPhase.Paused
            }
            PlayPhase.Countdown -> phase = PlayPhase.Paused
            else -> return
        }
        dirty = true
    }

    fun requestResume() {
        if (phase != PlayPhase.Paused) return
        countdown = SnakePlayController.COUNTDOWN_FROM
        countdownAccNs = 0L
        snapPose = true
        phase = PlayPhase.Countdown
    }

    private fun advanceCountdown(dtNs: Long) {
        countdownAccNs += minOf(dtNs, MAX_COUNTDOWN_DT_NS)
        while (countdownAccNs >= countdownStepNs) {
            countdownAccNs -= countdownStepNs
            countdown -= 1
            if (countdown <= 0) {
                engine.resume()
                subMsAccNs = 0L
                phase = PlayPhase.Playing
                publishSnapshot(important = true)
                return
            }
        }
    }

    private fun advanceGame(dtNs: Long) {
        val clamped = minOf(dtNs.coerceAtLeast(0L), MAX_GAME_DT_NS)
        subMsAccNs += clamped
        val ms = subMsAccNs / 1_000_000L
        subMsAccNs %= 1_000_000L

        if (ms > 0L) snapPose = false
        val before = engine.state
        val stepped = engine.advanceMs(ms)
        if (stepped.isEmpty() && !engine.state.isFinished) {
            if (liveTiming != null && engine.state.elapsedMs - lastSnapshotMs >= LIVE_HEARTBEAT_MS) {
                publishSnapshot(important = false)
            }
            return
        }
        val after = engine.state
        playerBites = after.player.foodEaten
        rivalBites = after.rival.foodEaten
        playerLength = after.player.targetLength
        rivalLength = after.rival.targetLength
        playerScore = after.player.score
        playerTickMs = engine.playerTickMs()
        rivalTickMs = engine.rivalTickMs()
        playerCrashes = after.player.crashes
        rivalCrashes = after.rival.crashes
        elapsedMs = after.elapsedMs

        if (after.player.crashes > before.player.crashes) {
            crashBanner = "¡Chocaste! -1 bocado · pierdes tamaño y velocidad"
            crashBannerUntilNs = nowNs + CRASH_BANNER_NS
            onEvent(CompetitivePlayEvent.PlayerCrash)
        } else if (after.rival.crashes > before.rival.crashes) {
            crashBanner = "¡El rival chocó! -1 bocado · perdió tamaño y velocidad"
            crashBannerUntilNs = nowNs + CRASH_BANNER_NS
            onEvent(CompetitivePlayEvent.RivalCrash)
        }

        if (after.player.foodEaten > before.player.foodEaten && after.status == CompetitiveStatus.Running) {
            playerEatingUntilNs = nowNs + eatingMoodNs
            onEvent(CompetitivePlayEvent.PlayerBite)
        }
        if (after.rival.foodEaten > before.rival.foodEaten && after.status == CompetitiveStatus.Running) {
            rivalEatingUntilNs = nowNs + eatingMoodNs
            onEvent(CompetitivePlayEvent.RivalBite)
        }

        val crashedOrAte = after.player.crashes != before.player.crashes ||
            after.rival.crashes != before.rival.crashes ||
            after.player.foodEaten != before.player.foodEaten ||
            after.rival.foodEaten != before.rival.foodEaten ||
            after.status != CompetitiveStatus.Running
        publishSnapshot(crashedOrAte)

        when (after.status) {
            CompetitiveStatus.WonPlayer -> finish(CompetitivePlayEvent.WonPlayer)
            CompetitiveStatus.WonRival -> finish(CompetitivePlayEvent.WonRival)
            else -> Unit
        }
    }

    private fun publishSnapshot(important: Boolean) {
        val listener = onSnapshotStep ?: return
        lastSnapshotMs = engine.state.elapsedMs
        listener(
            LiveCompetitiveSnapshot.fromState(engine.state, engine.currentPlayerAccMs, engine.currentRivalAccMs, liveTiming),
            important
        )
    }

    private fun finish(event: CompetitivePlayEvent) {
        phase = PlayPhase.Finished
        dirty = true
        onEvent(event)
    }

    companion object {
        private const val MAX_COUNTDOWN_DT_NS = 250_000_000L
        private const val MAX_GAME_DT_NS = 100_000_000L
        private const val LIVE_HEARTBEAT_MS = 160L
        private const val CRASH_BANNER_NS = 2_000_000_000L
    }
}
