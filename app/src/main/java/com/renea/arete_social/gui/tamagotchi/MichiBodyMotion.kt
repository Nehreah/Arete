package com.renea.arete_social.gui.tamagotchi

/** Solo presentación: no altera casillas, tiempos, confirmaciones ni recursos. */
internal object MichiBodyMotion {
    enum class Direction { NORTH, EAST, SOUTH }
    data class BedPose(val direction: Direction, val walkFrame: Int?)

    /** Subir mirando al norte, girar de perfil cerca del cojín y acomodarse de frente. */
    fun bedPose(progress: Float, returning: Boolean): BedPose {
        val p = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
        if (returning) return BedPose(Direction.SOUTH,
            if (p > 0f && p < 1f) ((1f - p) * 8).toInt() % 4 else null)
        return when {
            p <= 0f -> BedPose(Direction.NORTH, null)
            p < .82f -> BedPose(Direction.NORTH, (p * 10).toInt() % 4)
            p < .94f -> BedPose(Direction.EAST, null)
            else -> BedPose(Direction.SOUTH, null)
        }
    }

    /** 0/7 reposo, 1 aproximación, 2..5 contacto, 6 retirada. */
    fun chewPose(frame: Int, front: Boolean): Int = when (frame.coerceIn(0, 7)) {
        1 -> 1
        2, 4 -> 2
        3, 5 -> 3
        6 -> if (front) 4 else 1
        else -> 0
    }
}
