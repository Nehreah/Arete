package com.renea.arete_social.feature.tamagotchi.brain

import kotlin.random.Random

/** All actions here are visual. No inventory, care tickets, network or rewards. */
internal enum class MichiAction { PAUSE, EXPLORE, OBSERVE, SEEK_CARE, REST }
internal enum class MichiNeed(val thought: String) {
    HEALTH("Necesito reparación"), WATER("Tengo sed"), FOOD("Tengo hambre"),
    ENERGY("Tengo sueño"), HYGIENE("Necesito analizarme"), PLAY("Quiero jugar")
}
internal enum class MichiObject(val need: MichiNeed?) {
    FLOOR(null), BOWL(MichiNeed.FOOD), FOUNTAIN(MichiNeed.WATER), BED(MichiNeed.ENERGY),
    TERMINAL(MichiNeed.HYGIENE), SCRATCH(MichiNeed.PLAY), MEDICAL(MichiNeed.HEALTH),
    OTHER(null)
}
internal data class MichiTarget(val x: Int, val y: Int, val distance: Int,
    val objectKind: MichiObject = MichiObject.FLOOR, val objectX: Int? = null, val objectY: Int? = null)
internal data class MichiNeeds(val hunger: Int, val hydration: Int, val energy: Int,
    val happiness: Int, val hygiene: Int, val health: Int, val sick: Boolean)
internal data class MichiPerception(val needs: MichiNeeds, val targets: List<MichiTarget>,
    val available: Boolean, val night: Boolean, val nowMs: Long,
    val style: MichiStyle? = null, val preferences: MichiPreferences = MichiPreferences(),
    val wallTimeMs: Long = 0L, val thoughtFrequency: MichiThoughtFrequency = MichiThoughtFrequency.NORMAL,
    val routine: MichiRoutineHint? = null, val historicalObject: MichiObject? = null)
internal data class MichiDecision(val action: MichiAction, val target: MichiTarget?,
    val reason: MichiNeed?, val thought: String?, val priority: Int, val expiresAt: Long,
    val pauseMs: Long, val emotion: MichiEmotion = MichiEmotion.CALM)
internal data class MichiBrainMemory(val recent: List<Pair<Int, Int>> = emptyList(),
    val lastNeed: MichiNeed? = null, val lastThoughtAt: Long? = null, val lastCompletedAt: Long? = null) {
    fun completed(decision: MichiDecision, nowMs: Long, thoughtShown: Boolean): MichiBrainMemory {
        val cell = decision.target?.let { it.x to it.y }
        return copy(recent = if (cell == null) recent else (recent.filterNot { it == cell } + cell).takeLast(6),
            lastNeed = decision.reason, lastThoughtAt = if (thoughtShown) nowMs else lastThoughtAt,
            lastCompletedAt = nowMs)
    }
}

