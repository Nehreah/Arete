package com.renea.arete_social.feature.miausnake.ui.render

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.CompetitiveState
import com.renea.arete_social.feature.miausnake.core.CompetitiveStatus
import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.core.GameState
import com.renea.arete_social.feature.miausnake.core.Level
import com.renea.arete_social.feature.miausnake.core.SnakeCompetitor
import com.renea.arete_social.feature.miausnake.ui.theme.GamePalette
import com.renea.arete_social.feature.miausnake.ui.theme.PixelArtTheme
import com.renea.arete_social.feature.miausnake.ui.theme.GameTheme
import com.renea.arete_social.feature.miausnake.ui.theme.ProgrammaticTheme
import kotlin.math.abs

/**
 * Caché de fondo estático del tablero (fondo, damero, paredes y túneles) en un [ImageBitmap]
 * para reducir de ~700 llamadas Canvas/frame a 1 `drawImage`, manteniendo 60–120 FPS estables.
 */
class BoardBackdropCache {
    private var cachedBitmap: ImageBitmap? = null
    private var cachedLayout: BoardLayout? = null
    private var keyWidth: Int = -1
    private var keyHeight: Int = -1
    private var keyCols: Int = -1
    private var keyRows: Int = -1
    private var keyModel: RenderModel? = null
    private var keyPalette: GamePalette? = null
    private var keyTheme: GameTheme? = null
    private var canvasDrawScope: CanvasDrawScope? = null

    fun layoutFor(availWidth: Float, availHeight: Float, cols: Int, rows: Int): BoardLayout {
        val w = availWidth.toInt()
        val h = availHeight.toInt()
        val prev = cachedLayout
        if (prev != null && w == keyWidth && h == keyHeight && cols == keyCols && rows == keyRows) {
            return prev
        }
        return BoardLayout.compute(availWidth, availHeight, cols, rows)
    }

    fun getOrRender(
        drawScope: DrawScope,
        model: RenderModel,
        layout: BoardLayout,
        theme: GameTheme
    ): ImageBitmap? {
        val w = drawScope.size.width.toInt()
        val h = drawScope.size.height.toInt()
        if (w <= 0 || h <= 0) return null
        val existing = cachedBitmap
        if (existing != null &&
            w == keyWidth &&
            h == keyHeight &&
            model === keyModel &&
            theme.palette == keyPalette && theme === keyTheme
        ) {
            return existing
        }
        val bmp = ImageBitmap(w, h)
        val canvas = Canvas(bmp)
        val scope = canvasDrawScope ?: CanvasDrawScope().also { canvasDrawScope = it }
        val lv = model.level
        val cell = layout.cellPx.toFloat()
        val board = layout.boardRect()
        scope.draw(drawScope, drawScope.layoutDirection, canvas, Size(w.toFloat(), h.toFloat())) {
            drawRect(theme.palette.background)
            with(theme) {
                floor(board, lv.cols, lv.rows, cell)
                for (wCell in model.walls) wall(layout.cellRect(wCell.cell), wCell.edges)
                for (tCell in model.tunnels) tunnel(layout.cellRect(tCell.cell), tCell.dir)
            }
        }
        keyWidth = w
        keyHeight = h
        keyCols = lv.cols
        keyRows = lv.rows
        keyModel = model
        keyPalette = theme.palette
        keyTheme = theme
        cachedLayout = layout
        cachedBitmap = bmp
        return bmp
    }
}

/**
 * Dibuja un snapshot del [GameState]. No modifica ninguna regla y solo habla con [GameTheme].
 * Orden de capas: fondo → suelo → paredes → túneles → comida → sombra del rival (retos) → cuerpo → cola → cabeza → marco.
 */
