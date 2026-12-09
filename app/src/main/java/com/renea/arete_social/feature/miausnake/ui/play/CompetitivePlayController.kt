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
import com.renea.arete_social.feature.miausnake.core.TurnInput
import com.renea.arete_social.feature.miausnake.core.bot.CompetitiveBot
import com.renea.arete_social.feature.miausnake.match.LiveCompetitiveSnapshot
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
    val remoteControlledRival: Boolean = false,
    private val countdownStepNs: Long = SnakePlayController.COUNTDOWN_STEP_NS,
    private val eatingMoodNs: Long = SnakePlayController.EATING_MOOD_NS,
    skipCountdown: Boolean = remoteControlledRival
) {
    val engine = CompetitiveEngine(
        level = level,
        seed = seed,
        snakeCollision = snakeCollision,
        rivalDecision = if (remoteControlledRival) {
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

    var snapPose: Boolean = true
        private set

    var onEvent: (CompetitivePlayEvent) -> Unit = {}
    var onSnapshotStep: ((LiveCompetitiveSnapshot, Boolean) -> Unit)? = null
    var onLocalTurn: ((Direction) -> Unit)? = null

    private var dirty = true
    private var countdownAccNs = 0L
    private var subMsAccNs = 0L
    private var playerEatingUntilNs = 0L
    private var rivalEatingUntilNs = 0L
    private var crashBannerUntilNs = 0L
    private var nowNs = 0L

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
        val tickActual = engine.state.player.ticksMoved
        val p = engine.state.player
        val ref = p.queue.lastOrNull() ?: p.direction
        if (p.queue.size < 2 && d != ref && d != ref.opposite) {
            recordedInputs.add(TurnInput(tickActual, d))
            engine.playerTurn(d)
            onLocalTurn?.invoke(d)
            if (remoteControlledRival && phase == PlayPhase.Playing) {
                onSnapshotStep?.invoke(
                    LiveCompetitiveSnapshot.fromState(engine.state, engine.currentPlayerAccMs, engine.currentRivalAccMs),
                    true
                )
            }
        }
    }

    fun remoteRivalTurn(d: Direction) {
        if (phase == PlayPhase.Finished) return
        if (engine.rivalTurnAccepted(d) && phase == PlayPhase.Playing) {
            onSnapshotStep?.invoke(
                LiveCompetitiveSnapshot.fromState(engine.state, engine.currentPlayerAccMs, engine.currentRivalAccMs),
                false
            )
        }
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
                onSnapshotStep?.invoke(
                    LiveCompetitiveSnapshot.fromState(engine.state, engine.currentPlayerAccMs, engine.currentRivalAccMs),
                    true
                )
                return
            }
        }
    }

    private fun advanceGame(dtNs: Long) {
        val clamped = minOf(dtNs.coerceAtLeast(0L), MAX_GAME_DT_NS)
        subMsAccNs += clamped
        val ms = subMsAccNs / 1_000_000L
        if (ms <= 0L) return
        subMsAccNs %= 1_000_000L

        snapPose = false
        val before = engine.state
        val stepped = engine.advanceMs(ms)
        if (stepped.isEmpty() && !engine.state.isFinished) {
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

        val snapshotListener = onSnapshotStep
        if (snapshotListener != null) {
            val crashedOrAte = after.player.crashes != before.player.crashes ||
                after.rival.crashes != before.rival.crashes ||
                after.player.foodEaten != before.player.foodEaten ||
                after.rival.foodEaten != before.rival.foodEaten ||
                after.status != CompetitiveStatus.Running
            snapshotListener(
                LiveCompetitiveSnapshot.fromState(after, engine.currentPlayerAccMs, engine.currentRivalAccMs),
                crashedOrAte
            )
        }

        when (after.status) {
            CompetitiveStatus.WonPlayer -> finish(CompetitivePlayEvent.WonPlayer)
            CompetitiveStatus.WonRival -> finish(CompetitivePlayEvent.WonRival)
            else -> Unit
        }
    }

    private fun finish(event: CompetitivePlayEvent) {
        phase = PlayPhase.Finished
        dirty = true
        onEvent(event)
    }

    companion object {
        private const val MAX_COUNTDOWN_DT_NS = 250_000_000L
        private const val MAX_GAME_DT_NS = 100_000_000L
        private const val CRASH_BANNER_NS = 2_000_000_000L
    }
}
