package com.renea.arete_social.feature.miausnake.levels

/** Catálogo inmutable de mapas ordenados. */
class LevelCatalog(val levels: List<LevelSpec>) {
    fun byId(id: String?): LevelSpec? = if (id == null) null else levels.firstOrNull { it.id == id }
    fun pack(packNo: Int): List<LevelSpec> = levels.filter { it.pack == packNo }

    fun indexOf(id: String?): Int = if (id == null) -1 else levels.indexOfFirst { it.id == id }

    fun nextAfter(id: String?): LevelSpec? {
        val idx = indexOf(id)
        return if (idx in 0 until levels.lastIndex) levels[idx + 1] else null
    }

    fun previousBefore(id: String?): LevelSpec? {
        val idx = indexOf(id)
        return if (idx > 0) levels[idx - 1] else null
    }

    fun nextPending(book: ProgressBook, mode: GameMode): LevelSpec? = levels.firstOrNull { spec ->
        when (mode) {
            GameMode.META -> book.medal(spec) == Medal.NONE
            GameMode.INFINITE -> (book.get(spec, mode)?.bestScore ?: 0) <= 0
            GameMode.COMPETITIVE -> book.medal(spec, GameMode.COMPETITIVE) == Medal.NONE
        }
    }
}