fun DrawScope.drawGame(
    model: RenderModel,
    state: GameState,
    layout: BoardLayout,
    theme: GameTheme,
    alpha: Float,
    prevTail: Cell?,
    mood: Mood,
    interpolate: Boolean,
    ghost: GhostDraw? = null,
    backdropCache: BoardBackdropCache? = null,
    visualMs: Long = state.elapsedMs
) {
    val lv = model.level
    val cell = layout.cellPx.toFloat()
    val board = layout.boardRect()

    val cached = backdropCache?.getOrRender(this, model, layout, theme)
    if (cached != null) {
        drawImage(cached)
    } else {
        drawRect(theme.palette.background)
        with(theme) {
            floor(board, lv.cols, lv.rows, cell)
            for (w in model.walls) wall(layout.cellRect(w.cell), w.edges)
            for (t in model.tunnels) tunnel(layout.cellRect(t.cell), t.dir)
        }
    }

    with(theme) {
        if (theme is PixelArtTheme) with(theme) { animatedFood(layout, state.food, state.foodEaten, visualMs) }
        else food(layout.cellRect(state.food))
        if (ghost != null) drawGhost(ghost, layout)

        val interp = interpolate && state.tick > 0L && !state.isFinished
        clipRect(board.left, board.top, board.right, board.bottom) {
            drawSnakeBody(
                lv = lv,
                layout = layout,
                snake = state.snake,
                dir = state.direction,
                mood = mood,
                alpha = alpha,
                prevTail = prevTail,
                interpolate = interp,
                theme = theme
            )
        }

        if (theme is PixelArtTheme) with(theme) { collectionEffect(layout, visualMs) }
        boardFrame(board, model.isSolid, cell)
    }
}

/**
 * Dibuja una partida competitiva en el mismo mapa: fruta compartida, serpiente rival y jugador.
 */
fun DrawScope.drawCompetitiveGame(
    model: RenderModel,
    state: CompetitiveState,
    layout: BoardLayout,
    playerTheme: GameTheme,
    rivalTheme: GameTheme,
    playerAlpha: Float,
    rivalAlpha: Float,
    prevPlayerTail: Cell?,
    prevRivalTail: Cell?,
    playerMood: Mood,
    rivalMood: Mood,
    interpolate: Boolean,
    backdropCache: BoardBackdropCache? = null,
    visualMs: Long = state.elapsedMs
) {
    val lv = model.level
    val cell = layout.cellPx.toFloat()
    val board = layout.boardRect()

    val cached = backdropCache?.getOrRender(this, model, layout, playerTheme)
    if (cached != null) {
        drawImage(cached)
    } else {
        drawRect(playerTheme.palette.background)
        with(playerTheme) {
            floor(board, lv.cols, lv.rows, cell)
            for (w in model.walls) wall(layout.cellRect(w.cell), w.edges)
            for (t in model.tunnels) tunnel(layout.cellRect(t.cell), t.dir)
        }
    }

    with(playerTheme) {
        if (playerTheme is PixelArtTheme) with(playerTheme) { animatedFood(layout, state.food, state.player.foodEaten + state.rival.foodEaten, visualMs) }
        else food(layout.cellRect(state.food))
    }

    val fin = state.status != CompetitiveStatus.Running
    clipRect(board.left, board.top, board.right, board.bottom) {
        if (rivalVisible(state.rival)) {
            val opacity = rivalTheme.snakeOpacity.coerceIn(0f, 1f)
            val canvas = drawContext.canvas
            if (opacity < 1f) canvas.saveLayer(board, Paint().apply { alpha = opacity })
            try {
                drawSnakeBody(
                    lv = lv,
                    layout = layout,
                    snake = state.rival.snake,
                    dir = state.rival.direction,
                    mood = rivalMood,
                    alpha = rivalAlpha,
                    prevTail = prevRivalTail,
                    interpolate = interpolate && !fin && state.rival.ticksMoved > 0L,
                    theme = rivalTheme,
                    pixel = playerTheme is PixelArtTheme
                )
            } finally {
                if (opacity < 1f) canvas.restore()
            }
        }
        if (playerVisible(state.player)) {
            drawSnakeBody(
                lv = lv,
                layout = layout,
                snake = state.player.snake,
                dir = state.player.direction,
                mood = playerMood,
                alpha = playerAlpha,
                prevTail = prevPlayerTail,
                interpolate = interpolate && !fin && state.player.ticksMoved > 0L,
                theme = playerTheme
            )
        }
    }

    with(playerTheme) {
        if (playerTheme is PixelArtTheme) with(playerTheme) { collectionEffect(layout, visualMs) }
        boardFrame(board, model.isSolid, cell)
    }
}

private fun playerVisible(c: SnakeCompetitor): Boolean =
    c.invulnerableTicks == 0 || (c.invulnerableTicks % 2 == 0)

private fun rivalVisible(c: SnakeCompetitor): Boolean =
    c.invulnerableTicks == 0 || (c.invulnerableTicks % 2 == 0)

