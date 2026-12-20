package com.renea.arete_social.feature.miausnake.ui.play

import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.CompetitiveStatus
import com.renea.arete_social.feature.miausnake.core.SnakeCompetitor
import com.renea.arete_social.feature.miausnake.match.LiveCompetitiveSnapshot
import com.renea.arete_social.feature.miausnake.match.LiveMatchTiming

internal const val LIVE_SNAPSHOT_TIMEOUT_MS = 850L

/** Reloj de presentación del invitado; los controles siguen usando el último tablero recibido. */
internal class LiveGuestPresentation(
    initial: LiveCompetitiveSnapshot,
    private val stepMs: (bites: Int) -> Int
) {
    private data class Pending(val board: LiveCompetitiveSnapshot, val atMs: Long)
    private val pending = ArrayDeque<Pending>()
    private var hostOriginMs = 0L
    private var localOriginMs = 0L
    private var lastReceived: Pending? = null

    var board = initial
        private set
    val guestMotion = LiveSnakeMotion()
    val hostMotion = LiveSnakeMotion()

    fun receive(snapshot: LiveCompetitiveSnapshot, nowMs: Long, interpolate: Boolean) {
        val previous = lastReceived
        if (previous != null && snapshot.elapsedMs < previous.board.elapsedMs) return
        lastReceived = Pending(snapshot, nowMs)
        val margin = (snapshot.timing ?: LiveMatchTiming.WIFI).interpolationMs
        val planned = localOriginMs + (snapshot.elapsedMs - hostOriginMs)
        if (!interpolate || previous == null ||
            snapshot.status != CompetitiveStatus.Running || previous.board.status != CompetitiveStatus.Running ||
            snapshot.timing != previous.board.timing ||
            snapshot.guest.crashes != previous.board.guest.crashes || snapshot.host.crashes != previous.board.host.crashes ||
            nowMs - previous.atMs >= LIVE_SNAPSHOT_TIMEOUT_MS ||
            planned !in (nowMs - margin)..(nowMs + margin * 2) || pending.size >= MAX_PENDING
        ) {
            pending.clear()
            hostOriginMs = snapshot.elapsedMs
            localOriginMs = nowMs + margin
            present(snapshot, nowMs, animate = false)
            return
        }
        pending.addLast(Pending(snapshot, planned.coerceAtLeast(nowMs)))
    }

    fun advance(nowMs: Long) {
        while (pending.firstOrNull()?.let { it.atMs <= nowMs } == true) {
            val next = pending.removeFirst()
            present(next.board, next.atMs, animate = true)
        }
    }

    private fun present(snapshot: LiveCompetitiveSnapshot, atMs: Long, animate: Boolean) {
        val minStepMs = (snapshot.timing ?: LiveMatchTiming.WIFI).minStepMs
        guestMotion.update(board.guest, snapshot.guest, atMs, stepMs(snapshot.guest.foodEaten).coerceAtLeast(minStepMs), animate)
        hostMotion.update(board.host, snapshot.host, atMs, stepMs(snapshot.host.foodEaten).coerceAtLeast(minStepMs), animate)
        board = snapshot
    }

    private companion object {
        const val MAX_PENDING = 12
    }
}

internal class LiveSnakeMotion {
    private var movedAtMs = 0L
    private var durationMs = 1
    var prevTail: Cell? = null
        private set

    fun update(previous: SnakeCompetitor, current: SnakeCompetitor, atMs: Long, stepMs: Int, animate: Boolean) {
        if (!animate) {
            prevTail = null
            return
        }
        if (previous.snake == current.snake && previous.ticksMoved == current.ticksMoved &&
            previous.crashes == current.crashes
        ) return
        val movedOne = current.crashes == previous.crashes && current.ticksMoved == previous.ticksMoved + 1 &&
            current.snake.drop(1).take(previous.snake.size - 1) == previous.snake.dropLast(1)
        prevTail = previous.snake.lastOrNull().takeIf { movedOne }
        movedAtMs = atMs
        durationMs = stepMs.coerceAtLeast(1)
    }

    fun alpha(nowMs: Long): Float =
        if (prevTail == null) 1f else ((nowMs - movedAtMs).toFloat() / durationMs).coerceIn(0f, 1f)
}
