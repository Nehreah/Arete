package com.renea.arete_social.gui.tamagotchi

import com.renea.arete_social.feature.tamagotchi.brain.*
import kotlin.random.Random
import java.io.File

fun main(args: Array<String>) {
    var checks = 0
    fun verify(value: Boolean) { check(value) { "Fallo en comprobación ${checks + 1}" }; checks++ }
    val healthy = MichiNeeds(90, 90, 90, 90, 90, 100, false)
    val nav = HabitatNavigation(12, 12, IntArray(144).apply { for (y in 0..8) this[y * 12 + 6] = 1 })
    val props = listOf(BrainProp("bowl", 3, 3, 2), BrainProp("fountain", 2, 5, 1),
        BrainProp("bed", 4, 6, 1), BrainProp("terminal", 2, 2, 1), BrainProp("scratch", 4, 4, 1),
        BrainProp("medical_station", 4, 5, 1), BrainProp("snake_tunnel", 3, 7, 1))
    val blocked = setOf(HabitatCell(5, 4), HabitatCell(5, 5))
    val start = HabitatCell(3, 4)
    val targets = nav.brainTargets(start, blocked, props)
    for (t in targets) {
        val c = HabitatCell(t.x, t.y)
        verify(c !in blocked); verify(nav.walkable(c)); verify(nav.route(start, c).size == t.distance + 1)
        verify(t.distance in 0..5)
    }
    verify(targets.none { it.objectX == 3 && it.objectY == 7 })
    val p = MichiPerception(healthy, targets, true, false, 100000)
    val empty = MichiBrainMemory()
    val needs = listOf(healthy.copy(hydration = 0) to MichiNeed.WATER, healthy.copy(hunger = 0) to MichiNeed.FOOD,
        healthy.copy(energy = 0) to MichiNeed.ENERGY, healthy.copy(hygiene = 0) to MichiNeed.HYGIENE,
        healthy.copy(happiness = 0) to MichiNeed.PLAY, healthy.copy(sick = true, hydration = 0) to MichiNeed.HEALTH)
    val actions = mutableSetOf<MichiAction>()
    repeat(500) { seed ->
        val r = Random(seed)
        verify(MichiBrain.decide(p.copy(available = false), empty, r) == null)
        verify(MichiBrain.decide(p.copy(nowMs = -1), empty, r) == null)
        val d = checkNotNull(MichiBrain.decide(p, empty, Random(seed)))
        verify(d == MichiBrain.decide(p, empty, Random(seed)))
        actions.add(d.action)
        verify(d.target == null || d.target in targets)
        verify(MichiActionExecutor.permits(d, p.nowMs, true, true))
        verify(!MichiActionExecutor.permits(d, p.nowMs, false, true))
        verify(!MichiActionExecutor.permits(d, d.expiresAt, true, true))
        if (d.target != null) verify(!MichiActionExecutor.permits(d, p.nowMs, true, false))
        val done = empty.completed(d, p.nowMs, true)
        verify(MichiBrain.decide(p.copy(nowMs = p.nowMs + 4499), done, r) == null)
        val later = checkNotNull(MichiBrain.decide(p.copy(nowMs = p.nowMs + 4500), done, r))
        verify(later.thought == null)
        for ((n, need) in needs) {
            val q = checkNotNull(MichiBrain.decide(p.copy(needs = n), empty, r))
            verify(q.reason == need); verify(q.thought == need.thought)
            verify(q.target == null || q.target.objectKind.need == need)
            verify(q.action == if (need == MichiNeed.ENERGY) MichiAction.REST else MichiAction.SEEK_CARE)
            val unavailable = checkNotNull(MichiBrain.decide(p.copy(needs = n, targets = emptyList()), empty, r))
            verify(unavailable.target == null)
        }
        val night = checkNotNull(MichiBrain.decide(p.copy(needs = healthy.copy(energy = 50), night = true), empty, r))
        verify(night.action == MichiAction.REST)
        verify(night.target?.objectKind == MichiObject.BED)
        val severe = checkNotNull(MichiBrain.decide(p.copy(needs = healthy.copy(health = 10)), empty, r))
        verify(severe.action == MichiAction.PAUSE)
    }
    verify(actions.containsAll(listOf(MichiAction.PAUSE, MichiAction.EXPLORE, MichiAction.OBSERVE)))
    var memory = empty
    for (i in 0..15) memory = memory.completed(MichiDecision(MichiAction.EXPLORE, MichiTarget(i, 0, 2), null, null, 10, 1000, 1400), i.toLong(), false)
    verify(memory.recent.size == 6); verify(memory.recent.first() == (10 to 0))
    val syntheticChecks = checks
    var rooms = 0
    var origins = 0
    for (line in File(args.single()).readLines()) {
        val fields = line.split('\t')
        val w = fields[1].toInt(); val h = fields[2].toInt()
        val mapNav = HabitatNavigation(w, h, fields[3].map { it.digitToInt() }.toIntArray())
        val doors = fields[4].split(';').filter { it.isNotEmpty() }.map { v ->
            val c = v.split(','); HabitatCell(c[0].toInt(), c[1].toInt()) }.toSet()
        val objects = fields[5].split(';').filter { it.isNotEmpty() }.map { v ->
            val c = v.split(','); BrainProp(c[0], c[1].toInt(), c[2].toInt(), c[3].toInt()) }
        rooms++
        for (y in 0 until h) for (x in 0 until w) {
            val origin = HabitatCell(x,y)
            if (!mapNav.walkable(origin)) continue
            origins++
            val candidates = mapNav.brainTargets(origin, doors, objects)
            val distances = mapNav.distances(origin, 5)
            for (t in candidates) {
                val c = HabitatCell(t.x,t.y)
                verify(c !in doors && mapNav.walkable(c))
                verify(distances[c] == t.distance)
                verify(t.objectKind != MichiObject.FLOOR || t.distance in 2..5)
            }
            for ((index, n) in (listOf(healthy) + needs.map { it.first }).withIndex()) {
                val decision = checkNotNull(MichiBrain.decide(p.copy(needs = n, targets = candidates), empty, Random(index)))
                verify(decision.target == null || decision.target in candidates)
                verify(decision.target == null || HabitatCell(decision.target.x,decision.target.y) !in doors)
            }
        }
    }
    println("Fase 06: $checks comprobaciones superadas ($syntheticChecks sintéticas, ${checks - syntheticChecks} en $rooms mapas, $origins orígenes)")
}
