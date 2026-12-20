package com.renea.arete_social.gui.tamagotchi

/** Presentation only: no effect on stats, decisions, care or rewards. */
enum class MichiVisualIntent { CALM, CURIOUS, JOY, BORED, TIRED, NEED }
enum class MichiGesturePose { EAR, TAIL, DROWSY }
internal enum class MichiGestureMood { NEUTRAL, HAPPY, TIRED, BLOCKED }
internal object MichiGesturePolicy {
    fun pose(intent: MichiVisualIntent, mood: MichiGestureMood, north: Boolean, cycle: Int): MichiGesturePose? {
        if (mood == MichiGestureMood.BLOCKED || intent == MichiVisualIntent.NEED) return null
        if (mood == MichiGestureMood.TIRED || intent == MichiVisualIntent.TIRED) {
            return if (!north && mood != MichiGestureMood.HAPPY) MichiGesturePose.DROWSY else null
        }
        return when (intent) {
            MichiVisualIntent.CURIOUS -> MichiGesturePose.EAR
            MichiVisualIntent.JOY, MichiVisualIntent.BORED -> if (north) MichiGesturePose.EAR else MichiGesturePose.TAIL
            else -> if (north || cycle % 2 == 0) MichiGesturePose.EAR else MichiGesturePose.TAIL
        }
    }
    fun interval(intent: MichiVisualIntent): Long = when (intent) {
        MichiVisualIntent.CURIOUS -> 2200L
        MichiVisualIntent.JOY, MichiVisualIntent.BORED -> 3800L
        MichiVisualIntent.TIRED -> 4800L
        else -> 6500L
    }
    fun duration(pose: MichiGesturePose): Long = when (pose) {
        MichiGesturePose.EAR -> 180L
        MichiGesturePose.TAIL -> 320L
        MichiGesturePose.DROWSY -> 650L
    }
    fun enabled(visibleMotion: Boolean, stationary: Boolean, bornCat: Boolean, healthy: Boolean, intent: MichiVisualIntent?, mood: MichiGestureMood) =
        visibleMotion && stationary && bornCat && healthy && intent != null && intent != MichiVisualIntent.NEED && mood != MichiGestureMood.BLOCKED
}
