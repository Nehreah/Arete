package com.renea.arete_social.gui.tamagotchi

fun main() {
    var count = 0
    fun verify(value: Boolean) { check(value); count++ }
    for (motion in listOf(false,true)) for (stationary in listOf(false,true))
        for (born in listOf(false,true)) for (healthy in listOf(false,true))
            for (intent in MichiVisualIntent.entries + listOf(null)) for (mood in MichiGestureMood.entries) {
                verify(MichiGesturePolicy.enabled(motion,stationary,born,healthy,intent,mood) ==
                    (motion && stationary && born && healthy && intent != null && intent != MichiVisualIntent.NEED && mood != MichiGestureMood.BLOCKED))
            }
    for (intent in MichiVisualIntent.entries) for (mood in MichiGestureMood.entries)
        for (north in listOf(false,true)) for (cycle in 0..31) {
            val pose = MichiGesturePolicy.pose(intent,mood,north,cycle)
            if (mood == MichiGestureMood.BLOCKED || intent == MichiVisualIntent.NEED) verify(pose == null)
            else if (mood == MichiGestureMood.TIRED || intent == MichiVisualIntent.TIRED)
                verify(pose == if (!north && mood != MichiGestureMood.HAPPY) MichiGesturePose.DROWSY else null)
            else if (intent == MichiVisualIntent.CURIOUS) verify(pose == MichiGesturePose.EAR)
            else if (intent in setOf(MichiVisualIntent.JOY,MichiVisualIntent.BORED)) verify(pose == if (north) MichiGesturePose.EAR else MichiGesturePose.TAIL)
            else verify(pose == if (north || cycle % 2 == 0) MichiGesturePose.EAR else MichiGesturePose.TAIL)
            verify(pose == null || MichiGesturePolicy.duration(pose) in 100L..800L)
            verify(MichiGesturePolicy.interval(intent) >= 2000)
        }
    println("$count comprobaciones JVM de política de gestos superadas")
}
