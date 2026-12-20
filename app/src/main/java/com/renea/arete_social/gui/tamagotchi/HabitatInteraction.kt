package com.renea.arete_social.gui.tamagotchi

/** Secuencia de entrada, bucle de contacto y salida. Sin efectos sobre el repositorio. */
internal data class HabitatInteractionTimeline(val frameMs: Long, val cycles: Int) {
    init { require(frameMs > 0 && cycles > 0) }
    val frames: List<Int> = listOf(0, 1) + List(cycles) { listOf(2, 3, 4, 5) }.flatten() + listOf(6, 7)
    val durationMs: Long get() = frames.size * frameMs

    /** Tres niveles de consumo, más el recipiente vacío al finalizar. */
    fun foodLevel(index: Int): Int {
        val eaten = (index - 2).coerceIn(0, cycles * 4) / 4
        return (eaten * 3 / cycles).coerceIn(0, 3)
    }

    companion object {
        // Secuencias temporizadas con confirmación al finalizar.
        fun forProp(id: String): HabitatInteractionTimeline? = when (id) {
            "terminal" -> HabitatInteractionTimeline(160, 10) // 7.04 s
            "medical_station" -> HabitatInteractionTimeline(160, 9) // 6.40 s
            "fountain" -> HabitatInteractionTimeline(160, 8) // 5.76 s
            "scratch" -> HabitatInteractionTimeline(160, 11) // 7.68 s
            "bowl" -> HabitatInteractionTimeline(160, 9) // 6.40 s
            "sun_food" -> HabitatInteractionTimeline(160, 11) // 7.68 s
            else -> null
        }
    }
}

/** Selecciona el contacto alcanzable más cercano; no atraviesa mobiliario. */
internal fun HabitatNavigation.approach(start: HabitatCell, x: Int, y: Int, width: Int,
                                        preferVertical: Boolean): List<HabitatCell>? {
    require(width > 0)
    val candidates = listOf(HabitatCell(x-1, y), HabitatCell(x+width, y)) +
        (x until x+width).flatMap { cx -> listOf(HabitatCell(cx, y+1), HabitatCell(cx, y-1)) }
    fun nearest(cells: List<HabitatCell>) = cells.map { route(start, it) }
        .filter { it.isNotEmpty() }.minByOrNull { it.size }
    return if (preferVertical) nearest(candidates.filter { it.y != y }) ?: nearest(candidates)
        else nearest(candidates)
}

/** El teclado está delante del PC: contacto por el sur, mirando al norte. */
internal fun HabitatNavigation.approachTerminal(start: HabitatCell, x: Int, y: Int, width: Int): List<HabitatCell>? {
    require(width > 0)
    return (x until x + width).map { route(start, HabitatCell(it, y + 1)) }
        .filter { it.isNotEmpty() }.minByOrNull { it.size }
}

/** Reacción visual del rascador; independiente de la recompensa. */
internal data class ScratchContact(val pressure: Float, val sway: Float, val fibers: Int) {
    companion object {
        fun at(frame: Int): ScratchContact = when (frame) {
            1, 6 -> ScratchContact(.5f, 0f, 0)
            2 -> ScratchContact(1f, -.65f, 3)
            3 -> ScratchContact(.85f, .35f, 1)
            4 -> ScratchContact(1f, .65f, 3)
            5 -> ScratchContact(.85f, -.35f, 1)
            else -> ScratchContact(0f, 0f, 0)
        }
    }
}

/** Anclaje de descanso: acceso por el frente y desplazamiento visual dentro del cojín. */
internal fun HabitatNavigation.approachBed(start: HabitatCell, x: Int, y: Int, width: Int) =
    approachTerminal(start, x, y, width)

internal object BedMotion {
    const val ENTRY_MS = 650
    const val EXIT_MS = 650
    const val WAKE_POSE_MS = 480L
    const val CUSHION_Y = .48f
    const val FRONT_FRACTION = .78f
    fun anchor(start: Float, end: Float, progress: Float): Float = start + (end - start) * progress.coerceIn(0f, 1f)
}

/** Fases del escaneo, sin alterar el estado de salud. */
internal object MedicalScan {
    fun platformWeight(frame: Int): Float = when (frame) {
        0, 7 -> 0f
        1, 6 -> .5f
        else -> 1f
    }
    fun beamPosition(progress: Float): Float = progress.coerceIn(0f, 1f)
    fun active(frame: Int): Boolean = frame in 2..5
}
