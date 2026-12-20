package com.renea.arete_social.gui.tamagotchi

fun main() {
    var checks = 0
    fun verify(v: Boolean) { check(v) { "Failed after $checks checks" }; checks++ }
    val p = MichiAmbientPolicy
    for (minute in 0..1439) {
        val d = p.darkness(minute)
        verify(d in 0f..1f)
        verify(d == p.darkness(minute + 1440) && d == p.darkness(minute - 1440))
        verify(kotlin.math.abs(d - p.darkness(minute + 1)) <= .013f)
        for (dynamic in listOf(false,true)) for (night in listOf(false,true)) for (sleep in listOf(false,true)) {
            val expected = if (sleep) 1f else if (dynamic) d else if (night) 1f else 0f
            verify(p.target(minute, dynamic, night, sleep) == expected)
        }
    }
    verify(p.darkness(360) == 1f); verify(p.darkness(480) == 0f)
    verify(p.darkness(1020) == 0f); verify(p.darkness(1200) == 1f)
    verify(p.darkness(420) == .5f); verify(p.darkness(1110) == .5f)
    verify(p.target(null,true,true,false) == 1f); verify(p.target(null,true,false,false) == 0f)
    for (minute in 360..479) verify(p.darkness(minute) >= p.darkness(minute+1))
    for (minute in 1020..1199) verify(p.darkness(minute) <= p.darkness(minute+1))
    for (visible in listOf(false,true)) for (motion in listOf(false,true)) for (system in listOf(false,true)) for (saver in listOf(false,true))
        verify(p.running(visible,motion,system,saver) == (visible && motion && system && !saver))
    for (tick in 0 until p.TICK_LIMIT) {
        verify(p.nextTick(tick) == (tick+1)%p.TICK_LIMIT)
        for (frames in listOf(1,4,6)) verify(p.frame(tick,p.TICK_MS,240,frames,13) in 0 until frames)
        verify(p.pulse(tick,p.TICK_MS,1800,131) in .69999f..1.00001f)
        for (index in 0..5) {
            val m = p.particle(tick,index)
            verify(m.x in 0f..1f && m.y in 0f..1f && m.alpha in 0f..0.21f)
        }
    }
    verify(p.frame(0,120,240,4,0)==0); verify(p.frame(2,120,240,4,0)==1)
    verify(p.frame(8,120,240,4,0)==0); verify(p.pulse(3,120,0,0)==1f)
    verify(p.particle(0,2)==p.particle(100,2))
    println("Fase 14: $checks comprobaciones de política ambiental superadas")
}
