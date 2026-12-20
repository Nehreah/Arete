package com.renea.arete_social.gui.tamagotchi

import org.junit.Assert.*
import org.junit.Test

class TunnelMotionTest {
    @Test fun entryAndExitAreReversible() {
        val start = TunnelMotion.at(0f)
        val end = TunnelMotion.at(1f)
        assertEquals(TunnelMotion(0f, 1f, 1f, 1f), start)
        assertEquals(1f, end.travel, 0f)
        assertEquals(0f, end.alpha, 0f)
        assertEquals(start, TunnelMotion.at(-1f))
        assertEquals(end, TunnelMotion.at(2f))
        val middle = TunnelMotion.at(.5f)
        assertTrue(middle.length > 1f && middle.width < 1f)
        val frames = (0..100).map { TunnelMotion.at(it / 100f) }
        assertTrue(frames.zipWithNext().all { (a,b) -> a.travel <= b.travel && a.alpha >= b.alpha })
    }
}
