package com.renea.arete_social.gui.tamagotchi

fun main() {
    var checks = 0
    fun verify(condition: Boolean) { check(condition); checks++ }
    val stages = listOf(null,-1,0,1,2,3,4,5)
    for (prev in stages) for (cur in stages) for (was in listOf(false,true))
        for (visible in listOf(false,true)) for (healthy in listOf(false,true)) {
            val expected = prev == 0 && cur == 1 && was && visible && healthy
            verify(MichiHatchMotion.shouldStart(prev,cur,was,visible,healthy) == expected)
        }
    for (pending in listOf(false,true)) for (frame in -2..9)
        for (visible in listOf(false,true)) for (baby in listOf(false,true))
            verify(MichiHatchMotion.shouldShow(pending,frame,visible,baby) ==
                (visible && baby && (pending || frame in 0..6)))
    for (t in -200L..1600L) {
        val expected = when { t < 0 -> 0; t >= 1120 -> 6; else -> (t / 160).toInt() }
        verify(MichiHatchMotion.frameAt(t) == expected)
    }
    verify(MichiHatchMotion.frameAt(Long.MIN_VALUE) == 0)
    verify(MichiHatchMotion.frameAt(Long.MAX_VALUE) == 6)
    verify(MichiHatchMotion.durationMillis == 1120L)
    println("$checks comprobaciones de política de eclosión superadas")
}
