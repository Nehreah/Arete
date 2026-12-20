package com.renea.arete_social.feature.miausnake.ui

import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.CompetitiveStatus
import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.core.SnakeCompetitor
import com.renea.arete_social.feature.miausnake.match.LiveCompetitiveSnapshot
import com.renea.arete_social.feature.miausnake.match.LiveMatchTiming
import com.renea.arete_social.feature.miausnake.ui.play.LiveGuestPresentation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveGuestPresentationTest {
    @Test fun `absorbe la variacion de llegada y usa la cadencia del tablero`() {
        val start = board(0, 0)
        val presentation = LiveGuestPresentation(start) { 200 }
        val first = board(200, 1)
        val second = board(400, 2)
        presentation.receive(start, 1_000, interpolate = true)
        presentation.receive(first, 1_250, interpolate = true)
        presentation.advance(1_274)
        assertEquals(start, presentation.board)
        presentation.advance(1_275)
        assertEquals(first, presentation.board)
        assertEquals(0f, presentation.guestMotion.alpha(1_275), 0f)
        assertEquals(0.5f, presentation.guestMotion.alpha(1_375), 0f)

        presentation.receive(second, 1_395, interpolate = true)
        presentation.advance(1_474)
        assertEquals(first, presentation.board)
        assertEquals(1f, presentation.guestMotion.alpha(1_475), 0f)
        presentation.advance(1_475)
        assertEquals(second, presentation.board)
        assertEquals(first.host.snake.last(), presentation.hostMotion.prevTail)
        assertEquals(0f, presentation.hostMotion.alpha(1_475), 0f)
    }

    @Test fun `un salto confirmado no inventa posiciones intermedias y el choque descarta la cola`() {
        val start = board(0, 0)
        val presentation = LiveGuestPresentation(start) { 200 }
        presentation.receive(start, 0, interpolate = true)
        val skipped = board(400, 2)
        presentation.receive(skipped, 400, interpolate = true)
        presentation.advance(475)
        assertEquals(skipped, presentation.board)
        assertNull(presentation.guestMotion.prevTail)

        presentation.receive(board(600, 3), 600, interpolate = true)
        val crash = board(610, 3).let { it.copy(guest = it.guest.copy(crashes = 1)) }
        presentation.receive(crash, 610, interpolate = true)
        assertEquals(crash, presentation.board)
        presentation.advance(800)
        assertEquals(crash, presentation.board)
    }

    @Test fun `recupera despues de una pausa y muestra el final sin retraso`() {
        val start = board(0, 0)
        val presentation = LiveGuestPresentation(start) { 200 }
        presentation.receive(start, 0, interpolate = true)
        val recovered = board(1_000, 5).copy(timing = LiveMatchTiming.BLUETOOTH)
        presentation.receive(recovered, 1_000, interpolate = true)
        assertEquals(recovered, presentation.board)
        assertNull(presentation.hostMotion.prevTail)

        val next = board(1_300, 6).copy(timing = LiveMatchTiming.BLUETOOTH)
        presentation.receive(next, 1_300, interpolate = true)
        presentation.advance(1_420)
        assertEquals(next, presentation.board)
        assertEquals(0.5f, presentation.guestMotion.alpha(1_570), 0f)

        val final = next.copy(status = CompetitiveStatus.WonRival, elapsedMs = 1_500)
        presentation.receive(final, 1_501, interpolate = true)
        assertEquals(final, presentation.board)
        assertNull(presentation.hostMotion.prevTail)
    }

    private fun board(elapsedMs: Long, ticks: Int): LiveCompetitiveSnapshot {
        fun snake(y: Int) = SnakeCompetitor(
            snake = (2 downTo 0).map { Cell(it + ticks, y) },
            direction = Direction.RIGHT,
            ticksMoved = ticks.toLong()
        )
        return LiveCompetitiveSnapshot(CompetitiveStatus.Running, elapsedMs, Cell(20, 0), snake(0), snake(1))
    }
}