/** Deterministic given the perception, memory and injected random source. */
internal object MichiBrain {
    const val MIN_INTERVAL_MS = 4500L
    const val THOUGHT_INTERVAL_MS = 30000L
    const val DECISION_TTL_MS = 10000L
    fun idleDelay(random: Random) = random.nextLong(MIN_INTERVAL_MS, 10001L)
    fun decide(p: MichiPerception, memory: MichiBrainMemory, random: Random): MichiDecision? {
        if (!p.available || p.nowMs < 0) return null
        if (memory.lastCompletedAt?.let { p.nowMs < it || p.nowMs - it < MIN_INTERVAL_MS } == true) return null
        fun deficit(value: Int) = 100 - value.coerceIn(0, 100)
        val n = p.needs
        val style = p.style
        val needs = listOf(
            MichiNeed.HEALTH to if (n.sick) 130 else 0,
            MichiNeed.WATER to if (n.hydration <= 30) deficit(n.hydration) + 14 else 0,
            MichiNeed.FOOD to if (n.hunger <= 30) deficit(n.hunger) + 8 else 0,
            MichiNeed.ENERGY to if (n.energy <= 25) deficit(n.energy) + 12 else 0,
            MichiNeed.HYGIENE to if (n.hygiene <= 30) deficit(n.hygiene) else 0,
            MichiNeed.PLAY to if (n.happiness <= 30) deficit(n.happiness) else 0)
        // A small hysteresis keeps near-tied needs stable, never over a medical alert.
        val selected = needs.filter { it.second > 0 }.maxByOrNull { (need, score) ->
            score + if (need == memory.lastNeed && need != MichiNeed.HEALTH) 6 else 0
        }
        val need = selected?.first
        val targets = p.targets.filter { it.distance in 0..5 }
        fun choose(candidates: List<MichiTarget>, short: Boolean): MichiTarget? = candidates.maxByOrNull {
            (if ((it.x to it.y) in memory.recent) -20 else 0) +
                (if (short) -it.distance * 4 else it.distance * 2) + random.nextInt(0, 8) +
                (if (!short && need == null && style != null)
                    (if (style.favorite == it.objectKind) 8 else 0) + p.preferences.bonus(it.objectKind, p.wallTimeMs) else 0) +
                (if (!short && need == null) p.routine?.bonus(it.objectKind) ?: 0 else 0) +
                (if (!short && need == null && p.historicalObject == it.objectKind) 4 else 0)
        }
        val desired = if (need != null) choose(targets.filter { it.objectKind.need == need }, true) else null
        val tired = n.energy <= 25 || (p.night && n.energy <= if (style?.nocturnal == true) 40 else 55)
        val routineRest = p.routine?.goal == MichiRoutineGoal.REST && n.energy <= 75 && need == null && n.health > 20
        val bed = if ((tired || routineRest) && need == null) choose(targets.filter { it.objectKind == MichiObject.BED }, true) else null
        val severe = n.sick || n.health <= 20 || n.energy <= 10
        val observe = if (need == null && !tired && bed == null && !severe && (if (style == null && p.routine == null) random.nextInt(3) == 0 else random.nextInt(100) < ((style?.observeChance ?: 33) + when (p.routine?.goal) { MichiRoutineGoal.EXPLORE -> -15; null -> 0; else -> 15 }).coerceIn(0, 100)))
            choose(targets.filter { it.objectKind != MichiObject.FLOOR && it.distance in 1..5 }, false) else null
        val walk = if (need == null && !tired && bed == null && !severe && observe == null && (if (style == null) random.nextInt(5) != 0 else random.nextInt(100) < style.exploreChance))
            choose(targets.filter { it.objectKind == MichiObject.FLOOR && it.distance in 2..5 }, false) else null
        val target = desired ?: bed ?: observe ?: walk
        val action = when {
            need == MichiNeed.ENERGY || bed != null || tired && need == null -> MichiAction.REST
            need != null && desired != null -> MichiAction.SEEK_CARE
            need != null || severe -> MichiAction.PAUSE
            observe != null -> MichiAction.OBSERVE
            walk != null -> MichiAction.EXPLORE
            else -> MichiAction.PAUSE
        }
        val mayThink = p.thoughtFrequency.permits(p.nowMs, memory.lastThoughtAt)
        val thought = if (!mayThink) null else need?.thought ?: when (action) {
            MichiAction.OBSERVE -> if (style?.favorite == MichiObject.BOWL && target?.objectKind != MichiObject.BOWL) "Voy a mirar este objeto" else style?.observation ?: "¿Qué habrá aquí?"
            MichiAction.REST -> style?.calm ?: "Un momento de calma"
            else -> null
        }
        return MichiDecision(action, target, need, thought, selected?.second ?: 10,
            p.nowMs.coerceAtMost(Long.MAX_VALUE - DECISION_TTL_MS) + DECISION_TTL_MS,
            (if (action == MichiAction.REST || action == MichiAction.PAUSE) 2300L else 1400L) + (style?.pauseExtra ?: 0),
            MichiEmotion.from(n, action, need))
    }
}

/** Last gate before motion or observation. Cannot authorize a care or social transaction. */
internal object MichiActionExecutor {
    fun permits(decision: MichiDecision, nowMs: Long, available: Boolean, reachable: Boolean): Boolean =
        available && nowMs >= 0 && nowMs < decision.expiresAt &&
            (decision.target == null || reachable)
}
