package com.renea.arete_social.feature.miausnake.ui.theme

/** Reloj visual independiente del consumo de insectos. */
internal object BugGlitchCycle {
    private val periods = longArrayOf(850, 1100, 620, 480, 1250, 940)
    private val flashes = longArrayOf(100, 150, 80, 90, 130, 180)
    fun frame(insect: Int, timeMs: Long): Int {
        val i = Math.floorMod(insect, periods.size)
        val period = periods[i]
        val phase = (Math.floorMod(timeMs, period) + i * 137L) % period
        return if (phase < flashes[i] * 3L) 1 + (phase / flashes[i]).toInt() else 0
    }
}
