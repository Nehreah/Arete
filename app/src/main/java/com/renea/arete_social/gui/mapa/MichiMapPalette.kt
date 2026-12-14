package com.renea.arete_social.gui.mapa

/** Índices del atlas exclusivamente visual; no se almacenan ni transmiten identidades nuevas. */
internal object MichiMapPalette {
    const val COUNT = 16
    const val TILE = 64
    const val FRAMES = 11

    fun preferred(seed: String): Int = (seed.hashCode() and Int.MAX_VALUE) % COUNT

    /** Conserva los colores de quienes siguen visibles. Resuelve colisiones solo en la capa visual. */
    fun assign(ids: Collection<String>, previous: Map<String, Int>): Map<String, Int> {
        val unique = ids.distinct().sorted()
        val result = linkedMapOf<String, Int>()
        val used = mutableSetOf<Int>()
        for (id in unique) {
            val old = previous[id]
            if (old != null && old in 0 until COUNT && used.add(old)) result[id] = old
        }
        for (id in unique) {
            if (id in result) continue
            val start = preferred(id)
            val free = (0 until COUNT).map { (start + it) % COUNT }.firstOrNull { it !in used }
            val color = free ?: start // Defensa para futuras ampliaciones del máximo visible.
            result[id] = color
            used.add(color)
        }
        return result
    }

    /** Solo dos direcciones: es el modelo de movimiento original del radar. */
    fun frame(walking: Boolean, east: Boolean, front: Boolean, seconds: Float, seed: String): Int {
        if (front) return 0
        val idle = if (east) 1 else 6
        if (!walking || !seconds.isFinite()) return idle
        val phase = (seed.hashCode() ushr 3) and 3
        val ticks = (seconds.coerceAtLeast(0f) * 8f).toInt()
        return idle + 1 + ((ticks % 4 + phase) % 4)
    }
}
