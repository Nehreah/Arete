package com.renea.arete_social.gui.tamagotchi

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/** Coordenadas de mundo en celdas, con el centro de la huella en x+.5, y+.5. */
internal data class MichiPoint(val x: Float, val y: Float) {
    operator fun plus(other: MichiPoint) = MichiPoint(x + other.x, y + other.y)
    operator fun minus(other: MichiPoint) = MichiPoint(x - other.x, y - other.y)
    operator fun times(factor: Float) = MichiPoint(x * factor, y * factor)
    val length: Float get() = hypot(x, y)
    fun cell() = HabitatCell(floor(x).toInt(), floor(y).toInt())
    fun toward(other: MichiPoint, fraction: Float) = this + (other - this) * fraction
    companion object {
        val ZERO = MichiPoint(0f, 0f)
        fun center(cell: HabitatCell) = MichiPoint(cell.x + .5f, cell.y + .5f)
    }
}

/** El origen pertenece al gesto, no a la cámara ni a la posición del gato. */
internal class InvisibleJoystick(private val origin: MichiPoint, private val density: Float) {
    init { require(density.isFinite() && density > 0f) }
    fun vector(current: MichiPoint): MichiPoint {
        val delta = (current - origin) * (1f / density)
        val radius = delta.length
        if (!radius.isFinite() || radius <= 8f) return MichiPoint.ZERO
        return delta * (((radius - 8f) / 40f).coerceIn(0f, 1f) / radius)
    }
}

/** Huella pequeña, resolución por eje y subpasos: no cruza esquinas ni paredes. */
internal class MichiCollisionResolver(private val nav: HabitatNavigation) {
    fun valid(point: MichiPoint): Boolean {
        if (!point.x.isFinite() || !point.y.isFinite()) return false
        val r = .18f
        for (y in floor(point.y-r).toInt()..floor(point.y+r).toInt())
            for (x in floor(point.x-r).toInt()..floor(point.x+r).toInt())
                if (!nav.walkable(HabitatCell(x,y))) return false
        return true
    }
    fun advance(start: MichiPoint, delta: MichiPoint): MichiPoint {
        if (!valid(start) || !delta.length.isFinite()) return start
        val count = ceil(delta.length / .07f).toInt().coerceIn(1, 128)
        val step = delta * (1f / count)
        var p = start
        repeat(count) {
            val x = MichiPoint(p.x + step.x, p.y)
            if (valid(x)) p = x
            val y = MichiPoint(p.x, p.y + step.y)
            if (valid(y)) p = y
        }
        return p
    }
}

internal enum class MichiHeading { NORTH, SOUTH, EAST, WEST }
internal data class MichiMotion(val point: MichiPoint, val heading: MichiHeading, val walkFrame: Int?)
internal class MichiMovementController(private val collision: MichiCollisionResolver) {
    private var distance = 0f
    fun step(point: MichiPoint, input: MichiPoint, seconds: Float, heading: MichiHeading): MichiMotion {
        val elapsed = if (seconds.isFinite()) seconds.coerceIn(0f, .05f) else 0f
        val length = input.length
        val unit = if (!length.isFinite() || length == 0f) MichiPoint.ZERO else input * (1f / length.coerceAtLeast(1f))
        val next = collision.advance(point, unit * (4f * elapsed))
        val actual = next - point
        if (actual.length == 0f) return MichiMotion(next, heading, null)
        val ax = abs(actual.x); val ay = abs(actual.y)
        val wasHorizontal = heading == MichiHeading.EAST || heading == MichiHeading.WEST
        val horizontal = if (wasHorizontal) ax >= ay * .8f else ax > ay * 1.25f
        val face = if (horizontal) { if (actual.x > 0f) MichiHeading.EAST else MichiHeading.WEST }
            else { if (actual.y > 0f) MichiHeading.SOUTH else MichiHeading.NORTH }
        distance = (distance + actual.length) % 1.2f
        return MichiMotion(next, face, (distance / .3f).toInt().coerceIn(0,3))
    }
}

/** Cámara en unidades de mundo: pequeña zona muerta y seguimiento independiente del dedo. */
internal object MichiCameraFollow {
    private const val DEAD_ZONE = .28f
    fun needsFollow(anchor: MichiPoint, target: MichiPoint) = (target - anchor).length > DEAD_ZONE + .002f
    fun step(anchor: MichiPoint, target: MichiPoint, seconds: Float): MichiPoint {
        val delta = target - anchor
        val distance = delta.length
        if (!distance.isFinite() || distance <= DEAD_ZONE || !seconds.isFinite()) return anchor
        val correction = delta * ((distance - DEAD_ZONE) / distance)
        if (correction.length <= .002f) return target - delta * (DEAD_ZONE / distance)
        val fraction = 1f - kotlin.math.exp(-14f * seconds.coerceIn(0f,.05f))
        return anchor + correction * fraction
    }
}
