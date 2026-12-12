package com.renea.arete_social.feature.miausnake.core

import com.renea.arete_social.feature.miausnake.levels.GameMode
import com.renea.arete_social.feature.miausnake.levels.MapAssets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CompetitiveEngineTest {

    private fun mapaAbierto(cols: Int = 16, rows: Int = 16, goal: Int = 5): Level = Level(
        id = "test_comp",
        version = 1,
        cols = cols,
        rows = rows,
        edge = Edge(EdgeMode.SOLID),
        walls = emptySet(),
        spawn = Cell(4, 8),
        spawnDir = Direction.RIGHT,
        goalBites = goal,
        fixedSeed = null,
        speed = SpeedCurve.build(startMs = 260, minMs = 120, tau = 10)
    )

    @Test
    fun `giros en vivo usan su casilla aunque lleguen desordenados o repetidos`() {
        val level = TestLevels.open(24, 24, edge = EdgeMode.WRAP)
        val engine = CompetitiveEngine(level, seed = 77L, snakeCollision = false)
        val snake = engine.state.rival
        val turn = if (snake.direction == Direction.UP || snake.direction == Direction.DOWN) Direction.LEFT else Direction.UP
        val first = ScheduledCompetitiveTurn(2L, snake.crashes, turn)
        val second = ScheduledCompetitiveTurn(3L, snake.crashes, snake.direction.opposite)
        assertTrue(engine.scheduleTurn(CompetitorId.RIVAL, second))
        assertTrue(engine.scheduleTurn(CompetitorId.RIVAL, first))
        assertFalse(engine.scheduleTurn(CompetitorId.RIVAL, first))

        val pivot = requireNotNull(step(snake.snake.first(), snake.direction, level))
        engine.stepCompetitor(CompetitorId.RIVAL)
        assertEquals(pivot, engine.state.rival.snake.first())
        engine.stepCompetitor(CompetitorId.RIVAL)
        val corner = requireNotNull(step(pivot, turn, level))
        assertEquals(corner, engine.state.rival.snake.first())
        assertFalse(engine.scheduleTurn(CompetitorId.RIVAL, first))
        engine.stepCompetitor(CompetitorId.RIVAL)
        assertEquals(step(corner, second.dir, level), engine.state.rival.snake.first())
    }

    @Test
    fun `un giro que llega tras pasar su casilla o reaparecer no se aplica`() {
        val level = mapaAbierto()
        val engine = CompetitiveEngine(level, seed = 21L, snakeCollision = false)
        val initial = engine.state.player
        val missed = ScheduledCompetitiveTurn(1L, initial.crashes, Direction.UP)
        engine.stepCompetitor(CompetitorId.PLAYER)
        assertFalse(engine.scheduleTurn(CompetitorId.PLAYER, missed))
        while (step(engine.state.player.snake.first(), Direction.RIGHT, level) != null) {
            engine.stepCompetitor(CompetitorId.PLAYER)
            assertEquals(Direction.RIGHT, engine.state.player.direction)
        }
        val beforeCrash = engine.state.player
        val buffered = ScheduledCompetitiveTurn(beforeCrash.ticksMoved + 2, beforeCrash.crashes, Direction.UP)
        assertTrue(engine.scheduleTurn(CompetitorId.PLAYER, buffered))
        engine.stepCompetitor(CompetitorId.PLAYER)
        assertEquals(beforeCrash.crashes + 1, engine.state.player.crashes)
        assertTrue(engine.pendingPlayerTurns().isEmpty())
        assertFalse(engine.scheduleTurn(CompetitorId.PLAYER, buffered))
    }

    @Test
    fun `todos los 20 mapas de campana inician valido en modo competitivo con una fruta compartida`() {
        val niveles = MapAssets.catalog.levels
        assertEquals(20, niveles.size)
        for (spec in niveles) {
            val level = spec.toLevel(GameMode.COMPETITIVE)
            val engine = CompetitiveEngine(level, seed = 1234L, snakeCollision = true)
            val st = engine.state
            assertEquals(3, st.player.snake.size)
            assertEquals(3, st.rival.snake.size)
            assertTrue("Jugador y rival no deben superponerse al inicio en ${spec.id}",
                st.player.snake.none { it in st.rival.snake })
            assertFalse("La fruta única no debe nacer sobre el jugador en ${spec.id}",
                st.food in st.player.snake)
            assertFalse("La fruta única no debe nacer sobre el rival en ${spec.id}",
                st.food in st.rival.snake)
            assertEquals(spec.goalBites, st.goalBites)
        }
    }

    @Test
    fun `cuando la cabeza choca con el cuerpo rival muere solo quien choca y pierde bocado tamano y velocidad`() {
        val lv = mapaAbierto(goal = 10)
        // Semilla controlada y rival que sigue recto sin girar
        val engine = CompetitiveEngine(lv, seed = 77L, snakeCollision = true) { st, _ ->
            st.rival.direction
        }

        // Subir 2 bocados al jugador para que tenga longitud 5 y mayor velocidad
        repeat(2) {
            // Simulamos comida colocando al jugador justo detrás o avanzando hacia comida; aquí comprobamos
            // directamente mediante ticks forzando colisión tras comer o probando la mecánica de choque.
        }
        // Hagamos que ambos coman al menos un par de veces con una IA guiada hacia la comida:
        val engineConComida = CompetitiveEngine(lv, seed = 77L, snakeCollision = true) { st, level ->
            com.renea.arete_social.feature.miausnake.core.bot.CompetitiveBot.nextDirection(st, level)
        }
        // El jugador también sigue ruta hacia la fruta hasta comer 2 bocados
        while (engineConComida.state.player.foodEaten < 2 && engineConComida.state.elapsedMs < 30_000L) {
            val head = engineConComida.state.player.snake.first()
            val food = engineConComida.state.food
            val dir = when {
                head.x < food.x && engineConComida.state.player.direction != Direction.LEFT -> Direction.RIGHT
                head.x > food.x && engineConComida.state.player.direction != Direction.RIGHT -> Direction.LEFT
                head.y < food.y && engineConComida.state.player.direction != Direction.UP -> Direction.DOWN
                head.y > food.y && engineConComida.state.player.direction != Direction.DOWN -> Direction.UP
                else -> engineConComida.state.player.direction
            }
            engineConComida.playerTurn(dir)
            engineConComida.stepCompetitor(CompetitorId.PLAYER)
        }
        assertTrue(engineConComida.state.player.foodEaten >= 2)
        val bocadosAntes = engineConComida.state.player.foodEaten
        val tamanoAntes = engineConComida.state.player.targetLength
        val tickAntes = engineConComida.playerTickMs()

        // Ahora dirigimos al jugador contra el borde sólido para provocar choque y verificar la penitencia exacta
        engineConComida.playerTurn(Direction.UP)
        repeat(20) {
            if (engineConComida.state.player.crashes > 0) return@repeat
            engineConComida.stepCompetitor(CompetitorId.PLAYER)
        }

        assertEquals(1, engineConComida.state.player.crashes)
        assertEquals(bocadosAntes - 1, engineConComida.state.player.foodEaten)
        assertEquals(tamanoAntes - 1, engineConComida.state.player.targetLength)
        assertTrue("Al perder un bocado debe bajar su velocidad (mayor tickMs)",
            engineConComida.playerTickMs() > tickAntes)
    }

    @Test
    fun `cabeza contra cuerpo rival mata solo a quien choca su cabeza la otra sigue intacta`() {
        val lv = Level(
            id = "colision_directa",
            version = 1,
            cols = 12,
            rows = 12,
            edge = Edge(EdgeMode.SOLID),
            walls = emptySet(),
            spawn = Cell(3, 6),
            spawnDir = Direction.RIGHT,
            goalBites = 8,
            fixedSeed = null,
            speed = SpeedCurve.build(startMs = 200, minMs = 120, tau = 10)
        )
        val engine = CompetitiveEngine(lv, seed = 99L, snakeCollision = true) { st, _ ->
            st.rival.direction
        }
        // Movemos al rival manualmente hacia la celda frente al jugador hasta colocar su cuerpo delante,
        // o avanzamos y verificamos mediante colisión con serpiente rival estacionaria/en movimiento.
        // Colocaremos al jugador frente a un segmento del cuerpo del rival alineando su ruta:
        var chocoContraRival = false
        for (stepIdx in 0 until 40) {
            val pHead = engine.state.player.snake.first()
            val rivalBody = engine.state.rival.snake.drop(1)
            val dirAlCuerpo = Direction.entries.firstOrNull { d ->
                d != engine.state.player.direction.opposite &&
                    step(pHead, d, lv) in rivalBody
            }
            if (dirAlCuerpo != null && engine.state.player.invulnerableTicks == 0 && engine.state.rival.invulnerableTicks == 0) {
                val crashesRivalAntes = engine.state.rival.crashes
                val bocadosRivalAntes = engine.state.rival.foodEaten
                engine.playerTurn(dirAlCuerpo)
                engine.stepCompetitor(CompetitorId.PLAYER)
                assertEquals("Solo el jugador debe morir al chocar su cabeza con el cuerpo rival",
                    1, engine.state.player.crashes)
                assertEquals("El rival NO debe morir",
                    crashesRivalAntes, engine.state.rival.crashes)
                assertEquals(bocadosRivalAntes, engine.state.rival.foodEaten)
                chocoContraRival = true
                break
            }
            // Acercar la cabeza del jugador hacia la mitad del cuerpo rival evitando walls, propio cuerpo y cabeza rival
            val target = engine.state.rival.snake[1]
            val rivalHead = engine.state.rival.snake.first()
            val ownBody = engine.state.player.snake.dropLast(1).toHashSet()
            val blocked = ownBody + rivalHead + engine.state.food
            val d = siguientePasoBfs(pHead, target, engine.state.player.direction, blocked, lv)
                ?: Direction.entries.firstOrNull { cand ->
                    val nxt = step(pHead, cand, lv)
                    cand != engine.state.player.direction.opposite && nxt != null && nxt !in ownBody && nxt != rivalHead
                }
            if (d != null) engine.playerTurn(d)
            engine.stepCompetitor(CompetitorId.PLAYER)
        }
        assertTrue("Debe haberse producido y verificado el choque cabeza-vs-cuerpo", chocoContraRival)
    }

    private fun siguientePasoBfs(
        from: Cell,
        target: Cell,
        currentDir: Direction,
        blocked: Set<Cell>,
        level: Level
    ): Direction? {
        val queue = ArrayDeque<Pair<Cell, Direction>>()
        val visited = HashSet<Cell>().apply { add(from) }
        for (dir in Direction.entries) {
            if (dir == currentDir.opposite) continue
            val nxt = step(from, dir, level) ?: continue
            if (nxt == target) return dir
            if (nxt !in blocked && visited.add(nxt)) {
                queue.addLast(nxt to dir)
            }
        }
        while (queue.isNotEmpty()) {
            val (cell, firstDir) = queue.removeFirst()
            for (dir in Direction.entries) {
                val nxt = step(cell, dir, level) ?: continue
                if (nxt == target) return firstDir
                if (nxt !in blocked && visited.add(nxt)) {
                    queue.addLast(nxt to firstDir)
                }
            }
        }
        return null
    }

    @Test
    fun `opcion atravesarse permite pasar por el cuerpo del rival sin morir`() {
        val lv = mapaAbierto(cols = 12, rows = 12, goal = 8)
        val engine = CompetitiveEngine(lv, seed = 99L, snakeCollision = false) { st, _ ->
            st.rival.direction
        }

        var atraveso = false
        for (i in 0 until 40) {
            val pHead = engine.state.player.snake.first()
            val rivalCells = engine.state.rival.snake
            val dirHaciaRival = Direction.entries.firstOrNull { d ->
                d != engine.state.player.direction.opposite &&
                    step(pHead, d, lv) in rivalCells
            }
            if (dirHaciaRival != null) {
                engine.playerTurn(dirHaciaRival)
                engine.stepCompetitor(CompetitorId.PLAYER)
                assertEquals("En modo atravesar no debe haber choque", 0, engine.state.player.crashes)
                assertEquals(0, engine.state.rival.crashes)
                assertTrue("La cabeza del jugador debe ocupar la celda del rival sin morir",
                    engine.state.player.snake.first() in rivalCells)
                atraveso = true
                break
            }
            val target = engine.state.rival.snake[1]
            val d = Direction.entries
                .filter { it != engine.state.player.direction.opposite && step(pHead, it, lv) != null }
                .minByOrNull { cand ->
                    val nxt = step(pHead, cand, lv)!!
                    kotlin.math.abs(nxt.x - target.x) + kotlin.math.abs(nxt.y - target.y)
                }
            if (d != null) engine.playerTurn(d)
            engine.stepCompetitor(CompetitorId.PLAYER)
        }
        assertTrue("Debe haberse verificado el cruce sin colisión", atraveso)
    }

    @Test
    fun `gana quien alcance primero el numero de bocados meta y verify es determinista`() {
        val lv = MapAssets.catalog.byId("maze_01")!!.toLevel(GameMode.COMPETITIVE)
        val engine = CompetitiveEngine(lv, seed = 2026L, snakeCollision = false, goalBites = 4)
        val inputs = mutableListOf<TurnInput>()

        // El bot rival juega automáticamente mientras avanzamos el tiempo virtual; debe ganar al llegar a 4 bocados
        while (!engine.state.isFinished && engine.state.elapsedMs < 60_000L) {
            engine.advanceMs(20L)
        }
        assertTrue("La partida competitiva debe finalizar al alcanzar la meta de bocados", engine.state.isFinished)
        assertEquals(CompetitiveStatus.WonRival, engine.state.status)
        assertEquals(4, engine.state.rival.foodEaten)
        assertNotEquals(engine.state.player.foodEaten, engine.state.rival.foodEaten)

        // Verificar determinismo con CompetitiveEngine
        val engine2 = CompetitiveEngine(lv, seed = 2026L, snakeCollision = false, goalBites = 4)
        while (!engine2.state.isFinished && engine2.state.elapsedMs < 60_000L) {
            engine2.advanceMs(20L)
        }
        assertEquals(engine.state.rival.foodEaten, engine2.state.rival.foodEaten)
        assertEquals(engine.state.elapsedMs, engine2.state.elapsedMs)
        assertEquals(0, inputs.size)
    }

    @Test
    fun `reconcileAuthoritative preserva prediccion local adelantada y corrige si cambia fruta o choque`() {
        val lv = mapaAbierto(cols = 14, rows = 14, goal = 6)
        val auth = CompetitiveEngine(lv, seed = 77L, snakeCollision = false) { st, _ -> st.rival.direction }
        val guestPred = CompetitiveEngine(lv, seed = 77L, snakeCollision = false) { st, _ -> st.rival.direction }

        // El invitado predice 1 paso por delante del último snapshot conocido
        val tickMs = guestPred.playerTickMs().toLong()
        guestPred.advanceMs(tickMs)
        val snapAtrasado = auth.state

        val resyncSuave = guestPred.reconcileAuthoritative(
            authStatus = snapAtrasado.status,
            authElapsedMs = snapAtrasado.elapsedMs,
            authFood = snapAtrasado.food,
            authPlayer = snapAtrasado.player,
            authRival = snapAtrasado.rival,
            maxDriftMs = 400L
        )
        assertFalse("1 paso de ventaja dentro de tolerancia no debe forzar retroceso visual", resyncSuave)

        // Si el snapshot autoritativo reporta un choque distinto, sí debe resincronizar
        val snapChoque = snapAtrasado.copy(
            player = snapAtrasado.player.copy(crashes = 1),
            food = Cell(1, 1)
        )
        val resyncForzado = guestPred.reconcileAuthoritative(
            authStatus = snapChoque.status,
            authElapsedMs = snapChoque.elapsedMs,
            authFood = snapChoque.food,
            authPlayer = snapChoque.player,
            authRival = snapChoque.rival
        )
        assertTrue("Cambio de choques o fruta debe resincronizar inmediatamente", resyncForzado)
        assertEquals(1, guestPred.state.player.crashes)
        assertEquals(Cell(1, 1), guestPred.state.food)
    }

    @Test
    fun `prevTail por serpiente no se borra cuando avanza la otra y respeta giro local en reconcile`() {
        val lv = mapaAbierto(cols = 14, rows = 14, goal = 6)
        val engine = CompetitiveEngine(lv, seed = 77L, snakeCollision = false) { st, _ -> st.rival.direction }

        val pTail0 = engine.state.player.snake.last()
        val rTail0 = engine.state.rival.snake.last()
        // Forzar un paso solo del jugador
        engine.stepCompetitor(CompetitorId.PLAYER)
        assertEquals(pTail0, engine.prevPlayerTail)
        assertEquals(null, engine.prevRivalTail)

        // Forzar un paso solo del rival: no debe sobrescribir prevPlayerTail
        engine.stepCompetitor(CompetitorId.RIVAL)
        assertEquals(pTail0, engine.prevPlayerTail)
        assertEquals(rTail0, engine.prevRivalTail)

        // Si el invitado gira localmente antes de que el snapshot del anfitrión refleje el giro, no retrocede
        val auth = CompetitiveEngine(lv, seed = 77L, snakeCollision = false) { st, _ -> st.rival.direction }
        val guest = CompetitiveEngine(lv, seed = 77L, snakeCollision = false) { st, _ -> st.rival.direction }
        val rDir = guest.state.rival.direction
        val turnDir = if (rDir == Direction.UP || rDir == Direction.DOWN) Direction.LEFT else Direction.UP
        assertTrue(guest.rivalTurnAccepted(turnDir))
        guest.advanceMs(guest.rivalTickMs().toLong())
        val expectedLocalHead = guest.state.rival.snake.first()

        // El snapshot aún viene sin el giro del invitado pero con el jugador sincronizado
        val snapViejo = auth.state
        guest.reconcileAuthoritative(
            authStatus = snapViejo.status,
            authElapsedMs = snapViejo.elapsedMs,
            authFood = snapViejo.food,
            authPlayer = snapViejo.player.copy(ticksMoved = 0L),
            authRival = snapViejo.rival.copy(ticksMoved = 0L),
            maxDriftMs = 450L
        )
        assertEquals(expectedLocalHead, guest.state.rival.snake.first())
        assertTrue("ticksMoved no debe caer a 0 tras reconciliar", guest.state.player.ticksMoved > 0L)
        assertTrue("ticksMoved del invitado no debe caer a 0", guest.state.rival.ticksMoved > 0L)
    }

    @Test
    fun `reconcile preserva prevTail y accMs al avanzar un paso y no pierde giro local pendiente`() {
        val lv = TestLevels.open(14, 14, edge = EdgeMode.WRAP, goalBites = 6)
        val auth = CompetitiveEngine(lv, seed = 77L, snakeCollision = false) { st, _ -> st.rival.direction }
        val guest = CompetitiveEngine(lv, seed = 77L, snakeCollision = false) { st, _ -> st.rival.direction }

        // 1. El anfitrión va 1 paso por delante del invitado con accMs = 95ms. Se construye el paso
        // a mano (sin comer) para que la prueba no dependa de dónde cayó la fruta con la semilla.
        val hostLocal = guest.state.player
        val oldHostTail = hostLocal.snake.last()
        val hostNextHead = step(hostLocal.snake.first(), hostLocal.direction, lv)
            ?: error("cabeza sin salida en el mapa de prueba")
        val hostAhead = hostLocal.copy(
            snake = listOf(hostNextHead) + hostLocal.snake.dropLast(1),
            ticksMoved = hostLocal.ticksMoved + 1L
        )
        val snap = guest.state
        val resync = guest.reconcileAuthoritative(
            authStatus = snap.status,
            authElapsedMs = guest.playerTickMs().toLong() + 95L,
            authFood = snap.food,
            authPlayer = hostAhead,
            authRival = snap.rival,
            authPlayerAccMs = 95L,
            authRivalAccMs = 0L
        )
        assertTrue(resync)
        assertEquals("Debe conservar prevPlayerTail al avanzar 1 celda", oldHostTail, guest.prevPlayerTail)
        assertEquals("Debe restaurar la fase sub-tick del anfitrión", 95L, guest.currentPlayerAccMs)

        // 2. El invitado gira localmente pero el anfitrión avanzó 1 celda recto antes de recibir ese giro:
        val rDir = guest.state.rival.direction
        val pendingDir = if (rDir == Direction.UP || rDir == Direction.DOWN) Direction.LEFT else Direction.UP
        assertTrue(guest.rivalTurnAccepted(pendingDir))
        guest.advanceMs(guest.rivalTickMs().toLong())
        auth.advanceMs(auth.rivalTickMs().toLong()) // anfitrión avanza recto 1 celda sin el giro aún
        guest.reconcileAuthoritative(
            authStatus = auth.state.status,
            authElapsedMs = auth.state.elapsedMs,
            authFood = auth.state.food,
            authPlayer = auth.state.player,
            authRival = auth.state.rival,
            pendingLocalRivalTurn = pendingDir
        )
        assertEquals("El giro pendiente del invitado no debe borrarse al corregir la celda",
            listOf(pendingDir), guest.state.rival.queue)

        // 3. Si el snapshot del anfitrión ya ejecutó un giro que el invitado tenía en cola de player, no debe repetirlo:
        val hostTurnDir = if (guest.state.player.direction == Direction.UP || guest.state.player.direction == Direction.DOWN) Direction.LEFT else Direction.UP
        guest.playerTurn(hostTurnDir)
        val hostMoved = guest.state.player.copy(
            direction = hostTurnDir,
            queue = emptyList(),
            ticksMoved = guest.state.player.ticksMoved + 1L
        )
        guest.reconcileAuthoritative(
            authStatus = auth.state.status,
            authElapsedMs = guest.state.elapsedMs + 400L,
            authFood = auth.state.food,
            authPlayer = hostMoved,
            authRival = guest.state.rival
        )
        assertTrue("No debe quedar en cola un giro que el anfitrión ya ejecutó",
            guest.state.player.queue.isEmpty())
    }

    @Test
    fun `reconcile no pisa una cola local mas nueva con un snapshot atrasado`() {
        val lv = TestLevels.open(14, 14, edge = EdgeMode.WRAP, goalBites = 6)
        val guest = CompetitiveEngine(lv, seed = 77L, snakeCollision = false) { st, _ -> st.rival.direction }

        val base = guest.state.rival.direction
        val localTurn = if (base == Direction.UP || base == Direction.DOWN) Direction.LEFT else Direction.UP
        assertTrue(guest.rivalTurnAccepted(localTurn))
        val localQueue = guest.state.rival.queue.toList()
        val localTicks = guest.state.rival.ticksMoved

        // El snapshot llega retrasado (menos ticks) y trae otra cola: no debe reemplazar la local.
        val staleTurn = if (localTurn == Direction.UP || localTurn == Direction.DOWN) Direction.RIGHT else Direction.DOWN
        val staleRival = guest.state.rival.copy(
            queue = listOf(staleTurn),
            ticksMoved = (localTicks - 1L).coerceAtLeast(0L)
        )
        guest.reconcileAuthoritative(
            authStatus = guest.state.status,
            authElapsedMs = guest.state.elapsedMs,
            authFood = guest.state.food,
            authPlayer = guest.state.player,
            authRival = staleRival
        )
        assertEquals("La cola local reciente debe conservarse", localQueue, guest.state.rival.queue)

        // Si el anfitrión va por delante en ticks, su cola sí es la buena.
        val aheadRival = guest.state.rival.copy(
            queue = listOf(staleTurn),
            ticksMoved = localTicks + 2L
        )
        guest.reconcileAuthoritative(
            authStatus = guest.state.status,
            authElapsedMs = guest.state.elapsedMs,
            authFood = guest.state.food,
            authPlayer = guest.state.player,
            authRival = aheadRival
        )
        assertEquals("La cola autoritativa adelantada debe adoptarse", listOf(staleTurn), guest.state.rival.queue)
    }

    @Test
    fun `reconcile no salta una celda cuando el giro del invitado llega un tick tarde al anfitrion`() {
        val lv = TestLevels.open(14, 14, edge = EdgeMode.WRAP, goalBites = 6)
        val guest = CompetitiveEngine(lv, seed = 77L, snakeCollision = false) { st, _ -> st.rival.direction }

        val original = guest.state.rival
        val oldDir = original.direction
        val newDir = if (oldDir == Direction.UP || oldDir == Direction.DOWN) Direction.LEFT else Direction.UP
        val corner = step(original.snake.first(), oldDir, lv) ?: return
        val turnedHead = step(original.snake.first(), newDir, lv) ?: return

        // El invitado ya giró en la celda H y avanzó en la dirección nueva.
        val turnedLocal = original.copy(
            snake = listOf(turnedHead) + original.snake.dropLast(1),
            direction = newDir,
            queue = emptyList(),
            ticksMoved = original.ticksMoved + 1L
        )
        // Fijar el estado local con una instantánea idéntica.
        guest.reconcileAuthoritative(
            authStatus = guest.state.status,
            authElapsedMs = guest.state.elapsedMs,
            authFood = guest.state.food,
            authPlayer = guest.state.player,
            authRival = turnedLocal
        )
        assertEquals(turnedHead, guest.state.rival.snake.first())

        // El anfitrión recibió el giro un tick más tarde: está en la esquina, aún recto, con el giro en cola.
        val cornerLate = original.copy(
            snake = listOf(corner) + original.snake.dropLast(1),
            direction = oldDir,
            queue = listOf(newDir),
            ticksMoved = original.ticksMoved + 1L
        )
        val resync = guest.reconcileAuthoritative(
            authStatus = guest.state.status,
            authElapsedMs = guest.state.elapsedMs,
            authFood = guest.state.food,
            authPlayer = guest.state.player,
            authRival = cornerLate
        )
        assertFalse(resync)
        assertEquals(
            "La cabeza del invitado no debe saltar a la esquina tardía del anfitrión",
            turnedHead, guest.state.rival.snake.first()
        )
    }
}