/** Construye un tema contrastado para la serpiente rival manteniendo el estilo geométrico. */
fun rivalThemeFor(base: GamePalette, passThrough: Boolean): GameTheme {
    val alphaBody = if (passThrough) 0.78f else 1f
    val rivalPalette = GamePalette(
        background = base.background,
        floorA = base.floorA,
        floorB = base.floorB,
        wall = base.wall,
        wallEdge = base.wallEdge,
        body = base.ghost.copy(alpha = alphaBody),
        bodyShade = darkenColor(base.ghost, 0.72f).copy(alpha = alphaBody),
        head = lightenColor(base.ghost, 0.25f).copy(alpha = if (passThrough) 0.90f else 1f),
        eye = base.eye,
        food = Color(0xFFFF6B6B),
        foodHighlight = base.foodHighlight,
        frameSolid = base.frameSolid,
        frameWrap = base.frameWrap,
        tunnel = base.tunnel,
        panel = base.panel,
        text = base.text,
        textDim = base.textDim,
        ghost = base.ghost
    )
    return ProgrammaticTheme(rivalPalette)
}

private fun darkenColor(c: Color, factor: Float): Color =
    Color(c.red * factor, c.green * factor, c.blue * factor, c.alpha)

private fun lightenColor(c: Color, amount: Float): Color = Color(
    (c.red + (1f - c.red) * amount).coerceIn(0f, 1f),
    (c.green + (1f - c.green) * amount).coerceIn(0f, 1f),
    (c.blue + (1f - c.blue) * amount).coerceIn(0f, 1f),
    c.alpha
)

