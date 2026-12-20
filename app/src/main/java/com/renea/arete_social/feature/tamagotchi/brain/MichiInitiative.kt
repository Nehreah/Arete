package com.renea.arete_social.feature.tamagotchi.brain

/** Foreground-only, visual plans and comments. No care tickets, remote queries or rewards. */
internal object MichiInitiative {
    fun calm(n: MichiNeeds): Boolean = !n.sick && n.health > 20 && n.energy > 25 &&
        n.hunger > 30 && n.hydration > 30 && n.hygiene > 30 && n.happiness > 30

    /** Second step after a completed exploration; never overrides a care, rest or pause. */
    fun followUp(base: MichiDecision, needs: MichiNeeds, targets: List<MichiTarget>,
                 recent: List<Pair<Int, Int>>, style: MichiStyle?): MichiDecision {
        if (!calm(needs) || base.reason != null || base.action !in setOf(MichiAction.EXPLORE, MichiAction.OBSERVE)) return base
        val target = targets.filter { it.distance in 1..3 && it.objectKind != MichiObject.FLOOR &&
            it.objectKind != MichiObject.MEDICAL && (it.x to it.y) !in recent }
            .minWithOrNull(compareBy<MichiTarget> { if (it.objectKind == style?.favorite) 0 else 1 }
                .thenBy { it.distance }.thenBy { it.y }.thenBy { it.x }) ?: return base
        return base.copy(action = MichiAction.OBSERVE, target = target,
            thought = base.thought?.let { style?.observation ?: "Voy a observar este rincón" },
            emotion = MichiEmotion.CURIOUS)
    }
}

internal data class MichiInitiativeComment(val source: String, val category: String, val text: String)

/** Monotonic clock; budget belongs to one mounted habitat/identity, not each map. */
internal data class MichiInitiativeSession(val startedAt: Long, val lastShown: Long? = null,
    val sources: Set<String> = emptySet(), val categories: Set<String> = emptySet()) {
    fun permits(now: Long): Boolean = startedAt >= 0 && now >= startedAt && now - startedAt >= FIRST_DELAY &&
        sources.size < MAX_COMMENTS && (lastShown == null || (now >= lastShown && now - lastShown >= INTERVAL))

    fun candidate(memory: MichiMemory, wall: Long, now: Long): MichiInitiativeComment? {
        if (!permits(now) || wall <= 0 || wall < memory.highWater || !memory.learning) return null
        // Only official episodes, and no remote data or user-supplied text.
        return memory.recent(wall).asSequence().filter { it.observedAt <= wall && wall - it.observedAt <= MAX_AGE }
            .mapNotNull { episode ->
                val text = when (episode.kind) {
                    MichiMemoryKind.SNAKE -> "Tengo una partida de Bug Eater en mis recuerdos."
                    MichiMemoryKind.HANGMAN -> "Recuerdo una partida de Hangman."
                    MichiMemoryKind.DRINK -> "Recuerdo haber bebido agua."
                    MichiMemoryKind.PLAY -> "Recuerdo haber usado el rascador."
                    MichiMemoryKind.CLEAN -> "Recuerdo una actividad en el computador."
                    else -> null
                }
                text?.let { MichiInitiativeComment(episode.id, episode.kind.name, it) }
            }.firstOrNull { it.source !in sources && it.category !in categories }
    }
    fun shown(comment: MichiInitiativeComment, now: Long): MichiInitiativeSession =
        if (!permits(now) || comment.source in sources || comment.category in categories) this
        else copy(lastShown = now, sources = sources + comment.source, categories = categories + comment.category)

    companion object {
        const val MAX_COMMENTS = 2
        const val FIRST_DELAY = 90_000L
        const val INTERVAL = 120_000L
        const val MAX_AGE = 7L * 24 * 60 * 60 * 1000
    }
}
