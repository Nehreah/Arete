package com.renea.arete_social.feature.miausnake.ui.render

import androidx.compose.ui.geometry.Rect
import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.Direction
import kotlin.math.roundToInt

/** Un paso cardinal local o a través de un borde; no confundir saltos con curvas. */
internal fun pixelAdjacent(a: Cell, b: Cell, d: Direction, cols: Int, rows: Int): Boolean {
    val dx = b.x - a.x - d.dx
    val dy = b.y - a.y - d.dy
    return (dx == 0 && dy == 0) ||
        (d.dx != 0 && dy == 0 && kotlin.math.abs(dx) == cols) ||
        (d.dy != 0 && dx == 0 && kotlin.math.abs(dy) == rows)
}

/** Desplazamiento cardinal en píxeles enteros, antes de replicar al otro lado del borde. */
internal fun pixelEndRect(cell: Rect, dir: Direction, alpha: Float): Rect {
    val shift = ((1f - alpha.coerceIn(0f, 1f)) * cell.width).roundToInt().toFloat()
    return cell.translate(-dir.dx * shift, -dir.dy * shift)
}

/** Reserva el lado de entrada del cuello para el conector de la curva. */
internal fun pixelHeadCornerClip(head: Rect, neck: Rect, dir: Direction): Rect = when (dir) {
    Direction.RIGHT -> Rect(maxOf(head.left, neck.center.x), head.top, head.right, head.bottom)
    Direction.LEFT -> Rect(head.left, head.top, minOf(head.right, neck.center.x), head.bottom)
    Direction.DOWN -> Rect(head.left, maxOf(head.top, neck.center.y), head.right, head.bottom)
    Direction.UP -> Rect(head.left, head.top, head.right, minOf(head.bottom, neck.center.y))
}

internal fun pixelTailCornerWidth(cellSize: Float, remaining: Float): Float =
    // Mantener la entrada conectada hasta que solo quede un píxel del sprite anterior.
    if (remaining <= 1f) 0f else (remaining * 2).coerceAtMost(cellSize)

/** Franja de la celda medida desde el borde opuesto a la dirección de avance. */
internal fun pixelEntryStrip(cell: Rect, dir: Direction, width: Float): Rect = when (dir) {
    Direction.RIGHT -> Rect(cell.left, cell.top, cell.left + width, cell.bottom)
    Direction.LEFT -> Rect(cell.right - width, cell.top, cell.right, cell.bottom)
    Direction.DOWN -> Rect(cell.left, cell.top, cell.right, cell.top + width)
    Direction.UP -> Rect(cell.left, cell.bottom - width, cell.right, cell.bottom)
}
