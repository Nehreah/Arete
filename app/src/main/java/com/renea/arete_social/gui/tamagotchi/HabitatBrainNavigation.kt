package com.renea.arete_social.gui.tamagotchi

import com.renea.arete_social.feature.tamagotchi.brain.MichiObject
import com.renea.arete_social.feature.tamagotchi.brain.MichiTarget

internal data class BrainProp(val id: String, val x: Int, val y: Int, val width: Int)

/** One bounded BFS, no autonomous portal or care activation. */
internal fun HabitatNavigation.brainTargets(start: HabitatCell, excluded: Set<HabitatCell>,
    props: List<BrainProp>): List<MichiTarget> {
    val distances = distances(start, 5).filterKeys { it !in excluded }
    val result = distances.filterValues { it in 2..5 }.map { (cell, d) -> MichiTarget(cell.x, cell.y, d) }.toMutableList()
    for (prop in props) {
        if (prop.width !in 1..2 || prop.id == "snake_tunnel") continue
        val kind = when (prop.id) {
            "bowl" -> MichiObject.BOWL
            "fountain" -> MichiObject.FOUNTAIN
            "bed" -> MichiObject.BED
            "terminal" -> MichiObject.TERMINAL
            "scratch" -> MichiObject.SCRATCH
            "medical_station" -> MichiObject.MEDICAL
            else -> MichiObject.OTHER
        }
        val contacts = listOf(HabitatCell(prop.x - 1, prop.y), HabitatCell(prop.x + prop.width, prop.y)) +
            (prop.x until prop.x + prop.width).flatMap { listOf(HabitatCell(it, prop.y - 1), HabitatCell(it, prop.y + 1)) }
        val nearest = contacts.filter { it in distances }.minByOrNull { distances.getValue(it) } ?: continue
        result.add(MichiTarget(nearest.x, nearest.y, distances.getValue(nearest), kind,
            nearest.x.coerceIn(prop.x, prop.x + prop.width - 1), prop.y))
    }
    return result
}
