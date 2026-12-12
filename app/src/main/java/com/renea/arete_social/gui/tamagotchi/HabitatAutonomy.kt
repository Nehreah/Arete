package com.renea.arete_social.gui.tamagotchi

import kotlin.random.Random

/** Visual exploration only: no care, inventory, portals or repository calls. */
internal object HabitatAutonomy {
    fun idleDelay(random: Random): Long = random.nextLong(4500L, 10001L)

    fun destination(nav: HabitatNavigation, start: HabitatCell, excluded: Set<HabitatCell>,
                    interests: List<HabitatCell>, random: Random): HabitatCell? {
        val distances = nav.distances(start, 5)
        val candidates = (-4..4).flatMap { dx -> (-4..4).map { dy ->
            HabitatCell(start.x + dx, start.y + dy)
        } }.filter { it != start && it !in excluded && nav.walkable(it) }
            .filter { cell -> distances[cell]?.let { it in 2..5 } == true }
        val curious = candidates.filter { it in interests }
        return (if (curious.isNotEmpty() && random.nextInt(3) == 0) curious else candidates)
            .randomOrNull(random)
    }

    fun thought(hunger: Int, hydration: Int, energy: Int, happiness: Int,
                hygiene: Int, sick: Boolean): String? = when {
        sick -> "Necesito reparación"
        hydration <= 30 -> "Tengo sed"
        hunger <= 30 -> "Tengo hambre"
        energy <= 25 -> "Tengo sueño"
        hygiene <= 30 -> "Necesito analizarme"
        happiness <= 30 -> "Quiero jugar"
        else -> null
    }
}
