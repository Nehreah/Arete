package com.renea.arete_social.gui.tamagotchi

internal data class HabitatCell(val x: Int, val y: Int)
internal data class HabitatCamera(val x: Float, val y: Float, val width: Float, val height: Float) {
    companion object {
        fun follow(target: HabitatCell, mapWidth: Int, mapHeight: Int, viewWidth: Float, viewHeight: Float): HabitatCamera {
            require(mapWidth > 0 && mapHeight > 0 && viewWidth.isFinite() && viewHeight.isFinite() && viewWidth > 0 && viewHeight > 0)
            val w = viewWidth.coerceAtMost(mapWidth.toFloat())
            val h = viewHeight.coerceAtMost(mapHeight.toFloat())
            return HabitatCamera((target.x + .5f - w/2).coerceIn(0f,mapWidth-w), (target.y + .5f - h/2).coerceIn(0f,mapHeight-h), w,h)
        }
    }
}
internal class HabitatNavigation(private val width: Int, private val height: Int, collision: IntArray) {
    private val blocked = collision.copyOf()
    init { require(width in 1..128 && height in 1..128 && blocked.size == width*height && blocked.all { it in 0..1 }) }
    fun walkable(c: HabitatCell) = c.x in 0 until width && c.y in 0 until height && blocked[c.y*width+c.x] == 0
    fun route(start: HabitatCell, goal: HabitatCell): List<HabitatCell> {
        if (!walkable(start) || !walkable(goal)) return emptyList()
        val previous = IntArray(width*height) { -1 }
        val queue = java.util.ArrayDeque<Int>()
        val first = start.y*width+start.x; val last = goal.y*width+goal.x
        previous[first] = first; queue.add(first)
        while (queue.isNotEmpty()) {
            val i = queue.removeFirst(); if (i == last) break
            val x = i%width; val y = i/width
            for (c in listOf(HabitatCell(x+1,y),HabitatCell(x-1,y),HabitatCell(x,y+1),HabitatCell(x,y-1))) {
                if (!walkable(c)) continue
                val n = c.y*width+c.x
                if (previous[n] == -1) { previous[n] = i; queue.add(n) }
            }
        }
        if (previous[last] == -1) return emptyList()
        val result = mutableListOf<HabitatCell>(); var i = last
        while (i != first) { result.add(HabitatCell(i%width,i/width)); i = previous[i] }
        result.add(start); return result.asReversed()
    }
}
