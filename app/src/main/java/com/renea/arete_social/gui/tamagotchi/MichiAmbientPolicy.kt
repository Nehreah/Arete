package com.renea.arete_social.gui.tamagotchi

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Visual only. Never changes care, clock simulation, XP or autonomous decisions. */
internal object MichiAmbientPolicy {
    const val TICK_MS = 120L
    const val TICK_LIMIT = 120_000
    fun darkness(minute: Int): Float {
        val m = Math.floorMod(minute, 1440)
        fun smooth(t: Float) = t * t * (3f - 2f * t)
        return when (m) {
            in 360..479 -> 1f - smooth((m - 360) / 120f)
            in 480..1019 -> 0f
            in 1020..1199 -> smooth((m - 1020) / 180f)
            else -> 1f
        }
    }
    fun target(minute: Int?, dynamic: Boolean, night: Boolean, sleeping: Boolean): Float =
        if (sleeping) 1f else if (dynamic && minute != null) darkness(minute) else if (night) 1f else 0f
    fun running(visible: Boolean, motion: Boolean, systemMotion: Boolean, batterySaver: Boolean) =
        visible && motion && systemMotion && !batterySaver
    fun nextTick(tick: Int) = (Math.floorMod(tick, TICK_LIMIT) + 1) % TICK_LIMIT
    fun frame(tick: Int, step: Long, frameMs: Int, count: Int, phase: Int): Int {
        if (count <= 1) return 0
        return Math.floorMod(Math.floorMod(tick, TICK_LIMIT).toLong() * step.coerceIn(1, 1000) / frameMs.coerceAtLeast(1) + phase, count.toLong()).toInt()
    }
    fun pulse(tick: Int, step: Long, periodMs: Int, phaseMs: Long): Float {
        if (periodMs <= 0) return 1f
        val phase = Math.floorMod(Math.floorMod(tick, TICK_LIMIT).toLong() * step.coerceIn(1, 1000) + phaseMs, periodMs.toLong()).toDouble() / periodMs
        return .85f + .15f * cos(phase * 2 * PI).toFloat()
    }
    data class Particle(val x: Float, val y: Float, val alpha: Float)
    fun particle(tick: Int, index: Int): Particle {
        val i = Math.floorMod(index, 6)
        val angle = (Math.floorMod(tick, 100) / 100.0 + i * .17) * 2 * PI
        return Particle(.18f + .64f * ((i * 37 % 7) / 6f) + .06f * sin(angle).toFloat(),
            .35f + .20f * cos(angle).toFloat(), .12f + .08f * sin(angle).toFloat())
    }
}
