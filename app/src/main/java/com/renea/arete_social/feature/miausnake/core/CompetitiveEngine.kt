package com.renea.arete_social.feature.miausnake.core

import com.renea.arete_social.feature.miausnake.core.bot.CompetitiveBot
import kotlin.math.abs
import kotlin.math.min

enum class CompetitorId { PLAYER, RIVAL }

enum class CompetitiveStatus { Running, Paused, WonPlayer, WonRival }

data class CompetitiveTurn(val tick: Long, val dir: Direction)

data class SnakeCompetitor(
    val snake: List<Cell>,
    val direction: Direction,
    val queue: List<Direction> = emptyList(),
    val foodEaten: Int = 0,
    val pendingGrowth: Int = 0,
    val score: Int = 0,
    val invulnerableTicks: Int = 0,
    val crashFlashTicks: Int = 0,
    val crashes: Int = 0,
    val ticksMoved: Long = 0L
) {
    val targetLength: Int get() = 3 + foodEaten
}

data class CompetitiveState(
    val player: SnakeCompetitor,
    val rival: SnakeCompetitor,
    val food: Cell,
    val goalBites: Int,
    val snakeCollision: Boolean,
    val elapsedMs: Long,
    val rng: Long,
    val status: CompetitiveStatus
) {
    val isFinished: Boolean get() = status == CompetitiveStatus.WonPlayer || status == CompetitiveStatus.WonRival
}

/**
 * Motor determinista de partida competitiva en el mismo tablero:
 * - Ambos competidores comparten el mismo mapa y compiten por una sola fruta a la vez.
 * - Cada serpiente avanza a su propia velocidad según sus bocados actuales ([SpeedCurve.tickMs]).
 * - Opción [snakeCollision]: si es true, cuando la cabeza de una serpiente choca contra el cuerpo
 *   de la otra, muere únicamente la que chocó su cabeza; si es false, pueden atravesarse libremente.
 * - Al chocar (pared, propio cuerpo o cuerpo rival), la serpiente que choca pierde 1 bocado (mín. 0)
 *   con su penalización correspondiente de tamaño (3 + bocados) y velocidad, y reaparece en zona segura.
 * - Gana la primera serpiente que alcance [goalBites] bocados.
 */
