package com.renea.arete_social.gui.tamagotchi

import kotlin.math.floor

/** Geometría y filtrado de destinos independientes de Compose, compartidos por las pruebas. */
internal data class HabitatTouchTransform(val scale: Float, val ox: Float, val oy: Float, val density: Float) {
    fun cell(xPx: Float, yPx: Float, viewportWidthPx: Int, viewportHeightPx: Int): HabitatCell? {
        if (!scale.isFinite() || scale <= 0f || !density.isFinite() || density <= 0f ||
            !ox.isFinite() || !oy.isFinite() || !xPx.isFinite() || !yPx.isFinite() ||
            xPx < 0f || yPx < 0f || xPx >= viewportWidthPx || yPx >= viewportHeightPx) return null
        return HabitatCell(floor((xPx / density - ox) / scale).toInt(),
            floor((yPx / density - oy) / scale).toInt())
    }
}

/** Una vez superado el umbral, regresar al origen nunca convierte un arrastre en toque. */
internal class HabitatTouchSlop(private val x: Float, private val y: Float, slop: Float) {
    private val threshold = slop.coerceAtLeast(0f).let { it * it }
    var dragged = false
        private set
    fun update(nx: Float, ny: Float): Boolean {
        val dx = nx - x; val dy = ny - y
        if (dx * dx + dy * dy > threshold) dragged = true
        return dragged
    }
}

/** Evalúa solo celdas distintas, como máximo cada 70 ms; al soltar vacía la última muestra.
 * Un candidato inválido nunca reemplaza el último objetivo aceptado por el escenario.
 */
internal class HabitatDragTargets(private val minIntervalMs: Long = 70L) {
    init { require(minIntervalMs >= 0) }
    private var candidate: HabitatCell? = null
    private var checked: HabitatCell? = null
    private var lastCheck: Long? = null
    fun sample(cell: HabitatCell?) { candidate = cell }
    fun poll(nowMs: Long, flush: Boolean = false): HabitatCell? {
        val cell = candidate
        if (cell == null) { checked = null; return null }
        if (cell == checked) return null
        val last = lastCheck
        if (!flush && last != null && nowMs - last < minIntervalMs) return null
        checked = cell
        lastCheck = nowMs
        return cell
    }
}

/** Cache de una ruta cardinal existente. Solo se consulta entre pasos completos. */
internal class HabitatRouteCursor(private val nav: HabitatNavigation) {
    private var goal: HabitatCell? = null
    private var route = emptyList<HabitatCell>()
    private var index = 1
    fun next(from: HabitatCell, target: HabitatCell): HabitatCell? {
        if (from == target) return null
        if (goal != target || route.getOrNull(index - 1) != from) {
            goal = target
            route = nav.route(from, target)
            index = 1
        }
        return route.getOrNull(index)?.also { index++ }
    }
}
