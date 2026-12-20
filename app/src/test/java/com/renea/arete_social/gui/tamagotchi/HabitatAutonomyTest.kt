package com.renea.arete_social.gui.tamagotchi

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class HabitatAutonomyTest {
    @Test fun routesStayReachableAndAvoidPortalDestinations() {
        val nav = HabitatNavigation(9, 9, IntArray(81) { if (it % 9 == 7) 1 else 0 })
        val random = Random(42)
        val start = HabitatCell(4, 4)
        val portal = HabitatCell(4, 6)
        val interest = HabitatCell(5, 5)
        var visits = 0
        repeat(100) {
            val target = HabitatAutonomy.destination(nav, start, setOf(portal), listOf(interest), random)!!
            assertTrue(target != start && target != portal && nav.walkable(target))
            assertTrue(nav.route(start, target).size in 3..6)
            assertTrue(HabitatAutonomy.idleDelay(random) in 4500L..10000L)
            if (target == interest) visits++
        }
        assertTrue(visits > 0)
        assertNull(HabitatAutonomy.destination(HabitatNavigation(1, 1, intArrayOf(0)), HabitatCell(0, 0), emptySet(), emptyList(), random))
        assertEquals(8, HabitatAutonomy.destination(nav, HabitatCell(8, 4), emptySet(), listOf(interest), random)?.x)
    }
    @Test fun thoughtsPrioritizeUrgentNeeds() {
        assertNull(HabitatAutonomy.thought(100,100,100,100,100,false))
        assertEquals("Tengo hambre", HabitatAutonomy.thought(30,100,100,100,100,false))
        assertEquals("Tengo sed", HabitatAutonomy.thought(30,30,100,100,100,false))
        assertEquals("Tengo sueño", HabitatAutonomy.thought(100,100,25,100,100,false))
        assertEquals("Quiero jugar", HabitatAutonomy.thought(100,100,100,30,100,false))
        assertEquals("Necesito analizarme", HabitatAutonomy.thought(100,100,100,100,30,false))
        assertEquals("Necesito reparación", HabitatAutonomy.thought(0,0,0,0,0,true))
    }
}
