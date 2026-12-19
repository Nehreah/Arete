package com.renea.arete_social.feature.miausnake.core

import com.renea.arete_social.feature.miausnake.core.bot.CompetitiveBot
import kotlin.math.abs
import kotlin.math.min

enum class CompetitorId { PLAYER, RIVAL }

enum class CompetitiveStatus { Running, Paused, WonPlayer, WonRival }

data class CompetitiveTurn(val tick: Long, val dir: Direction)

/** Paso exacto (1 = primer movimiento) y reaparición a los que pertenece un giro en vivo. */
data class ScheduledCompetitiveTurn(val tick: Long, val crashes: Int, val dir: Direction) {
    companion object {
        const val MAX_AHEAD = 4L
    }
}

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
    minStepMs: Int = 0,
    private val rivalDecision: (CompetitiveState, Level) -> Direction = { st, lv ->
        CompetitiveBot.nextDirection(st, lv)
    }
) {
    var state: CompetitiveState = crearEstadoInicial()
        private set

    var prevPlayerTail: Cell? = null
        private set
    var prevRivalTail: Cell? = null
        private set

    private var playerAccMs: Long = 0L
    private var rivalAccMs: Long = 0L
    private var minStepMs: Int = minStepMs
    private val scheduledPlayerTurns = sortedMapOf<Long, ScheduledCompetitiveTurn>()
    private val scheduledRivalTurns = sortedMapOf<Long, ScheduledCompetitiveTurn>()

    val currentPlayerAccMs: Long get() = playerAccMs
    val currentRivalAccMs: Long get() = rivalAccMs

    fun increaseMinimumStepMs(stepMs: Int) {
        minStepMs = maxOf(minStepMs, stepMs)
    }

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
        playerTurnAccepted(dir)
    }

    fun playerTurnAccepted(dir: Direction): Boolean {
        if (state.status != CompetitiveStatus.Running) return false
        val p = state.player
        val nextQ = enqueue(p.queue, p.direction, dir)
        if (nextQ !== p.queue) {
            state = state.copy(player = p.copy(queue = nextQ))
            return true
        }
        return false
    }

    fun rivalTurn(dir: Direction) {
        rivalTurnAccepted(dir)
    }

    fun rivalTurnAccepted(dir: Direction): Boolean {
        if (state.status != CompetitiveStatus.Running) return false
        val r = state.rival
        val nextQ = enqueue(r.queue, r.direction, dir)
        if (nextQ !== r.queue) {
            state = state.copy(rival = r.copy(queue = nextQ))
            return true
        }
        return false
    }

    fun pendingPlayerTurns(): List<ScheduledCompetitiveTurn> = scheduledPlayerTurns.values.toList()

    fun scheduleTurn(actorId: CompetitorId, turn: ScheduledCompetitiveTurn): Boolean {
        if (state.status != CompetitiveStatus.Running) return false
        val actor = if (actorId == CompetitorId.PLAYER) state.player else state.rival
        if (turn.crashes != actor.crashes ||
            turn.tick <= actor.ticksMoved || turn.tick - actor.ticksMoved > ScheduledCompetitiveTurn.MAX_AHEAD
        ) return false
        val turns = if (actorId == CompetitorId.PLAYER) scheduledPlayerTurns else scheduledRivalTurns
        return turns.putIfAbsent(turn.tick, turn) == null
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
     * en la misma dirección o tras un giro local pendiente), preserva la interpolación a 60 FPS sin saltos;
     * si solo una serpiente divergió, resincroniza únicamente esa serpiente sin interrumpir la otra.
     *
     * [pendingLocalRivalTurn] es el último giro que el invitado ya aplicó en local y aún no ha visto
     * ejecutado en el anfitrión. Mientras siga pendiente y no cambien bocados/choques/fruta, se conserva
     * la serpiente local aunque el snapshot vaya uno o dos pasos por detrás: así el giro no se deshace.
     *
     * Devuelve true si hubo actualización autoritativa.
     */
    fun reconcileAuthoritative(
        authStatus: CompetitiveStatus,
        authElapsedMs: Long,
        authFood: Cell,
        authPlayer: SnakeCompetitor,
        authRival: SnakeCompetitor,
        maxDriftMs: Long = 320L,
        authPlayerAccMs: Long = -1L,
        authRivalAccMs: Long = -1L,
        pendingLocalRivalTurn: Direction? = null
    ): Boolean {
        val local = state
        val statusChanged = local.status != authStatus || authStatus != CompetitiveStatus.Running
        val foodChanged = local.food != authFood
        val playerMetaChanged = local.player.foodEaten != authPlayer.foodEaten ||
            local.player.crashes != authPlayer.crashes
        val rivalMetaChanged = local.rival.foodEaten != authRival.foodEaten ||
            local.rival.crashes != authRival.crashes
        val withinDrift = abs(local.elapsedMs - authElapsedMs) <= maxDriftMs

        if (statusChanged) {
            val pNext = authPlayer.copy(ticksMoved = preserveTicks(authPlayer, local.player, authElapsedMs))
            val rNext = authRival.copy(ticksMoved = preserveTicks(authRival, local.rival, authElapsedMs))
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
            playerAccMs = clampedAuthAcc(authPlayerAccMs, pNext.foodEaten)
            rivalAccMs = clampedAuthAcc(authRivalAccMs, rNext.foodEaten)
            prevPlayerTail = null
            prevRivalTail = null
            return true
        }

        val playerAligned = cabezaCercana(local.player, authPlayer, withinDrift)
        val rivalAligned = cabezaCercana(
            local.rival,
            authRival,
            withinDrift,
            // Si aún hay un giro local sin confirmar, hay que mantener la rama de reconciliación
            // que re-encola el giro para reenviarlo; la tolerancia de esquina tardía solo aplica
            // cuando el anfitrión ya ejecutó el giro y lo que se evita es el salto visual.
            allowLateCorner = pendingLocalRivalTurn == null
        )

        // El invitado manda sobre SU PROPIA serpiente (predicción local). Mientras haya un giro
        // local sin confirmar y el anfitrión no reporte un choque/bocado distinto, no se revierte
        // su posición aunque el snapshot vaya un paso por detrás: si no, cada giro enviado con la
        // latencia justa hacía que la serpiente retrocediera una celda y volviera a girar ("rubber
        // banding"). El anfitrión sigue siendo autoridad para fruta, choques y fin de partida.
        val keepLocalRival = pendingLocalRivalTurn != null &&
            !rivalMetaChanged &&
            !foodChanged &&
            authRival.crashes == local.rival.crashes

        val replacePlayer = playerMetaChanged || !withinDrift || !playerAligned
        val replaceRival = !keepLocalRival && (rivalMetaChanged || !withinDrift || !rivalAligned)

        if (!foodChanged && !replacePlayer && !replaceRival) {
            var synced = local
            if (authElapsedMs > synced.elapsedMs) {
                synced = synced.copy(elapsedMs = authElapsedMs)
            }
            // La cola del snapshot tiene ~1 latencia de retraso. Solo se adopta si el anfitrión va
            // por delante (más ticks) o si aquí no hay nada encolado; si no, pisaría un giro recién
            // hecho y la serpiente volvería a la celda anterior.
            if (authPlayer.snake == synced.player.snake &&
                authPlayer.queue.isNotEmpty() &&
                authPlayer.queue != synced.player.queue &&
                (synced.player.queue.isEmpty() || authPlayer.ticksMoved > synced.player.ticksMoved)
            ) {
                synced = synced.copy(player = synced.player.copy(queue = authPlayer.queue))
            }
            if (authRival.snake == synced.rival.snake &&
                authRival.queue.isNotEmpty() &&
                authRival.queue != synced.rival.queue &&
                (synced.rival.queue.isEmpty() || authRival.ticksMoved > synced.rival.ticksMoved)
            ) {
                synced = synced.copy(rival = synced.rival.copy(queue = authRival.queue))
            }
            if (authPlayer.snake == synced.player.snake && authPlayerAccMs >= 0L) {
                val maxP = (level.speed.tickMs(synced.player.foodEaten).toLong() - 1L).coerceAtLeast(0L)
                val targetP = authPlayerAccMs.coerceIn(0L, maxP)
                if (abs(playerAccMs - targetP) > 45L) {
                    playerAccMs = (playerAccMs + targetP) / 2L
                }
            }
            if (authRival.snake == synced.rival.snake && authRivalAccMs >= 0L) {
                val maxR = (level.speed.tickMs(synced.rival.foodEaten).toLong() - 1L).coerceAtLeast(0L)
                val targetR = authRivalAccMs.coerceIn(0L, maxR)
                if (abs(rivalAccMs - targetR) > 45L) {
                    rivalAccMs = (rivalAccMs + targetR) / 2L
                }
            }
            if (synced !== local) state = synced
            return false
        }

        val nextElapsed = if (withinDrift) maxOf(local.elapsedMs, authElapsedMs) else authElapsedMs
        val elapsedAhead = (nextElapsed - authElapsedMs).coerceAtLeast(0L)

        val pNext = if (replacePlayer) {
            val q = when {
                authPlayer.queue.isNotEmpty() -> authPlayer.queue
                local.player.queue.isNotEmpty() &&
                    authPlayer.crashes == local.player.crashes &&
                    withinDrift &&
                    local.player.ticksMoved >= authPlayer.ticksMoved &&
                    local.player.queue.firstOrNull() != authPlayer.direction -> local.player.queue
                else -> emptyList()
            }
            authPlayer.copy(
                queue = q,
                ticksMoved = preserveTicks(authPlayer, local.player, authElapsedMs)
            )
        } else {
            local.player
        }

        val rNext = if (replaceRival) {
            var q = when {
                authRival.queue.isNotEmpty() -> authRival.queue
                local.rival.queue.isNotEmpty() &&
                    authRival.crashes == local.rival.crashes &&
                    withinDrift &&
                    local.rival.queue.firstOrNull() != authRival.direction -> local.rival.queue
                else -> emptyList()
            }
            if (pendingLocalRivalTurn != null &&
                authRival.crashes == local.rival.crashes &&
                pendingLocalRivalTurn != authRival.direction &&
                pendingLocalRivalTurn != authRival.direction.opposite &&
                q.lastOrNull() != pendingLocalRivalTurn
            ) {
                q = enqueue(q, authRival.direction, pendingLocalRivalTurn)
            }
            authRival.copy(
                queue = q,
                ticksMoved = preserveTicks(authRival, local.rival, authElapsedMs)
            )
        } else {
            local.rival
        }

        state = CompetitiveState(
            player = pNext,
            rival = rNext,
            food = authFood,
            goalBites = goalBites,
            snakeCollision = snakeCollision,
            elapsedMs = nextElapsed,
            rng = local.rng,
            status = authStatus
        )

        if (replacePlayer) {
            val (nextPrev, nextAcc) = reconcileMotion(
                local = local.player,
                auth = pNext,
                currentPrevTail = prevPlayerTail,
                currentAccMs = playerAccMs,
                authAccMs = authPlayerAccMs,
                elapsedAhead = elapsedAhead,
                withinDrift = withinDrift
            )
            prevPlayerTail = nextPrev
            playerAccMs = nextAcc
        }
        if (replaceRival) {
            val (nextPrev, nextAcc) = reconcileMotion(
                local = local.rival,
                auth = rNext,
                currentPrevTail = prevRivalTail,
                currentAccMs = rivalAccMs,
                authAccMs = authRivalAccMs,
                elapsedAhead = elapsedAhead,
                withinDrift = withinDrift
            )
            prevRivalTail = nextPrev
            rivalAccMs = nextAcc
        }
        return true
    }

    private fun clampedAuthAcc(authAccMs: Long, foodEaten: Int): Long {
        if (authAccMs < 0L) return 0L
        val maxAcc = (level.speed.tickMs(foodEaten).toLong() - 1L).coerceAtLeast(0L)
        return authAccMs.coerceIn(0L, maxAcc)
    }

    private fun reconcileMotion(
        local: SnakeCompetitor,
        auth: SnakeCompetitor,
        currentPrevTail: Cell?,
        currentAccMs: Long,
        authAccMs: Long,
        elapsedAhead: Long,
        withinDrift: Boolean
    ): Pair<Cell?, Long> {
        val sameCells = auth.snake == local.snake && auth.crashes == local.crashes
        val maxAcc = (level.speed.tickMs(auth.foodEaten).toLong() - 1L).coerceAtLeast(0L)
        if (sameCells) {
            val nextAcc = if (authAccMs >= 0L) {
                val target = authAccMs.coerceIn(0L, maxAcc)
                if (abs(currentAccMs - target) > 45L) (currentAccMs + target) / 2L else currentAccMs
            } else {
                currentAccMs
            }
            return currentPrevTail to nextAcc
        }
        val oneStepForward = auth.crashes == local.crashes &&
            auth.snake.size == local.snake.size &&
            auth.snake.size >= 2 &&
            auth.snake.drop(1) == local.snake.dropLast(1)
        val nextPrev = if (oneStepForward) local.snake.lastOrNull() else null
        val nextAcc = if (authAccMs >= 0L) {
            val delta = if (withinDrift) (elapsedAhead / 2L).coerceIn(0L, maxAcc / 2L) else 0L
            (authAccMs + delta).coerceIn(0L, maxAcc)
        } else {
            0L
        }
        return nextPrev to nextAcc
    }

    private fun preserveTicks(
        auth: SnakeCompetitor,
        local: SnakeCompetitor,
        authElapsedMs: Long
    ): Long = maxOf(auth.ticksMoved, local.ticksMoved, if (authElapsedMs > 0L) 1L else 0L)

    private fun cabezaCercana(
        local: SnakeCompetitor,
        auth: SnakeCompetitor,
        withinDrift: Boolean,
        allowLateCorner: Boolean = true
    ): Boolean {
        val lh = local.snake.firstOrNull() ?: return false
        val ah = auth.snake.firstOrNull() ?: return false
        if (lh == ah) return true
        // Tolerar hasta 2 pasos por delante en la predicción en la misma dirección que el snapshot
        var probe: Cell? = ah
        repeat(2) {
            val cur = probe ?: return@repeat
            val nxt = step(cur, auth.direction, level) ?: return@repeat
            if (nxt == lh) return true
            probe = nxt
        }
        // Tolerar giro local reciente ya aplicado en predicción antes de que llegue el snapshot confirmado
        if (withinDrift && local.direction != auth.direction && local.direction != auth.direction.opposite) {
            val turnImmediate = step(ah, local.direction, level)
            if (turnImmediate == lh) return true
            if (turnImmediate != null && step(turnImmediate, local.direction, level) == lh) return true
            val stepAuth = step(ah, auth.direction, level)
            if (stepAuth != null && step(stepAuth, local.direction, level) == lh) return true
            // La serpiente local giró UNA celda antes que el anfitrión (su giro llegó un tick tarde
            // al anfitrión). Sin esto, al confirmarse el giro se adoptaba la esquina del anfitrión
            // una celda más adelante y el invitado veía su propio giro «saltar» una casilla.
            if (allowLateCorner) {
                val beforeAuthHead = step(ah, auth.direction.opposite, level)
                if (beforeAuthHead != null && step(beforeAuthHead, local.direction, level) == lh) return true
            }
        }
        return false
    }

    fun playerTickMs(): Int = level.speed.tickMs(state.player.foodEaten).coerceAtLeast(minStepMs)
    fun rivalTickMs(): Int = level.speed.tickMs(state.rival.foodEaten).coerceAtLeast(minStepMs)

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
        val oldTail = actor.snake.lastOrNull()

        val turns = if (actorId == CompetitorId.PLAYER) scheduledPlayerTurns else scheduledRivalTurns
        val scheduled = turns.remove(actor.ticksMoved + 1)
        val dir = scheduled?.dir?.takeUnless { it == actor.direction.opposite }
            ?: actor.queue.firstOrNull() ?: actor.direction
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

        if (actorId == CompetitorId.PLAYER) {
            prevPlayerTail = oldTail
        } else {
            prevRivalTail = oldTail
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
        val turns = if (actorId == CompetitorId.PLAYER) scheduledPlayerTurns else scheduledRivalTurns
        turns.clear()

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
            prevPlayerTail = null
            state = state.copy(player = reaparecido)
        } else {
            rivalAccMs = 0L
            prevRivalTail = null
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