class CompetitiveEngine(
    val level: Level,
    val seed: Long,
    val snakeCollision: Boolean,
    val goalBites: Int = level.goalBites ?: DEFAULT_COMPETITIVE_GOAL_BITES,
    private val rivalDecision: (CompetitiveState, Level) -> Direction = { st, lv ->
        CompetitiveBot.nextDirection(st, lv)
    }
) {
    var state: CompetitiveState = crearEstadoInicial()
        private set

    private var playerAccMs: Long = 0L
    private var rivalAccMs: Long = 0L

    private fun crearEstadoInicial(): CompetitiveState {
        val playerSnake = List(3) { i ->
            level.wrap(Cell(level.spawn.x - level.spawnDir.dx * i, level.spawn.y - level.spawnDir.dy * i))
        }
        val (rivalSnake, rivalDir) = encontrarSpawnSeguro(
            prohibidas = playerSnake.toHashSet(),
            lejosDe = playerSnake.first(),
            preferido = null
        )
        val ocupadas = (playerSnake + rivalSnake).toHashSet()
        val (comida, rng) = spawnFood(
            level.floorCells.filter { it !in ocupadas },
            Xorshift64Star.seed(seed)
        )
        return CompetitiveState(
            player = SnakeCompetitor(snake = playerSnake, direction = level.spawnDir),
            rival = SnakeCompetitor(snake = rivalSnake, direction = rivalDir),
            food = requireNotNull(comida) { "mapa sin espacio para fruta compartida" },
            goalBites = goalBites.coerceAtLeast(1),
            snakeCollision = snakeCollision,
            elapsedMs = 0L,
            rng = rng,
            status = CompetitiveStatus.Running
        )
    }

    fun playerTurn(dir: Direction) {
        if (state.status != CompetitiveStatus.Running) return
        val p = state.player
        val nextQ = enqueue(p.queue, p.direction, dir)
        if (nextQ !== p.queue) state = state.copy(player = p.copy(queue = nextQ))
    }

    fun rivalTurn(dir: Direction) {
        if (state.status != CompetitiveStatus.Running) return
        val r = state.rival
        val nextQ = enqueue(r.queue, r.direction, dir)
        if (nextQ !== r.queue) state = state.copy(rival = r.copy(queue = nextQ))
    }

    fun pause() {
        if (state.status == CompetitiveStatus.Running) {
            state = state.copy(status = CompetitiveStatus.Paused)
        }
    }

    fun resume() {
        if (state.status == CompetitiveStatus.Paused) {
            state = state.copy(status = CompetitiveStatus.Running)
        }
    }

    /**
     * Reconcilia suavemente la simulación local del invitado con la instantánea autoritativa del anfitrión:
     * si ambas cabezas, fruta, bocados, choques y estado siguen alineados dentro de [maxDriftMs] (0..2 pasos
     * en la misma dirección), preserva la interpolación a 60 FPS sin saltos hacia atrás; de lo contrario
     * corrige al estado autoritativo exacto. Devuelve true si hubo resincronización forzada.
     */
    fun reconcileAuthoritative(
        authStatus: CompetitiveStatus,
        authElapsedMs: Long,
        authFood: Cell,
        authPlayer: SnakeCompetitor,
        authRival: SnakeCompetitor,
        maxDriftMs: Long = 220L
    ): Boolean {
        val local = state
        val metasCoinciden =
            local.status == authStatus &&
                local.food == authFood &&
                local.player.foodEaten == authPlayer.foodEaten &&
                local.rival.foodEaten == authRival.foodEaten &&
                local.player.crashes == authPlayer.crashes &&
                local.rival.crashes == authRival.crashes &&
                abs(local.elapsedMs - authElapsedMs) <= maxDriftMs

        if (metasCoinciden &&
            cabezaCercana(local.player, authPlayer) &&
            cabezaCercana(local.rival, authRival)
        ) {
            return false
        }

        val pNext = if (local.player.queue.isNotEmpty() &&
            authPlayer.crashes == local.player.crashes &&
            abs(local.elapsedMs - authElapsedMs) <= maxDriftMs
        ) {
            authPlayer.copy(queue = local.player.queue)
        } else {
            authPlayer
        }
        val rNext = if (local.rival.queue.isNotEmpty() &&
            authRival.crashes == local.rival.crashes &&
            abs(local.elapsedMs - authElapsedMs) <= maxDriftMs
        ) {
            authRival.copy(queue = local.rival.queue)
        } else {
            authRival
        }

        state = CompetitiveState(
            player = pNext,
            rival = rNext,
            food = authFood,
            goalBites = goalBites,
            snakeCollision = snakeCollision,
            elapsedMs = authElapsedMs,
            rng = local.rng,
            status = authStatus
        )
        playerAccMs = 0L
        rivalAccMs = 0L
        return true
    }

    private fun cabezaCercana(local: SnakeCompetitor, auth: SnakeCompetitor): Boolean {
        val lh = local.snake.firstOrNull() ?: return false
        val ah = auth.snake.firstOrNull() ?: return false
        if (lh == ah) return true
        // Tolerar hasta 2 pasos por delante en la predicción en la misma dirección que el snapshot
        var probe: Cell? = ah
        repeat(2) {
            val cur = probe ?: return false
            val nxt = step(cur, auth.direction, level) ?: return false
            if (nxt == lh) return true
            probe = nxt
        }
        return false
    }

    fun playerTickMs(): Int = level.speed.tickMs(state.player.foodEaten)
    fun rivalTickMs(): Int = level.speed.tickMs(state.rival.foodEaten)

    val playerAlpha: Float
        get() {
            val interval = playerTickMs().coerceAtLeast(1)
            return (playerAccMs.toFloat() / interval).coerceIn(0f, 1f)
        }

    val rivalAlpha: Float
        get() {
            val interval = rivalTickMs().coerceAtLeast(1)
            return (rivalAccMs.toFloat() / interval).coerceIn(0f, 1f)
        }

    /**
     * Avanza la simulación [dtMs] milisegundos ejecutando los ticks de cada serpiente en orden
     * cronológico exacto según sus respectivas velocidades.
     */
    fun advanceMs(dtMs: Long): List<CompetitorId> {
        if (dtMs <= 0L || state.status != CompetitiveStatus.Running) return emptyList()
        var restante = dtMs
        val avanzaron = ArrayList<CompetitorId>(4)

        while (restante > 0L && state.status == CompetitiveStatus.Running) {
            val pDur = playerTickMs().toLong()
            val rDur = rivalTickMs().toLong()
            val faltaP = (pDur - playerAccMs).coerceAtLeast(1L)
            val faltaR = (rDur - rivalAccMs).coerceAtLeast(1L)
            val salto = min(restante, min(faltaP, faltaR))

            playerAccMs += salto
            rivalAccMs += salto
            restante -= salto
            state = state.copy(elapsedMs = state.elapsedMs + salto)

            if (playerAccMs >= pDur && state.status == CompetitiveStatus.Running) {
                playerAccMs -= pDur
                stepCompetitor(CompetitorId.PLAYER)
                avanzaron.add(CompetitorId.PLAYER)
            }
            if (rivalAccMs >= rDur && state.status == CompetitiveStatus.Running) {
                rivalAccMs -= rDur
                val dirRival = rivalDecision(state, level)
                val r = state.rival
                if (dirRival != r.direction && dirRival != r.direction.opposite) {
                    state = state.copy(rival = r.copy(queue = listOf(dirRival)))
                }
                stepCompetitor(CompetitorId.RIVAL)
                avanzaron.add(CompetitorId.RIVAL)
            }
        }
        return avanzaron
    }

    /** Ejecuta un paso discreto para [actorId]. Útil también para pruebas unitarias directas. */
    fun stepCompetitor(actorId: CompetitorId) {
        if (state.status != CompetitiveStatus.Running) return
        val actor = if (actorId == CompetitorId.PLAYER) state.player else state.rival
        val other = if (actorId == CompetitorId.PLAYER) state.rival else state.player

        val dir = actor.queue.firstOrNull() ?: actor.direction
        val next = step(actor.snake.first(), dir, level)
        if (next == null) {
            aplicarChoque(actorId)
            return
        }

        val eats = next == state.food
        val crece = eats || actor.pendingGrowth > 0
        val cuerpoPropio = if (crece) actor.snake else actor.snake.dropLast(1)
        if (next in cuerpoPropio) {
            aplicarChoque(actorId)
            return
        }

        // Colisión entre serpientes (solo si está activada y ninguna tiene escudo de reaparición).
        if (state.snakeCollision && actor.invulnerableTicks == 0 && other.invulnerableTicks == 0) {
            if (next in other.snake) {
                // Muere únicamente quien choca su cabeza; la otra serpiente continúa intacta.
                aplicarChoque(actorId)
                return
            }
        }

        val nuevaSerpiente = listOf(next) + cuerpoPropio
        val nuevoPending = when {
            eats -> actor.pendingGrowth // crece por la fruta consumida (no consume pendingGrowth)
            actor.pendingGrowth > 0 -> actor.pendingGrowth - 1
            else -> 0
        }
        val nuevosBocados = actor.foodEaten + if (eats) 1 else 0
        val actualizado = actor.copy(
            snake = nuevaSerpiente,
            direction = dir,
            queue = actor.queue.drop(1),
            foodEaten = nuevosBocados,
            pendingGrowth = nuevoPending,
            score = nuevosBocados * 10,
            invulnerableTicks = (actor.invulnerableTicks - 1).coerceAtLeast(0),
            crashFlashTicks = (actor.crashFlashTicks - 1).coerceAtLeast(0),
            ticksMoved = actor.ticksMoved + 1L
        )

        var nuevoEstado = if (actorId == CompetitorId.PLAYER) {
            state.copy(player = actualizado)
        } else {
            state.copy(rival = actualizado)
        }

        if (eats) {
            if (nuevosBocados >= state.goalBites) {
                val ganador = if (actorId == CompetitorId.PLAYER) CompetitiveStatus.WonPlayer else CompetitiveStatus.WonRival
                state = nuevoEstado.copy(status = ganador)
                return
            }
            val ocupadas = (nuevoEstado.player.snake + nuevoEstado.rival.snake).toHashSet()
            val (nuevaFruta, nuevoRng) = spawnFood(
                level.floorCells.filter { it !in ocupadas },
                nuevoEstado.rng
            )
            nuevoEstado = if (nuevaFruta == null) {
                val ganador = if (actorId == CompetitorId.PLAYER) CompetitiveStatus.WonPlayer else CompetitiveStatus.WonRival
                nuevoEstado.copy(rng = nuevoRng, status = ganador)
            } else {
                nuevoEstado.copy(food = nuevaFruta, rng = nuevoRng)
            }
        }
        state = nuevoEstado
    }

    private fun aplicarChoque(actorId: CompetitorId) {
        val actor = if (actorId == CompetitorId.PLAYER) state.player else state.rival
        val other = if (actorId == CompetitorId.PLAYER) state.rival else state.player

        // Penitencia: pierde 1 bocado (mínimo 0), pierde tamaño (3 + bocados) y velocidad.
        val nuevosBocados = (actor.foodEaten - 1).coerceAtLeast(0)
        val prohibidas = (other.snake + state.food).toHashSet()
        val (nuevoCuerpo, nuevaDir) = encontrarSpawnSeguro(
            prohibidas = prohibidas,
            lejosDe = other.snake.first(),
            preferido = if (actorId == CompetitorId.PLAYER) level.spawn to level.spawnDir else null
        )

        val reaparecido = SnakeCompetitor(
            snake = nuevoCuerpo,
            direction = nuevaDir,
            queue = emptyList(),
            foodEaten = nuevosBocados,
            // Al reaparecer con 3 segmentos, despliega los `nuevosBocados` restantes al avanzar
            // sin atravesar paredes ni perder la penitencia exacta de tamaño (`3 + nuevosBocados`).
            pendingGrowth = nuevosBocados,
            score = nuevosBocados * 10,
            invulnerableTicks = INVULNERABLE_TICKS_RESPAWN,
            crashFlashTicks = CRASH_FLASH_TICKS,
            crashes = actor.crashes + 1,
            ticksMoved = actor.ticksMoved + 1L
        )

        if (actorId == CompetitorId.PLAYER) {
            playerAccMs = 0L
            state = state.copy(player = reaparecido)
        } else {
            rivalAccMs = 0L
            state = state.copy(rival = reaparecido)
        }
    }

    private fun encontrarSpawnSeguro(
        prohibidas: Set<Cell>,
        lejosDe: Cell,
        preferido: Pair<Cell, Direction>?
    ): Pair<List<Cell>, Direction> {
        if (preferido != null) {
            val (head, dir) = preferido
            val cand = construirCuerpo3(head, dir)
            if (cand != null && cand.none { it in prohibidas } && step(head, dir, level) != null) {
                return cand to dir
            }
        }

        // Ordenar celdas libres desde la más lejana al rival para dar espacio justo al reaparecer.
        val candidatas = level.floorCells.sortedByDescending { c -> distanciaMapa(c, lejosDe) }
        for (head in candidatas) {
            for (dir in Direction.entries) {
                val cand = construirCuerpo3(head, dir) ?: continue
                if (cand.any { it in prohibidas }) continue
                val siguiente = step(head, dir, level) ?: continue
                if (siguiente !in prohibidas) {
                    return cand to dir
                }
            }
        }
        // Respaldo si el mapa estuviera muy congestionado: cualquier 3 celdas válidas sin pared.
        for (head in candidatas) {
            for (dir in Direction.entries) {
                val cand = construirCuerpo3(head, dir) ?: continue
                return cand to dir
            }
        }
        error("mapa sin espacio para 3 segmentos")
    }

    private fun construirCuerpo3(head: Cell, dir: Direction): List<Cell>? {
        val c1 = stepBack(head, dir) ?: return null
        val c2 = stepBack(c1, dir) ?: return null
        val list = listOf(head, c1, c2)
        if (list.toSet().size != 3) return null
        if (list.any { level.isWall(it) }) return null
        return list
    }

    private fun stepBack(c: Cell, dir: Direction): Cell? {
        val opp = dir.opposite
        val n = Cell(c.x + opp.dx, c.y + opp.dy)
        if (level.inBounds(n)) return if (level.isWall(n)) null else n
        if (!level.edge.isOpen(opp.exitSide(), n)) return null
        val w = level.wrap(n)
        return if (level.isWall(w)) null else w
    }

    private fun distanciaMapa(a: Cell, b: Cell): Int {
        val dx = abs(a.x - b.x)
        val dy = abs(a.y - b.y)
        val wx = min(dx, level.cols - dx)
        val wy = min(dy, level.rows - dy)
        return wx + wy
    }

    companion object {
        const val DEFAULT_COMPETITIVE_GOAL_BITES = 12
        const val INVULNERABLE_TICKS_RESPAWN = 6
        const val CRASH_FLASH_TICKS = 6
        private const val VERIFY_STEP_MS = 20L

        /**
         * Re-simula de forma determinista una partida competitiva por pasos de tiempo [stepDurationsMs]
         * o turnos por tick del jugador para validar puntuación y victoria.
         */
        fun verify(
            level: Level,
            seed: Long,
            snakeCollision: Boolean,
            playerInputs: List<TurnInput>,
            reportedScore: Int,
            reportedBites: Int,
            reportedWon: Boolean
        ): Boolean {
            val engine = CompetitiveEngine(level, seed, snakeCollision)
            val inputsOrdenados = playerInputs.sortedBy { it.tick }
            var idx = 0
            val maxSimMs = 15 * 60 * 1000L
            while (!engine.state.isFinished && engine.state.elapsedMs < maxSimMs) {
                while (idx < inputsOrdenados.size && inputsOrdenados[idx].tick <= engine.state.player.ticksMoved) {
                    engine.playerTurn(inputsOrdenados[idx].dir)
                    idx++
                }
                engine.advanceMs(VERIFY_STEP_MS)
            }
            val st = engine.state
            val won = st.status == CompetitiveStatus.WonPlayer
            return st.isFinished &&
                st.player.score == reportedScore &&
                st.player.foodEaten == reportedBites &&
                won == reportedWon
        }
    }
}
