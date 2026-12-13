package com.renea.arete_social.feature.tamagotchi.brain

import kotlin.random.Random

/** Presentation policy only: no effects on care, social affinity, XP or innate temperament. */
internal data class MichiStyle(val exploreChance: Int = 80, val observeChance: Int = 33,
    val idleMin: Long = 4500, val idleMax: Long = 10000, val pauseExtra: Long = 0,
    val favorite: MichiObject? = null, val observation: String = "¿Qué habrá aquí?",
    val calm: String = "Un momento de calma", val nocturnal: Boolean = false) {
    fun idleDelay(random: Random): Long = random.nextLong(idleMin, idleMax + 1)
}

internal object MichiStyles {
    val energetic = MichiStyle(95, 22, 4500, 6500, 0, MichiObject.SCRATCH, "¡Vamos a explorar!", "Una pausa breve")
    val quiet = MichiStyle(48, 28, 7500, 12000, 650, MichiObject.BED, "Qué rincón tan tranquilo", "Un rato de calma")
    val curious = MichiStyle(85, 65, 4500, 8500, 300, null, "¿Qué habrá aquí?", "Pausa para observar")
    val social = MichiStyle(76, 48, 5000, 9000, 300, null, "Voy a mirar qué hay aquí", "Un rato de descanso")
    val foodie = MichiStyle(72, 45, 5500, 10000, 350, MichiObject.BOWL, "Aquí están las croquetas", "Una pausa tranquila")
    val artist = MichiStyle(63, 60, 6000, 10500, 500, MichiObject.OTHER, "Qué detalles interesantes", "Un rincón inspirador")
}

internal enum class MichiEmotion(val label: String) {
    CALM("En calma"), CURIOUS("Curioso"), JOY("Contento"), BORED("Con ganas de jugar"),
    TIRED("Cansado"), NEED("Busca cuidado");
    companion object {
        fun from(needs: MichiNeeds, action: MichiAction?, reason: MichiNeed?): MichiEmotion = when {
            needs.sick || needs.health <= 20 -> NEED
            reason == MichiNeed.ENERGY || needs.energy <= 25 || action == MichiAction.REST -> TIRED
            reason != null && reason != MichiNeed.PLAY -> NEED
            needs.hunger <= 30 || needs.hydration <= 30 || needs.hygiene <= 30 -> NEED
            reason == MichiNeed.PLAY || needs.happiness <= 30 -> BORED
            action == MichiAction.OBSERVE -> CURIOUS
            needs.happiness >= 75 && action == MichiAction.EXPLORE -> JOY
            else -> CALM
        }
    }
}

internal enum class MichiThoughtFrequency(val intervalMs: Long, val label: String) {
    NORMAL(30000, "Normal"), LOW(90000, "Baja"), OFF(Long.MAX_VALUE, "Desactivados");
    fun permits(now: Long, last: Long?): Boolean = this != OFF && now >= 0 &&
        (last == null || (last >= 0 && now >= last && now - last >= intervalMs))
}

/** Small, bounded learning table, fed only by successful manual care receipts. */
internal data class MichiPreference(val count: Int, val observedAt: Long)
internal data class MichiPreferences(val entries: Map<MichiObject, MichiPreference> = emptyMap(),
    val recentReceipts: List<String> = emptyList()) {
    companion object {
        const val WEEK_MS = 604800000L
        const val MAX_COUNT = 12
        const val MIN_COUNT = 3
        const val MAX_RECEIPTS = 256
    }
    private fun effective(entry: MichiPreference?, now: Long): Int {
        if (entry == null || entry.observedAt < 0 || now < entry.observedAt) return 0
        val weeks = ((now - entry.observedAt) / WEEK_MS).coerceAtMost(MAX_COUNT.toLong()).toInt()
        return (entry.count.coerceIn(0, MAX_COUNT) - weeks).coerceAtLeast(0)
    }
    fun bonus(kind: MichiObject, now: Long): Int {
        val count = effective(entries[kind], now)
        return if (count >= MIN_COUNT) (count * 2).coerceAtMost(12) else 0
    }
    fun record(kind: MichiObject, receipt: String, now: Long): MichiPreferences {
        if (kind !in LEARNABLE || now < 0 || receipt.isBlank() || receipt.length > 80 || receipt in recentReceipts ||
            entries.values.any { it.observedAt > now }) return this
        val old = effective(entries[kind], now)
        return MichiPreferences(entries + (kind to MichiPreference((old + 1).coerceAtMost(MAX_COUNT), now)),
            (recentReceipts + receipt).takeLast(MAX_RECEIPTS))
    }
}
private val LEARNABLE = setOf(MichiObject.BOWL, MichiObject.FOUNTAIN, MichiObject.BED,
    MichiObject.TERMINAL, MichiObject.SCRATCH)
