package com.renea.arete_social.feature.miausnake.core.bot

import com.renea.arete_social.feature.miausnake.core.Cell
import com.renea.arete_social.feature.miausnake.core.CompetitiveState
import com.renea.arete_social.feature.miausnake.core.Direction
import com.renea.arete_social.feature.miausnake.core.Level
import com.renea.arete_social.feature.miausnake.core.step

/**
 * Bot rival determinista para el Modo Competitivo.
 * Compite por la fruta compartida usando BFS:
 * - Si [CompetitiveState.snakeCollision] está activo (y ninguna serpiente está en escudo de
 *   reaparición), esquiva el cuerpo de la serpiente rival y prioriza rutas seguras sin encerrarse.
 * - Si pueden atravesarse, corre directamente por la ruta más corta segura hacia la fruta.
 */
object CompetitiveBot {
    private class Move(val dir: Direction, val cell: Cell)

    fun nextDirection(state: CompetitiveState, level: Level): Direction {
        val rival = state.rival
        val head = rival.snake.first()
        val back = rival.direction.opposite

        val selfBlocked = if (rival.pendingGrowth > 0) {
            rival.snake.toHashSet()
        } else {
            rival.snake.dropLast(1).toHashSet()
        }

        val avoidPlayer = state.snakeCollision &&
            rival.invulnerableTicks == 0 &&
            state.player.invulnerableTicks == 0

        val blocked = HashSet<Cell>(selfBlocked.size + state.player.snake.size)
        blocked.addAll(selfBlocked)
        if (avoidPlayer) {
            blocked.addAll(state.player.snake)
        }

        val path = shortestPath(head, state.food, level, blocked, back)
        if (path != null && path.isNotEmpty()) {
            val after = (path.map { it.cell }.reversed() + rival.snake).take(rival.snake.size + 1)
            if (canReachTail(after, level, if (avoidPlayer) state.player.snake.toHashSet() else emptySet())) {
                return path.first().dir
            }
        }

        var best: Direction? = null
        var bestSafe = false
        var bestArea = -1
        for (d in Direction.entries) {
            if (d == back) continue
            val n = step(head, d, level) ?: continue
            if (n in blocked) continue
            val moved = if (rival.pendingGrowth > 0) listOf(n) + rival.snake else listOf(n) + rival.snake.dropLast(1)
            val tailReachable = canReachTail(moved, level, if (avoidPlayer) state.player.snake.toHashSet() else emptySet())
            val freeArea = area(n, level, blocked + n)
            val better = best == null ||
                (tailReachable && !bestSafe) ||
                (tailReachable == bestSafe && freeArea > bestArea)
            if (better) {
                best = d
                bestSafe = tailReachable
                bestArea = freeArea
            }
        }
        if (best != null) return best

        // Si evitar al rival bloquea todas las salidas, al menos evitar paredes/cuerpo propio.
        if (avoidPlayer) {
            for (d in Direction.entries) {
                if (d == back) continue
                val n = step(head, d, level) ?: continue
                if (n !in selfBlocked) return d
            }
        }
        return rival.direction
    }

    private fun shortestPath(
        start: Cell,
        goal: Cell,
        level: Level,
        blocked: Set<Cell>,
        forbiddenFirst: Direction
    ): List<Move>? {
        val parent = HashMap<Cell, Pair<Cell, Direction>>()
        val seen = HashSet<Cell>()
        seen.add(start)
        val queue = ArrayDeque<Cell>()
        queue.addLast(start)
        while (queue.isNotEmpty()) {
            val c = queue.removeFirst()
            if (c == goal) break
            for (d in Direction.entries) {
                if (c == start && d == forbiddenFirst) continue
                val n = step(c, d, level) ?: continue
                if (n in seen || n in blocked) continue
                seen.add(n)
                parent[n] = c to d
                queue.addLast(n)
            }
        }
        if (goal !in seen) return null
        val path = ArrayList<Move>()
        var c = goal
        while (c != start) {
            val (p, d) = parent.getValue(c)
            path.add(Move(d, c))
            c = p
        }
        path.reverse()
        return path
    }

    private fun canReachTail(snake: List<Cell>, level: Level, extraBlocked: Set<Cell>): Boolean {
        val head = snake.first()
        val tail = snake.last()
        val body = HashSet<Cell>(snake.size + extraBlocked.size)
        body.addAll(snake.dropLast(1))
        body.addAll(extraBlocked)
        val seen = HashSet<Cell>()
        seen.add(head)
        val queue = ArrayDeque<Cell>()
        queue.addLast(head)
        while (queue.isNotEmpty()) {
            val c = queue.removeFirst()
            for (d in Direction.entries) {
                val n = step(c, d, level) ?: continue
                if (n == tail) return true
                if (n in body || n in seen) continue
                seen.add(n)
                queue.addLast(n)
            }
        }
        return false
    }

    private fun area(start: Cell, level: Level, blocked: Set<Cell>): Int {
        val seen = HashSet<Cell>()
        seen.add(start)
        val queue = ArrayDeque<Cell>()
        queue.addLast(start)
        while (queue.isNotEmpty()) {
            val c = queue.removeFirst()
            for (d in Direction.entries) {
                val n = step(c, d, level) ?: continue
                if (n in blocked || n in seen) continue
                seen.add(n)
                queue.addLast(n)
            }
        }
        return seen.size
    }
}
