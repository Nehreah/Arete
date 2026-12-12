package com.renea.arete_social.feature.miausnake.match

import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.core.ScheduledCompetitiveTurn
import com.renea.arete_social.feature.miausnake.core.SnakeCompetitor

/** Márgenes iniciales de ida y vuelta; no se usa el reloj de pared del otro teléfono. */
enum class LiveMatchTiming(
    val wire: String,
    val turnLeadMs: Long,
    val minStepMs: Int,
    val interpolationMs: Long,
    val retryMs: Long
) {
    WIFI("W", 80L, 0, 75L, 55L),
    BLUETOOTH("B", 220L, 300, 120L, 125L);

    fun planTurn(
        snake: SnakeCompetitor,
        dir: Direction,
        pending: List<ScheduledCompetitiveTurn>,
        stepMs: Int,
        accumulatedMs: Long,
        snapshotAgeMs: Long = 0L
    ): ScheduledCompetitiveTurn? {
        val previous = pending.lastOrNull()
        val direction = previous?.dir ?: snake.direction
        if (pending.size >= 2 || dir == direction || dir == direction.opposite) return null
        val interval = stepMs.coerceAtLeast(1).toLong()
        val phase = accumulatedMs.coerceIn(0L, interval - 1)
        val steps = (phase + snapshotAgeMs + turnLeadMs + interval - 1) / interval
        val target = maxOf(snake.ticksMoved + steps, (previous?.tick ?: snake.ticksMoved) + 1)
        if (target - snake.ticksMoved > ScheduledCompetitiveTurn.MAX_AHEAD) return null
        return ScheduledCompetitiveTurn(target, snake.crashes, dir)
    }
}
