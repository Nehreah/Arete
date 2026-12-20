package com.renea.arete_social.gui.tamagotchi

import org.junit.Assert.*
import org.junit.Test

class HabitatInteractionTest {
    @Test fun bedHasFrontContactAndBoundedVisualTravel() {
        val nav = HabitatNavigation(6, 6, IntArray(36).apply { this[14] = 1; this[15] = 1 })
        val route = nav.approachBed(HabitatCell(0, 0), 2, 2, 2)!!
        assertTrue(route.last() in listOf(HabitatCell(2, 3), HabitatCell(3, 3)))
        assertTrue(route.all(nav::walkable))
        assertEquals(2f, BedMotion.anchor(2f, 5f, 0f), 0f)
        assertEquals(3.5f, BedMotion.anchor(2f, 5f, .5f), 0f)
        assertEquals(5f, BedMotion.anchor(2f, 5f, 2f), 0f)
    }

    @Test fun scratchHasEntryContactAndExit() {
        val t = HabitatInteractionTimeline.forProp("scratch")!!
        assertEquals(7680L, t.durationMs)
        assertEquals(listOf(0, 1), t.frames.take(2))
        assertEquals(listOf(6, 7), t.frames.takeLast(2))
        assertEquals(11, t.frames.count { it == 3 })
        assertNull(HabitatInteractionTimeline.forProp("unknown"))
    }

    @Test fun scratchReactionFollowsContactAndResets() {
        for (frame in listOf(0, 7)) assertEquals(ScratchContact(0f, 0f, 0), ScratchContact.at(frame))
        assertTrue(ScratchContact.at(2).sway < 0)
        assertTrue(ScratchContact.at(4).sway > 0)
        assertEquals(3, ScratchContact.at(2).fibers)
        assertEquals(3, ScratchContact.at(4).fibers)
        for (frame in 1..6) assertTrue(ScratchContact.at(frame).pressure in 0f..1f)
        assertEquals(0, ScratchContact.at(1).fibers)
        assertEquals(0, ScratchContact.at(6).fibers)
    }

    @Test fun fountainHasEightContactCycles() {
        val t = HabitatInteractionTimeline.forProp("fountain")!!
        assertEquals(5760L, t.durationMs)
        assertEquals(8, t.frames.count { it == 3 })
        assertEquals(listOf(0, 1), t.frames.take(2))
        assertEquals(listOf(6, 7), t.frames.takeLast(2))
    }

    @Test fun terminalSequenceAndFrontContact() {
        val t = HabitatInteractionTimeline.forProp("terminal")!!
        assertEquals(7040L, t.durationMs)
        assertEquals(10, t.frames.count { it == 3 })
        assertEquals(listOf(0, 1), t.frames.take(2))
        assertEquals(listOf(6, 7), t.frames.takeLast(2))
        val blocked = IntArray(36).apply { this[14] = 1; this[15] = 1 }
        val nav = HabitatNavigation(6, 6, blocked)
        for (start in listOf(HabitatCell(0, 0), HabitatCell(5, 0), HabitatCell(0, 5), HabitatCell(5, 5))) {
            val path = nav.approachTerminal(start, 2, 2, 2)!!
            assertTrue(path.last() in listOf(HabitatCell(2, 3), HabitatCell(3, 3)))
            assertTrue(path.all(nav::walkable))
        }
        blocked[20] = 1; blocked[21] = 1
        assertNull(HabitatNavigation(6, 6, blocked).approachTerminal(HabitatCell(0, 0), 2, 2, 2))
    }

    @Test fun foodCyclesAndDepletion() {
        for ((id, duration) in listOf("bowl" to 6400L, "sun_food" to 7680L)) {
            val t = HabitatInteractionTimeline.forProp(id)!!
            assertEquals(duration, t.durationMs)
            assertEquals(0, t.foodLevel(0))
            assertEquals(3, t.foodLevel(t.frames.lastIndex))
            assertEquals(listOf(0, 1, 2, 3), t.frames.indices.map(t::foodLevel).distinct())
        }
    }

    @Test fun approachesFromFourSides() {
        val collision = IntArray(25).apply { this[12] = 1 }
        val nav = HabitatNavigation(5, 5, collision)
        for (start in listOf(HabitatCell(0, 2), HabitatCell(4, 2), HabitatCell(2, 0), HabitatCell(2, 4))) {
            val path = nav.approach(start, 2, 2, 1, false)!!
            assertEquals(2, path.size)
            assertTrue(path.all(nav::walkable))
        }
    }

    @Test fun verticalPreferenceFallsBackWhenBlocked() {
        val collision = IntArray(25).apply { this[7] = 1; this[12] = 1; this[17] = 1 }
        val nav = HabitatNavigation(5, 5, collision)
        assertEquals(HabitatCell(1, 2), nav.approach(HabitatCell(0, 2), 2, 2, 1, true)?.last())
    }

    @Test fun unreachableContactIsRejected() {
        val collision = IntArray(25).apply { for (i in listOf(7, 11, 12, 13, 17)) this[i] = 1 }
        assertNull(HabitatNavigation(5, 5, collision).approach(HabitatCell(0, 0), 2, 2, 1, false))
    }
}
