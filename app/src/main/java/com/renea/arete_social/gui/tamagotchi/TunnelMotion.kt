package com.renea.arete_social.gui.tamagotchi

/** Reversible visual-only transition. No gameplay or repository effects. */
internal data class TunnelMotion(val travel: Float, val length: Float, val width: Float, val alpha: Float) {
    companion object {
        const val ENTRY_MS = 1100
        const val EXIT_MS = 900
        fun at(progress: Float): TunnelMotion {
            val p = progress.coerceIn(0f, 1f)
            val stretch = (1f - kotlin.math.abs(p * 2f - 1f))
            return TunnelMotion(p, 1f + .65f * stretch, 1f - .28f * stretch,
                (1f - (p - .48f).coerceAtLeast(0f) / .52f).coerceIn(0f, 1f))
        }
    }
}
