package com.renea.arete_social.gui.tamagotchi

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class HabitatNavigationRegressionTest {
    @Test fun boundedDistancesMatchIndividualRoutes() {
        val random = Random(1307)
        repeat(16) {
            val w = 12; val h = 9
            val blocked = IntArray(w*h) { if (random.nextInt(5)==0) 1 else 0 }
            val start = HabitatCell(random.nextInt(w), random.nextInt(h))
            blocked[start.y*w+start.x] = 0
            val nav = HabitatNavigation(w,h,blocked)
            val distances = nav.distances(start,5)
            for (y in 0 until h) for (x in 0 until w) {
                val goal = HabitatCell(x,y)
                assertEquals((nav.route(start,goal).size-1).takeIf { it in 0..5 }, distances[goal])
            }
        }
    }
    @Test fun boundedDistancesHandleInvalidOriginsAndIslands() {
        val nav = HabitatNavigation(2,2,intArrayOf(0,1,1,0))
        assertEquals(mapOf(HabitatCell(0,0) to 0), nav.distances(HabitatCell(0,0),5))
        assertTrue(nav.distances(HabitatCell(1,0),5).isEmpty())
        assertTrue(nav.distances(HabitatCell(-1,0),5).isEmpty())
        assertEquals(1,nav.distances(HabitatCell(0,0),0).size)
    }
}
