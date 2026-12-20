package com.renea.arete_social.feature.miausnake.ui

import androidx.compose.ui.geometry.Rect
import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.core.Edge
import com.renea.arete_social.feature.miausnake.core.EdgeMode
import com.renea.arete_social.feature.miausnake.core.GameSession
import com.renea.arete_social.feature.miausnake.core.Side
import com.renea.arete_social.feature.miausnake.core.TestLevels
import com.renea.arete_social.feature.miausnake.core.bot.BfsBot
import com.renea.arete_social.feature.miausnake.core.step
import com.renea.arete_social.feature.miausnake.levels.PlaytestLevels
import com.renea.arete_social.feature.miausnake.levels.PlaytestMap
import com.renea.arete_social.feature.miausnake.ui.render.BodyShape
import com.renea.arete_social.feature.miausnake.ui.render.RenderModel
import com.renea.arete_social.feature.miausnake.ui.render.TunnelMark
import com.renea.arete_social.feature.miausnake.ui.render.WallEdges
import com.renea.arete_social.feature.miausnake.ui.render.bodyShape
import com.renea.arete_social.feature.miausnake.ui.render.dirTo
import com.renea.arete_social.feature.miausnake.ui.render.pixelAdjacent
import com.renea.arete_social.feature.miausnake.ui.render.pixelEndRect
import com.renea.arete_social.feature.miausnake.ui.render.pixelEntryStrip
import com.renea.arete_social.feature.miausnake.ui.render.pixelHeadCornerClip
import com.renea.arete_social.feature.miausnake.ui.render.pixelTailCornerWidth
import com.renea.arete_social.feature.miausnake.ui.spike.CellSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderModelTest {
    private val lv = TestLevels.open(cols = 6, rows = 5)

    @Test fun `dirTo entre vecinos normales`() {
        assertEquals(Direction.RIGHT, dirTo(lv, Cell(2, 2), Cell(3, 2)))
        assertEquals(Direction.LEFT, dirTo(lv, Cell(2, 2), Cell(1, 2)))
        assertEquals(Direction.UP, dirTo(lv, Cell(2, 2), Cell(2, 1)))
        assertEquals(Direction.DOWN, dirTo(lv, Cell(2, 2), Cell(2, 3)))
    }

    @Test fun `dirTo resuelve el salto por el borde`() {
        assertEquals(Direction.LEFT, dirTo(lv, Cell(0, 2), Cell(5, 2)))
        assertEquals(Direction.RIGHT, dirTo(lv, Cell(5, 2), Cell(0, 2)))
        assertEquals(Direction.UP, dirTo(lv, Cell(3, 0), Cell(3, 4)))
        assertEquals(Direction.DOWN, dirTo(lv, Cell(3, 4), Cell(3, 0)))
    }

    @Test fun `bodyShape es simetrico y cubre las seis piezas`() {
        val u = Direction.UP; val d = Direction.DOWN; val l = Direction.LEFT; val r = Direction.RIGHT
        assertEquals(BodyShape.HORIZONTAL, bodyShape(l, r))
        assertEquals(BodyShape.HORIZONTAL, bodyShape(r, l))
        assertEquals(BodyShape.VERTICAL, bodyShape(u, d))
        assertEquals(BodyShape.VERTICAL, bodyShape(d, u))
        assertEquals(BodyShape.CORNER_NE, bodyShape(u, r))
        assertEquals(BodyShape.CORNER_NE, bodyShape(r, u))
        assertEquals(BodyShape.CORNER_NW, bodyShape(u, l))
        assertEquals(BodyShape.CORNER_SE, bodyShape(d, r))
        assertEquals(BodyShape.CORNER_SW, bodyShape(l, d))
    }

    @Test fun `la cabeza pixel avanza en todos los giros sin cubrir el lado de entrada`() {
        val neck = Rect(32f, 32f, 48f, 48f)
        for (dir in Direction.entries) {
            val target = neck.translate(dir.dx * neck.width, dir.dy * neck.height)
            for (quarter in 0..4) {
                val head = pixelEndRect(target, dir, quarter / 4f)
                val clip = pixelHeadCornerClip(head, neck, dir)
                assertEquals(neck.center.x + dir.dx * quarter * 4f, head.center.x, 0f)
                assertEquals(neck.center.y + dir.dy * quarter * 4f, head.center.y, 0f)
                assertTrue(head.center.x in clip.left..clip.right && head.center.y in clip.top..clip.bottom)
                val extent = if (dir.dx != 0) clip.width else clip.height
                assertEquals(minOf(16f, 8f + quarter * 4f), extent, 0f)
            }
        }
    }

    @Test fun `la cabeza en una curva con wrap conserva el mismo recorte en ambos lados`() {
        val dir = Direction.RIGHT
        assertTrue(pixelAdjacent(Cell(5, 2), Cell(0, 2), dir, lv.cols, lv.rows))
        val target = Rect(0f, 32f, 16f, 48f)
        val width = lv.cols * target.width
        val actualNeck = target.translate(width - target.width, 0f)
        val head = pixelEndRect(target, dir, 0.25f)
        val clip = pixelHeadCornerClip(head, actualNeck.translate(-width, 0f), dir)
        assertEquals(Rect(-8f, 32f, 4f, 48f), clip)
        assertEquals(pixelHeadCornerClip(head.translate(width, 0f), actualNeck, dir), clip.translate(width, 0f))
    }

    @Test fun `la curva de la cola cede espacio a la cola final sin superponer las piezas`() {
        val cell = Rect(32f, 32f, 64f, 64f)
        for (arrival in Direction.entries) {
            for ((remaining, width) in listOf(32f to 32f, 16f to 32f, 8f to 16f, 2f to 4f, 1f to 0f, 0f to 0f)) {
                val cornerWidth = pixelTailCornerWidth(cell.width, remaining)
                assertEquals(width, cornerWidth, 0f)
                val corner = pixelEntryStrip(cell, arrival, cornerWidth)
                val settled = pixelEntryStrip(cell, arrival.opposite, cell.width - cornerWidth)
                assertEquals(cell.width * cell.height, corner.width * corner.height + settled.width * settled.height, 0f)
                when (arrival) {
                    Direction.RIGHT -> assertEquals(corner.right, settled.left, 0f)
                    Direction.LEFT -> assertEquals(corner.left, settled.right, 0f)
                    Direction.DOWN -> assertEquals(corner.bottom, settled.top, 0f)
                    Direction.UP -> assertEquals(corner.top, settled.bottom, 0f)
                }
            }
        }
    }

    @Test fun `los bordes de pared solo miran al suelo del tablero`() {
        val level = TestLevels.open(cols = 5, rows = 5, walls = setOf(Cell(0, 0), Cell(1, 0), Cell(2, 2)), spawn = Cell(4, 4))
        val byCell = RenderModel(level).walls.associateBy { it.cell }
        // (0,0): arriba y a la izquierda es el exterior; a la derecha hay pared; abajo, suelo.
        assertEquals(WallEdges(top = false, bottom = true, left = false, right = false), byCell.getValue(Cell(0, 0)).edges)
        assertEquals(WallEdges(top = false, bottom = true, left = false, right = true), byCell.getValue(Cell(1, 0)).edges)
        assertEquals(WallEdges(top = true, bottom = true, left = true, right = true), byCell.getValue(Cell(2, 2)).edges)
    }

    @Test fun `un mapa WRAP no dibuja marcas de tunel`() {
        assertTrue(RenderModel(PlaytestLevels.create(PlaytestMap.WRAP, CellSpec.PX16)).tunnels.isEmpty())
    }

    @Test fun `el tunel del jardin marca ambos extremos con la direccion de salida`() {
        val m = RenderModel(PlaytestLevels.create(PlaytestMap.SOLID, CellSpec.PX16))
        assertEquals(
            setOf(
                TunnelMark(Cell(9, 0), Direction.UP), TunnelMark(Cell(10, 0), Direction.UP),
                TunnelMark(Cell(9, 27), Direction.DOWN), TunnelMark(Cell(10, 27), Direction.DOWN)
            ),
            m.tunnels.toSet()
        )
        assertTrue(m.isSolid)
    }

    @Test fun `un lado en wrapSides marca todo el lado y su opuesto`() {
        val level = TestLevels.open(cols = 6, rows = 5, edgeRules = Edge(EdgeMode.SOLID, wrapSides = setOf(Side.LEFT)))
        val t = RenderModel(level).tunnels
        assertEquals(10, t.size)
        assertEquals(5, t.count { it.dir == Direction.LEFT && it.cell.x == 0 })
        assertEquals(5, t.count { it.dir == Direction.RIGHT && it.cell.x == 5 })
    }

    /** Invariante que el renderer necesita: segmentos consecutivos son vecinos (también por borde y túnel). */
    @Test fun `dirTo concuerda con step en partidas reales de ambos mapas y rejillas`() {
        for (spec in CellSpec.entries) for (map in PlaytestMap.entries) for (seed in 1L..3L) {
            val level = PlaytestLevels.create(map, spec)
            val session = GameSession(level, seed)
            var guard = 0
            while (!session.state.isFinished && guard++ < 700) {
                val d = BfsBot.nextDirection(session.state, level)
                if (d != session.state.direction) session.turn(d)
                session.tick()
                val snake = session.state.snake
                for (i in 0 until snake.lastIndex) {
                    val dir = dirTo(level, snake[i + 1], snake[i])
                    assertEquals("${level.id} seed=$seed tick=${session.state.tick} seg=$i", snake[i], step(snake[i + 1], dir, level))
                }
            }
        }
    }
}
