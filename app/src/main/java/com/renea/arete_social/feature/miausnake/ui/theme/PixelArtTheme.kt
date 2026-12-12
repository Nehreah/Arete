package com.renea.arete_social.feature.miausnake.ui.theme

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.renea.arete_social.R
import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.ui.render.BodyShape
import com.renea.arete_social.feature.miausnake.ui.render.Mood
import kotlin.math.roundToInt

/** Tema visual; no modifica la simulación. Recursos decodificados una vez por instancia. */
class PixelArtTheme(context: Context, override val palette: GamePalette = GamePalette.Olive) : GameTheme {
    private val fallback = ProgrammaticTheme(palette)
    private val resources = context.resources
    private fun load(id: Int): ImageBitmap? = BitmapFactory.decodeResource(resources, id,
        BitmapFactory.Options().apply { inScaled = false })?.asImageBitmap()
    private val heads = mapOf(
        Direction.UP to load(R.drawable.miau_pixel_head_n),
        Direction.RIGHT to load(R.drawable.miau_pixel_head_e),
        Direction.DOWN to load(R.drawable.miau_pixel_head_s),
        Direction.LEFT to load(R.drawable.miau_pixel_head_w)
    )
    private val eatingHeads = mapOf(
        Direction.UP to heads[Direction.UP],
        Direction.RIGHT to load(R.drawable.miau_pixel_head_e_eating),
        Direction.DOWN to load(R.drawable.miau_pixel_head_s_eating),
        Direction.LEFT to load(R.drawable.miau_pixel_head_w_eating)
    )
    private val deadHeads = mapOf(
        Direction.UP to heads[Direction.UP],
        Direction.RIGHT to load(R.drawable.miau_pixel_head_e_dead),
        Direction.DOWN to load(R.drawable.miau_pixel_head_s_dead),
        Direction.LEFT to load(R.drawable.miau_pixel_head_w_dead)
    )
    private val tails = mapOf(
        Direction.UP to load(R.drawable.miau_pixel_tail_s),
        Direction.RIGHT to load(R.drawable.miau_pixel_tail_w),
        Direction.DOWN to load(R.drawable.miau_pixel_tail_n),
        Direction.LEFT to load(R.drawable.miau_pixel_tail_e)
    )
    private val bodies = mapOf(
        BodyShape.HORIZONTAL to load(R.drawable.miau_pixel_body_ew),
        BodyShape.VERTICAL to load(R.drawable.miau_pixel_body_ns),
        BodyShape.CORNER_NE to load(R.drawable.miau_pixel_body_ne),
        BodyShape.CORNER_NW to load(R.drawable.miau_pixel_body_nw),
        BodyShape.CORNER_SE to load(R.drawable.miau_pixel_body_se),
        BodyShape.CORNER_SW to load(R.drawable.miau_pixel_body_ws)
    )
    private val wallTiles = listOf(
        load(R.drawable.miau_pixel_wall_0),
        load(R.drawable.miau_pixel_wall_1),
        load(R.drawable.miau_pixel_wall_2),
        load(R.drawable.miau_pixel_wall_3),
        load(R.drawable.miau_pixel_wall_4),
        load(R.drawable.miau_pixel_wall_5),
        load(R.drawable.miau_pixel_wall_6),
        load(R.drawable.miau_pixel_wall_7),
        load(R.drawable.miau_pixel_wall_8),
        load(R.drawable.miau_pixel_wall_9),
        load(R.drawable.miau_pixel_wall_10),
        load(R.drawable.miau_pixel_wall_11),
        load(R.drawable.miau_pixel_wall_12),
        load(R.drawable.miau_pixel_wall_13),
        load(R.drawable.miau_pixel_wall_14),
        load(R.drawable.miau_pixel_wall_15)
    )
    private val tunnelTiles = mapOf(
        Direction.UP to load(R.drawable.miau_pixel_tunnel_n),
        Direction.RIGHT to load(R.drawable.miau_pixel_tunnel_e),
        Direction.DOWN to load(R.drawable.miau_pixel_tunnel_s),
        Direction.LEFT to load(R.drawable.miau_pixel_tunnel_w)
    )
    private val ground = load(R.drawable.miau_pixel_floor)
    private val insects = listOf(
        listOf(load(R.drawable.miau_pixel_bug_ant), load(R.drawable.miau_pixel_bug_ant_pulse0), load(R.drawable.miau_pixel_bug_ant_glitch), load(R.drawable.miau_pixel_bug_ant_pulse1)),
        listOf(load(R.drawable.miau_pixel_bug_beetle), load(R.drawable.miau_pixel_bug_beetle_pulse0), load(R.drawable.miau_pixel_bug_beetle_glitch), load(R.drawable.miau_pixel_bug_beetle_pulse1)),
        listOf(load(R.drawable.miau_pixel_bug_dragonfly), load(R.drawable.miau_pixel_bug_dragonfly_pulse0), load(R.drawable.miau_pixel_bug_dragonfly_glitch), load(R.drawable.miau_pixel_bug_dragonfly_pulse1)),
        listOf(load(R.drawable.miau_pixel_bug_fly), load(R.drawable.miau_pixel_bug_fly_pulse0), load(R.drawable.miau_pixel_bug_fly_glitch), load(R.drawable.miau_pixel_bug_fly_pulse1)),
        listOf(load(R.drawable.miau_pixel_bug_ladybug), load(R.drawable.miau_pixel_bug_ladybug_pulse0), load(R.drawable.miau_pixel_bug_ladybug_glitch), load(R.drawable.miau_pixel_bug_ladybug_pulse1)),
        listOf(load(R.drawable.miau_pixel_bug_moth), load(R.drawable.miau_pixel_bug_moth_pulse0), load(R.drawable.miau_pixel_bug_moth_glitch), load(R.drawable.miau_pixel_bug_moth_pulse1))
    )
    private val effects = listOf(load(R.drawable.miau_pixel_fx_0), load(R.drawable.miau_pixel_fx_1), load(R.drawable.miau_pixel_fx_2), load(R.drawable.miau_pixel_fx_3))
    private val periods = longArrayOf(850, 1100, 620, 480, 1250, 940)
    private val flashes = longArrayOf(100, 150, 80, 90, 130, 180)
    private var lastFood: com.renea.arete_social.feature.miausnake.core.Cell? = null
    private var lastCount = -1
    private var lastTime = -1L
    private var effectCell: com.renea.arete_social.feature.miausnake.core.Cell? = null
    private var effectStart = 0L

