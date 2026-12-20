package com.renea.arete_social.feature.miausnake.levels

import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.core.Edge
import com.renea.arete_social.feature.miausnake.core.EdgeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LevelCatalogTest {
    private fun spec(no: Int): LevelSpec = LevelSpec(
        id = "maze_%02d".format(no),
        name = "Mapa $no",
        pack = ((no - 1) / 5) + 1,
        levelVersion = 1,
        cols = 13,
        rows = 18,
        tileSize = 24,
        edge = Edge(EdgeMode.WRAP),
        spawn = Cell(6, 9),
        spawnDir = Direction.RIGHT,
        seed = no.toLong(),
        goalBites = 5,
        parMs = 15_000L,
        startMs = 200,
        minMs = 100,
        tau = 10,
        growth = 1,
        difficulty = 1,
        walls = emptySet()
    )

    private val catalog = LevelCatalog((1..5).map(::spec))

    @Test fun `navega al nivel siguiente y anterior respetando los extremos`() {
        assertNull(catalog.previousBefore("maze_01"))
        assertEquals("maze_02", catalog.nextAfter("maze_01")?.id)
        assertEquals("maze_01", catalog.previousBefore("maze_02")?.id)
        assertEquals("maze_05", catalog.nextAfter("maze_04")?.id)
        assertNull(catalog.nextAfter("maze_05"))
        assertNull(catalog.nextAfter("desconocido"))
    }

    @Test fun `nextPending devuelve el primer mapa sin completar en cada modo`() {
        var book = ProgressBook.EMPTY
        assertEquals("maze_01", catalog.nextPending(book, GameMode.META)?.id)
        assertEquals("maze_01", catalog.nextPending(book, GameMode.INFINITE)?.id)

        book = book.record(catalog.levels[0], GameMode.META, score = 50, won = true, elapsedMs = 10_000L).first
        assertEquals("maze_02", catalog.nextPending(book, GameMode.META)?.id)
        assertEquals("maze_01", catalog.nextPending(book, GameMode.INFINITE)?.id)

        book = book.record(catalog.levels[0], GameMode.INFINITE, score = 30, won = false, elapsedMs = 5_000L).first
        assertEquals("maze_02", catalog.nextPending(book, GameMode.INFINITE)?.id)
    }
}
