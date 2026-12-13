package com.renea.arete_social.feature.miausnake.ui.render

import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.Direction

/** Un paso cardinal local o a través de un borde; no confundir saltos con curvas. */
internal fun pixelAdjacent(a: Cell, b: Cell, d: Direction, cols: Int, rows: Int): Boolean {
    val dx = b.x - a.x - d.dx
    val dy = b.y - a.y - d.dy
    return (dx == 0 && dy == 0) ||
        (d.dx != 0 && dy == 0 && kotlin.math.abs(dx) == cols) ||
        (d.dy != 0 && dx == 0 && kotlin.math.abs(dy) == rows)
}

/** No girar ni estirar un sprite sobre la curva: sus conectores ya son cardinales. */
internal fun pixelHeadSlides(snake: List<Cell>, d: Direction, cols: Int, rows: Int): Boolean =
    snake.size >= 3 && pixelAdjacent(snake[1], snake[0], d, cols, rows) &&
        pixelAdjacent(snake[2], snake[1], d, cols, rows)

internal fun pixelTailSlides(old: Cell?, tail: Cell, neck: Cell, d: Direction, cols: Int, rows: Int): Boolean =
    old != null && old != tail && pixelAdjacent(old, tail, d, cols, rows) &&
        pixelAdjacent(tail, neck, d, cols, rows)