    private var collectionSession: Any? = null

    fun beginCollectionSession(session: Any) {
        if (collectionSession !== session) {
            resetCollection()
            collectionSession = session
        }
    }

    fun resetCollection() {
        lastFood = null; lastCount = -1; lastTime = -1L; effectCell = null
    }

    fun DrawScope.animatedFood(layout: com.renea.arete_social.feature.miausnake.ui.render.BoardLayout,
        foodCell: com.renea.arete_social.feature.miausnake.core.Cell, count: Int, timeMs: Long) {
        if (timeMs < lastTime || count < lastCount) resetCollection()
        if (lastCount >= 0 && count > lastCount) {
            // Un snapshot remoto puede saltar varias recolecciones. No inventar posiciones.
            effectCell = if (count == lastCount + 1) lastFood else null
            effectStart = timeMs
        }
        lastCount = count; lastFood = foodCell; lastTime = timeMs
        val i = Math.floorMod(count, insects.size)
        val frames = insects[i]
        val phase = Math.floorMod(timeMs + i * 137L, periods[i])
        val burst = flashes[i] * 3L
        val frame = if (phase < burst) 1 + (phase / flashes[i]).toInt() else 0
        val rect = layout.cellRect(foodCell)
        if (!sprite(frames[frame] ?: frames[0], rect)) with(fallback) { food(rect) }
    }
    fun DrawScope.collectionEffect(layout: com.renea.arete_social.feature.miausnake.ui.render.BoardLayout, timeMs: Long) {
        val c = effectCell ?: return
        val age = timeMs - effectStart
        if (age !in 0L..319L) { effectCell = null; return }
        sprite(effects[(age / 80L).toInt()], layout.cellRect(c))
    }

