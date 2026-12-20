package com.renea.arete_social.gui.tamagotchi

import org.junit.Assert.*
import org.junit.Test

class HabitatWakeSequenceTest {
    private val nav = HabitatNavigation(3,2,intArrayOf(0,0,0,0,1,0))
    private val origin = HabitatCell(0,0)
    private val target = HabitatCell(2,1)
    @Test fun requestsWaitForObservedWakeAndVisualExit() {
        val request = HabitatWakeSequence.resting().request(target,nav,origin)
        assertEquals(HabitatWakePhase.REQUESTED,request.phase)
        assertEquals(request,request.request(null,nav,origin))
        val waiting = request.confirmation(true)
        assertNull(waiting.finishGoal(nav,origin,true))
        val rising = waiting.observeAwake()
        assertNull(rising.finishGoal(nav,origin,true))
        assertEquals(target,rising.startExit().finishGoal(nav,origin,true))
    }
    @Test fun rejectedAndAutomaticWakeDoNotDuplicateActions() {
        val request = HabitatWakeSequence.resting().request(target,nav,origin)
        assertEquals(HabitatWakeSequence.resting(),request.confirmation(false))
        val rising = request.observeAwake()
        assertEquals(rising,rising.confirmation(false))
        assertNull(HabitatWakeSequence.resting().observeAwake().startExit().finishGoal(nav,origin,true))
    }
    @Test fun invalidTargetsAndOverlays() {
        val rising = HabitatWakeSequence.resting().request(target,nav,origin).observeAwake()
        assertEquals(rising,rising.request(HabitatCell(1,1),nav,origin))
        val exiting = rising.startExit()
        assertNull(exiting.finishGoal(nav,origin,false))
        assertNull(exiting.clearGoal().finishGoal(nav,origin,true))
    }
}
