package com.renea.arete_social.gui.tamagotchi

/** Transición digital reversible sin deformar el dibujo ni superponer dos cabezas. */
internal data class TunnelSpritePose(val segmented: Boolean, val opacity: Float, val tileFraction: Float) {
    companion object {
        fun at(progress: Float): TunnelSpritePose {
            val p = progress.coerceIn(0f, 1f)
            if (p >= 1f) return TunnelSpritePose(true, 0f, .215f)
            // Mantener la silueta original hasta el cambio de forma; una breve disolución
            // separa ambas figuras. Las tres piezas tienen el mismo tamaño y no se estiran.
            if (p < .32f) return TunnelSpritePose(false, (1f - (p - .20f).coerceAtLeast(0f) / .12f).coerceIn(0f, 1f), .16f)
            val reveal = ((p - .32f) / .12f).coerceIn(0f, 1f)
            val vanish = (1f - (p - .66f).coerceAtLeast(0f) / .34f).coerceIn(0f, 1f)
            return TunnelSpritePose(true, reveal * vanish, .16f + .055f * ((p - .32f) / .34f).coerceIn(0f, 1f))
        }
    }
}