    // Comparte los bitmaps del jugador; no comparte un segundo reloj de comida.
    fun rivalVariant(passThrough: Boolean): GameTheme {
        val source = this
        val tint = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
            0.35f, 0.15f, 0.15f, 0f, 0f,
            0.45f, 0.85f, 0.35f, 0f, 0f,
            0.15f, 0.35f, 0.75f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )))
        val opacity = if (passThrough) 0.78f else 1f
        return object : GameTheme by source {
            override val snakeOpacity: Float = opacity
            override fun DrawScope.head(cell: Rect, dir: Direction, mood: Mood) {
                val image = when (mood) {
                    Mood.NORMAL -> heads[dir]
                    Mood.EATING -> eatingHeads[dir]
                    Mood.DEAD -> deadHeads[dir]
                }
                if (!sprite(image ?: heads[dir], cell, tint)) with(source) { head(cell, dir, mood) }
            }
            override fun DrawScope.body(cell: Rect, shape: BodyShape) {
                if (!sprite(bodies[shape], cell, tint)) with(source) { body(cell, shape) }
            }
            override fun DrawScope.tail(cell: Rect, towardNeck: Direction) {
                if (!sprite(tails[towardNeck], cell, tint)) with(source) { tail(cell, towardNeck) }
            }
        }
    }

    private fun DrawScope.sprite(image: ImageBitmap?, rect: Rect, tint: ColorFilter? = null, opacity: Float = 1f): Boolean {
        if (image == null) return false
        val x = rect.left.roundToInt()
        val y = rect.top.roundToInt()
        val w = rect.right.roundToInt() - x
        val h = rect.bottom.roundToInt() - y
        if (w <= 0 || h <= 0) return false
        drawImage(image, dstOffset = IntOffset(x, y), dstSize = IntSize(w, h), filterQuality = FilterQuality.None, colorFilter = tint, alpha = opacity)
        return true
    }
    override fun DrawScope.floor(board: Rect, cols: Int, rows: Int, cell: Float) {
        if (ground == null) { with(fallback) { floor(board, cols, rows, cell) }; return }
        for (y in 0 until rows) for (x in 0 until cols) {
            val l = board.left + x * cell
            val t = board.top + y * cell
            sprite(ground, Rect(l, t, l + cell, t + cell))
        }
    }
    override fun DrawScope.head(cell: Rect, dir: Direction, mood: Mood) {
        val image = when (mood) {
            Mood.NORMAL -> heads[dir]
            Mood.EATING -> eatingHeads[dir]
            Mood.DEAD -> deadHeads[dir]
        }
        if (!sprite(image ?: heads[dir], cell)) with(fallback) { head(cell, dir, mood) }
    }
    override fun DrawScope.body(cell: Rect, shape: BodyShape) {
        if (!sprite(bodies[shape], cell)) with(fallback) { body(cell, shape) }
    }
    override fun DrawScope.tail(cell: Rect, towardNeck: Direction) {
        if (!sprite(tails[towardNeck], cell)) with(fallback) { tail(cell, towardNeck) }
    }
    override fun DrawScope.food(cell: Rect) {
        if (!sprite(insects[1].first(), cell)) with(fallback) { food(cell) }
    }
    override fun DrawScope.wall(cell: Rect, edges: com.renea.arete_social.feature.miausnake.ui.render.WallEdges) {
        val mask = (if (edges.top) 1 else 0) or (if (edges.right) 2 else 0) or
            (if (edges.bottom) 4 else 0) or (if (edges.left) 8 else 0)
        if (!sprite(wallTiles[mask], cell)) with(fallback) { wall(cell, edges) }
    }
    override fun DrawScope.tunnel(cell: Rect, dir: Direction) {
        if (!sprite(tunnelTiles[dir], cell)) with(fallback) { tunnel(cell, dir) }
    }
    override fun DrawScope.boardFrame(board: Rect, solid: Boolean, cell: Float) = with(fallback) { boardFrame(board, solid, cell) }
}
