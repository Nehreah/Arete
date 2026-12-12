package com.renea.arete_social.feature.miausnake.ui.render

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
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
    // Interpolación de extremos con tratamiento de crecimiento y bordes envolventes.
    if (pixel && interpolate && last >= 2 && prevTail != null) {
        val neck = snake[1]
        val tailCell = snake[last]
        val td = dirTo(lv, tailCell, snake[last - 1])
        // Vecindad topológica: un paso cardinal, incluido el borde opuesto.
        fun adjacent(a: Cell, b: Cell, d: Direction): Boolean {
            val dx = b.x - a.x - d.dx
            val dy = b.y - a.y - d.dy
            return (dx == 0 && dy == 0) ||
                (d.dx != 0 && dy == 0 && kotlin.math.abs(dx) == lv.cols) ||
                (d.dy != 0 && dx == 0 && kotlin.math.abs(dy) == lv.rows)
        }
        val stationaryTail = prevTail == tailCell
        val incoming = dirTo(lv, prevTail, tailCell)
        val tailStraight = incoming == td
        val tailWrapX = prevTail.x - (tailCell.x - incoming.dx)
        val tailWrapY = prevTail.y - (tailCell.y - incoming.dy)
        val tailWrap = (tailWrapX != 0 || tailWrapY != 0) &&
            (tailWrapX == 0 || kotlin.math.abs(tailWrapX) == lv.cols) &&
            (tailWrapY == 0 || kotlin.math.abs(tailWrapY) == lv.rows) &&
            (tailWrapX == 0 || incoming.dx != 0) && (tailWrapY == 0 || incoming.dy != 0)
        val tailLocal = (adjacent(prevTail, tailCell, incoming) || tailWrap) &&
            adjacent(tailCell, snake[last - 1], td)
        val neckStraight = adjacent(snake[2], neck, dir)
        val wrapX = neck.x - (snake[0].x - dir.dx)
        val wrapY = neck.y - (snake[0].y - dir.dy)
        val headWrap = (wrapX != 0 || wrapY != 0) &&
            (wrapX == 0 || kotlin.math.abs(wrapX) == lv.cols) &&
            (wrapY == 0 || kotlin.math.abs(wrapY) == lv.rows) &&
            (wrapX == 0 || dir.dx != 0) && (wrapY == 0 || dir.dy != 0)
        // En una curva solo se recorta el margen exterior (4/32 de celda),
        // sin alcanzar el conector perpendicular de 24/32.
        val neckLocal = adjacent(snake[2], neck, dirTo(lv, snake[2], neck))
        if ((adjacent(neck, snake[0], dir) || headWrap) && neckLocal &&
            (stationaryTail || tailLocal)) {
            val shift = ((1f - alpha.coerceIn(0f, 1f)) * cell).roundToInt().toFloat()
            val headShift = shift
            val h = layout.cellRect(snake[0]).translate(-dir.dx * headShift, -dir.dy * headShift)
            val t = if (stationaryTail) layout.cellRect(tailCell) else
                layout.cellRect(tailCell).translate(-td.dx * (if (tailStraight) shift else 0f), -td.dy * (if (tailStraight) shift else 0f))
            fun DrawScope.remainder(r: Rect, moving: Rect, d: Direction, headSide: Boolean, shape: BodyShape) {
                val positive = if (headSide) d.dx + d.dy > 0 else d.dx + d.dy < 0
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
            // Conector bajo los extremos: reutiliza la textura recta y el tinte del tema.
            fun DrawScope.bridge(from: Rect, to: Rect, headDirection: Direction? = null) {
                val a = from.center
                val b = to.center
                val dx = b.x - a.x
                val dy = b.y - a.y
                val length = kotlin.math.sqrt(dx * dx + dy * dy)
                if (length < 1f && headDirection == null) return
                val angle = if (length < 1f && headDirection != null) kotlin.math.atan2(headDirection.dy.toFloat(), headDirection.dx.toFloat()) * 180f / kotlin.math.PI.toFloat() else kotlin.math.atan2(dy, dx) * 180f / kotlin.math.PI.toFloat()
                val mid = androidx.compose.ui.geometry.Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
                val half = length / 2f + cell * (if (headDirection != null) 0.5f else 0.125f)
                // Reducir salientes: textura de puente al 75% del alto original.
                val strip = Rect(mid.x - half, mid.y - cell * 0.375f, mid.x + half, mid.y + cell * 0.375f)
                rotate(angle, mid) {
                    with(theme) { body(strip, bodyShape(Direction.LEFT, Direction.RIGHT)) }
                }
            }
            with(theme) {
                for (i in 1 until last) {
                    val shape = bodyShape(dirTo(lv, snake[i], snake[i+1]), dirTo(lv, snake[i], snake[i-1]))
                    val r = layout.cellRect(snake[i])
                    if (i == 1 && neckStraight) remainder(r, if (headWrap) h.translate(wrapX * cell, wrapY * cell) else h, dir, true, shape) else body(r, shape)
                }
                if (!stationaryTail && !tailStraight && shift > 0f) {
                    val r = layout.cellRect(tailCell)
                    val moving = r.translate(-incoming.dx * shift, -incoming.dy * shift)
                    val progress = 1f - shift / cell
                    val step = (progress * 4f).roundToInt() / 4f
                    val angle = (incoming.dx * td.dy - incoming.dy * td.dx) * 90f
                    val facing = if (step < 0.5f) incoming else td
                    val rotation = if (step < 0.5f) angle * step else angle * (step - 1f)
                    // Mantener el conector hacia el cuerpo durante la transición.
                    // Retirar el soporte gradualmente en el último cuarto del paso.
                    val supportShift = (shift * 4f).coerceAtMost(cell)
                    val supportMask = r.translate(-incoming.dx * supportShift, -incoming.dy * supportShift)
                    remainder(r, supportMask, incoming, false, bodyShape(td, incoming.opposite))
                    fun DrawScope.turningTail(rect: Rect) {
                        rotate(rotation, rect.center) { with(theme) { tail(rect, facing) } }
                    }
                    bridge(r, moving)
                    if (tailWrap) bridge(r.translate(tailWrapX * cell, tailWrapY * cell), moving.translate(tailWrapX * cell, tailWrapY * cell))
                    turningTail(moving)
                    if (tailWrap) turningTail(moving.translate(tailWrapX * cell, tailWrapY * cell))
                } else {
                    if (!stationaryTail) remainder(layout.cellRect(tailCell), t, td, false, bodyShape(td, td.opposite))
                    tail(t, td)
                    if (!stationaryTail && tailWrap && shift > 0f) {
                        tail(t.translate(tailWrapX * cell, tailWrapY * cell), td)
                    }
                }
                if (!neckStraight && headShift > 0f) {
                    // Una sola cabeza completa; giro escalonado de pixel art.
                    val oldDir = dirTo(lv, snake[2], neck)
                    val progress = 1f - headShift / cell
                    val cross = oldDir.dx * dir.dy - oldDir.dy * dir.dx
                    val angle = cross * 90f
                    val step = (progress * 4f).roundToInt() / 4f
                    val useOld = step < 0.5f
                    val facing = if (useOld) oldDir else dir
                    val rotation = if (useOld) angle * step else angle * (step - 1f)
                    val support = layout.cellRect(neck)
                    val localSupport = if (headWrap) support.translate(-wrapX * cell, -wrapY * cell) else support
                    bridge(localSupport, h, dir)
                    if (headWrap) bridge(support, h.translate(wrapX * cell, wrapY * cell), dir)
                    rotate(rotation, h.center) { head(h, facing, mood) }
                    if (headWrap) {
                        val copy = h.translate(wrapX * cell, wrapY * cell)
                        rotate(rotation, copy.center) { head(copy, facing, mood) }
                    }
                } else {
                    head(h, dir, mood)
                    if (headWrap && headShift > 0f) head(h.translate(wrapX * cell, wrapY * cell), dir, mood)
                }
            }
            return
        }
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