private fun DrawScope.drawSnakeBody(
    lv: Level,
    layout: BoardLayout,
    snake: List<Cell>,
    dir: Direction,
    mood: Mood,
    alpha: Float,
    prevTail: Cell?,
    interpolate: Boolean,
    theme: GameTheme,
    pixel: Boolean = theme is PixelArtTheme
) {
    if (snake.isEmpty()) return
    val cell = layout.cellPx.toFloat()
    val last = snake.lastIndex
    // Cada extremo avanza por su tramo cardinal. En el giro se reserva el
    // lado de entrada del cuello para que el conector quede visible.
    if (pixel && interpolate && last >= 2) {
        val tailCell = snake[last]
        val td = dirTo(lv, tailCell, snake[last - 1])
        val headCell = snake[0]
        val neck = snake[1]
        val headSlides = pixelAdjacent(neck, headCell, dir, lv.cols, lv.rows)
        val headTurns = headSlides && !pixelAdjacent(snake[2], neck, dir, lv.cols, lv.rows)
        val tailArrival = prevTail?.takeIf { it != tailCell }?.let { old ->
            dirTo(lv, old, tailCell).takeIf { pixelAdjacent(old, tailCell, it, lv.cols, lv.rows) }
        }
        val headCellRect = layout.cellRect(headCell)
        val tailCellRect = layout.cellRect(tailCell)
        val headRect = if (headSlides) pixelEndRect(headCellRect, dir, alpha) else headCellRect
        val tailRect = tailArrival?.let { pixelEndRect(tailCellRect, it, alpha) } ?: tailCellRect
        val hx = (neck.x - (headCell.x - dir.dx)) * cell
        val hy = (neck.y - (headCell.y - dir.dy)) * cell
        val headClip = if (headTurns) {
            val neckOnExit = layout.cellRect(neck).translate(-hx, -hy)
            pixelHeadCornerClip(headRect, neckOnExit, dir)
        } else headRect
        fun DrawScope.remaining(r: Rect, moving: Rect, d: Direction, before: Boolean, shape: BodyShape) {
            val positive = (d.dx + d.dy > 0) == before
            val cut = if (d.dx != 0) {
                if (positive) Rect(r.left, r.top, minOf(r.right, moving.left), r.bottom)
                else Rect(maxOf(r.left, moving.right), r.top, r.right, r.bottom)
            } else {
                if (positive) Rect(r.left, r.top, r.right, minOf(r.bottom, moving.top))
                else Rect(r.left, maxOf(r.top, moving.bottom), r.right, r.bottom)
            }
            if (cut.width > 0 && cut.height > 0) clipRect(cut.left, cut.top, cut.right, cut.bottom) {
                with(theme) { body(r, shape) }
            }
        }
        with(theme) {
            for (i in 1 until last) {
                val shape = bodyShape(dirTo(lv, snake[i], snake[i+1]), dirTo(lv, snake[i], snake[i-1]))
                val r = layout.cellRect(snake[i])
                if (i == 1 && headSlides) remaining(r, headClip.translate(hx, hy), dir, true, shape)
                else body(r, shape)
            }
            if (tailArrival == null || tailRect == tailCellRect) {
                tail(tailCellRect, td)
            } else {
                val oldRect = layout.cellRect(prevTail)
                val wrapX = (prevTail.x - (tailCell.x - tailArrival.dx)) * cell
                val wrapY = (prevTail.y - (tailCell.y - tailArrival.dy)) * cell
                if (tailArrival == td) {
                    remaining(tailCellRect, tailRect, td, false, bodyShape(td, td.opposite))
                    tail(tailRect, td)
                    if (wrapX != 0f || wrapY != 0f) tail(tailRect.translate(wrapX, wrapY), td)
                } else {
                    val retreat = abs(tailRect.left - tailCellRect.left) + abs(tailRect.top - tailCellRect.top)
                    val cornerWidth = pixelTailCornerWidth(cell, retreat)
                    if (cornerWidth > 0f) {
                        val corner = pixelEntryStrip(tailCellRect, tailArrival, cornerWidth)
                        clipRect(corner.left, corner.top, corner.right, corner.bottom) {
                            body(tailCellRect, bodyShape(tailArrival.opposite, td))
                        }
                        clipRect(oldRect.left, oldRect.top, oldRect.right, oldRect.bottom) {
                            tail(tailRect.translate(wrapX, wrapY), tailArrival)
                        }
                    }
                    if (cornerWidth < cell) {
                        val settled = pixelEntryStrip(tailCellRect, tailArrival.opposite, cell - cornerWidth)
                        clipRect(settled.left, settled.top, settled.right, settled.bottom) {
                            tail(tailCellRect, td)
                        }
                    }
                }
            }
            if (headTurns) clipRect(headClip.left, headClip.top, headClip.right, headClip.bottom) {
                head(headRect, dir, mood)
            } else head(headRect, dir, mood)
            if (headRect != headCellRect && (hx != 0f || hy != 0f)) {
                val wrapped = headClip.translate(hx, hy)
                clipRect(wrapped.left, wrapped.top, wrapped.right, wrapped.bottom) {
                    head(headRect.translate(hx, hy), dir, mood)
                }
            }
        }
        return
    }
    // Los sprites tienen conectores de celda completa: interpolarlos solapa las curvas.
    val smooth = interpolate && !pixel
    val p = alpha.coerceIn(0f, 1f)

    with(theme) {
        for (i in 1 until last) {
            val toTail = dirTo(lv, snake[i], snake[i + 1])
            val toHead = dirTo(lv, snake[i], snake[i - 1])
            body(layout.cellRect(snake[i]), bodyShape(toTail, toHead))
        }

        if (last >= 1) {
            val tailCell = snake[last]
            val towardNeck = dirTo(lv, tailCell, snake[last - 1])
            if (smooth && prevTail != null && prevTail != tailCell) {
                val towardOld = dirTo(lv, tailCell, prevTail)
                body(layout.cellRect(tailCell), bodyShape(towardNeck, towardOld))
                val old = layout.cellRect(prevTail)
                val toNew = towardOld.opposite
                clipRect(old.left, old.top, old.right, old.bottom) {
                    tail(old.translate(toNew.dx * p * cell, toNew.dy * p * cell), toNew)
                }
            } else {
                tail(layout.cellRect(tailCell), towardNeck)
            }
        }

        val back = if (smooth) 1f - p else 0f
        val headRect = layout.cellRect(snake[0]).translate(-dir.dx * back * cell, -dir.dy * back * cell)
        head(headRect, dir, mood)
        // El salto ya fue autorizado por el motor; dibujar la parte que cruza el borde.
        if (smooth && last >= 1 && back > 0f) {
            val previous = snake[1]
            val current = snake[0]
            val wrapX = previous.x - (current.x - dir.dx)
            val wrapY = previous.y - (current.y - dir.dy)
            if ((wrapX != 0 || wrapY != 0) &&
                (wrapX == 0 || kotlin.math.abs(wrapX) == lv.cols) &&
                (wrapY == 0 || kotlin.math.abs(wrapY) == lv.rows)) {
                head(headRect.translate(wrapX * cell, wrapY * cell), dir, mood)
            }
        }
    }
}
