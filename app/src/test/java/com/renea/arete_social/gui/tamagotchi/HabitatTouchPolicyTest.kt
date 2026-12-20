package com.renea.arete_social.gui.tamagotchi
import org.junit.Assert.*
import org.junit.Test
class HabitatTouchPolicyTest {
    @Test fun cameraDensityAndViewport() {
        val t=HabitatTouchTransform(20f,-10f,5f,2f)
        assertEquals(HabitatCell(1,0),t.cell(40f,30f,300,200)); assertNull(t.cell(-1f,30f,300,200)); assertNull(t.cell(300f,30f,300,200))
    }
    @Test fun slopIsSticky() {
        val g=HabitatTouchSlop(10f,10f,8f)
        assertFalse(g.update(13f,14f)); assertTrue(g.update(19f,10f)); assertTrue(g.update(10f,10f))
    }
    @Test fun throttleAndFlush() {
        val t=HabitatDragTargets(); val a=HabitatCell(1,1); val b=HabitatCell(2,1)
        t.sample(a); assertEquals(a,t.poll(100)); assertNull(t.poll(200))
        t.sample(b); assertNull(t.poll(120)); assertEquals(b,t.poll(120,true)); assertNull(t.poll(121,true))
        t.sample(null); assertNull(t.poll(220,true))
    }
    @Test fun routeReplansFromCompletedStep() {
        val nav=HabitatNavigation(4,3,intArrayOf(0,0,0,0,0,1,1,0,0,0,0,0)); val cursor=HabitatRouteCursor(nav)
        val first=cursor.next(HabitatCell(0,0),HabitatCell(3,0))!!
        assertEquals(HabitatCell(1,0),first); assertEquals(HabitatCell(0,0),cursor.next(first,HabitatCell(0,2)))
        assertNull(cursor.next(first,HabitatCell(1,1)))
    }
}
