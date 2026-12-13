package com.renea.arete_social.gui.tamagotchi

/** Presentación visual: el nacimiento sigue siendo responsabilidad del dominio. */
internal object MichiHatchMotion {
    const val frameMillis = 160L
    const val frameCount = 7
    const val durationMillis = frameMillis * frameCount

    fun shouldStart(previousStage: Int?, currentStage: Int?, wasVisible: Boolean,
                    visible: Boolean, ownHealthyCat: Boolean): Boolean =
        ownHealthyCat && wasVisible && visible && previousStage == 0 && currentStage == 1

    fun frameAt(elapsedMillis: Long): Int =
        (elapsedMillis.coerceIn(0L, durationMillis - 1) / frameMillis).toInt()

    fun shouldShow(pending: Boolean, frame: Int, visible: Boolean, ownHealthyBaby: Boolean): Boolean =
        visible && ownHealthyBaby && (pending || frame in 0 until frameCount)
}
