package com.renea.arete_social.gui.tamagotchi

import kotlin.math.PI
import kotlin.math.floor

/** Política exclusivamente visual; no decide edades, nacimiento ni evolución. */
internal object MichiEvolutionMotion {
    const val durationMillis = 720
    data class Sample(val outgoing: Boolean, val alpha: Float)

    // Solo un cambio de etapa consecutivo observado en la misma instancia tranquila.
    fun canAnimate(previous: Int, current: Int, stable: Boolean): Boolean =
        stable && previous in 0..3 && current == previous + 1

    // Evitar dibujar simultáneamente dos caras o dos siluetas. Sin escalado.
    fun sample(progress: Float): Sample {
        val t = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 1f
        return if (t < .5f) Sample(true, 1f - .72f * (t * 2f))
        else Sample(false, .28f + .72f * ((t - .5f) * 2f))
    }

    // PetView usa un ciclo de 2π en 3400 ms. El ping-pong vuelve a 0 sin salto 3→0.
    fun incubationFrame(phase: Float): Int {
        if (!phase.isFinite()) return 0
        val cycle = 2.0 * PI
        val normalized = ((phase.toDouble() % cycle) + cycle) % cycle / cycle
        return intArrayOf(0, 1, 2, 3, 2, 1)[floor(normalized * 6).toInt().coerceIn(0, 5)]
    }
}
