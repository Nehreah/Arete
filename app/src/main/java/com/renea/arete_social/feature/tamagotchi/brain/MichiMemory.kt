package com.renea.arete_social.feature.tamagotchi.brain

import kotlinx.serialization.Serializable
import java.security.MessageDigest

/** Only facts about the own virtual pet; no external profiles, chats or raw user text. */
@Serializable
enum class MichiMemoryKind(val label: String) {
    FEED("Comió croquetas"), SOLAR("Comió una ración solar"), DRINK("Bebió agua"),
    PLAY("Usó el rascador"), CLEAN("Usó el computador"), HEAL("Recibió un cuidado médico"),
    SLEEP("Se acostó"), WAKE("Terminó el descanso"),
    SNAKE("Partida de Bug Eater con recompensa confirmada"), HANGMAN("Partida de Hangman con recompensa confirmada"),
    GAME("Actividad de juego con recompensa confirmada");
    val isGame: Boolean get() = this in setOf(SNAKE, HANGMAN, GAME)
}

@Serializable
enum class MichiFavorite(val label: String) {
    EXPLORE("Explorar"), SNAKE("Bug Eater"), HANGMAN("Hangman"), SCRATCH("Rascador"), REST("Descansar")
}

@Serializable
data class MichiEpisode(val sourceId: String, val kind: MichiMemoryKind, val observedAt: Long,
    val room: String? = null, val extraXp: Int? = null) {
    val id: String get() = "${if (kind.isGame) "game" else "care"}:$sourceId"
    fun valid(): Boolean = sourceId.length in 1..80 && sourceId.all { it.isLetterOrDigit() || it == '-' || it == '_' } &&
        observedAt > 0 && (if (kind.isGame) room == null && extraXp != null && extraXp >= 0
            else room in MichiMemory.ROOMS && extraXp == null)
}

@Serializable
data class MichiMemory(val learning: Boolean = true, val favorite: MichiFavorite? = null,
    val episodes: List<MichiEpisode> = emptyList(), val highWater: Long = 0L) {
    fun normalized(now: Long): MichiMemory {
        val cutoff = maxOf(0L, now, highWater)
        return copy(highWater = cutoff, episodes = episodes.asSequence().filter { it.valid() && it.observedAt <= cutoff && it.observedAt > cutoff - RETENTION }
            .sortedByDescending { it.observedAt }.distinctBy { it.id }.take(MAX_EPISODES).toList())
    }
    /** Call only for a NEW official commit, not a receipt retry or imported historical data. */
    fun record(episode: MichiEpisode, now: Long): MichiMemory {
        val clean = normalized(now)
        if (!clean.learning || now < highWater || now <= 0 || episode.observedAt != now || !episode.valid() || clean.episodes.any { it.id == episode.id }) return clean
        return clean.copy(episodes = listOf(episode) + clean.episodes).normalized(now)
    }
    fun recent(now: Long, kind: MichiMemoryKind? = null, limit: Int = 20): List<MichiEpisode> = normalized(now).episodes
        .filter { kind == null || it.kind == kind }.take(limit.coerceIn(0, MAX_EPISODES))
    fun edit(command: MichiMemoryEdit, now: Long): MichiMemory {
        val state = normalized(now)
        return when (command) {
            is MichiMemoryEdit.Learning -> state.copy(learning = command.enabled)
            is MichiMemoryEdit.Favorite -> state.copy(favorite = command.value)
            is MichiMemoryEdit.Delete -> state.copy(episodes = state.episodes.filterNot { it.id == command.id })
            MichiMemoryEdit.Clear -> state.copy(episodes = emptyList(), favorite = null)
        }
    }
    companion object {
        const val RETENTION = 90L * 24 * 60 * 60 * 1000
        const val MAX_EPISODES = 300
        val ROOMS = setOf("sanctuary", "lounge", "arcade", "laboratory", "studio")
        fun key(owner: String, character: String, birth: Long): String {
            val digest = MessageDigest.getInstance("SHA-256").digest("${owner.length}:$owner:${character.length}:$character:$birth".toByteArray(Charsets.UTF_8))
            return "michi_memory_v1_" + digest.joinToString("") { "%02x".format(it.toInt() and 255) }
        }
    }
}

sealed interface MichiMemoryEdit {
    data class Learning(val enabled: Boolean) : MichiMemoryEdit
    data class Favorite(val value: MichiFavorite?) : MichiMemoryEdit
    data class Delete(val id: String) : MichiMemoryEdit
    data object Clear : MichiMemoryEdit
}

/** Read-only evidence derived from the existing bounded, deletable memory. No second history. */
internal data class MichiHabitEvidence<T>(val value: T, val days: Int, val records: Int)
internal enum class MichiHabitActivity(val label: String) {
    FOOD("Alimentación"), WATER("Hidratación"), REST("Descanso"), SCRATCH("Rascador"), TERMINAL("Computador");
    companion object {
        fun from(kind: MichiMemoryKind): MichiHabitActivity? = when (kind) {
            MichiMemoryKind.FEED, MichiMemoryKind.SOLAR -> FOOD
            MichiMemoryKind.DRINK -> WATER
            MichiMemoryKind.SLEEP -> REST // waking is not a second rest
            MichiMemoryKind.PLAY -> SCRATCH
            MichiMemoryKind.CLEAN -> TERMINAL
            else -> null // health care is not a recreational preference
        }
    }
}
internal data class MichiHabitSummary(
    val room: MichiHabitEvidence<String>? = null,
    val game: MichiHabitEvidence<MichiFavorite>? = null,
    val activity: MichiHabitEvidence<MichiHabitActivity>? = null,
    val byRoom: Map<String, MichiHabitEvidence<MichiHabitActivity>> = emptyMap()
)
internal object MichiHabits {
    const val WINDOW_DAYS = 30L
    const val MIN_DAYS = 3
    val roomLabels = mapOf("sanctuary" to "Santuario", "lounge" to "Sala", "arcade" to "Arcade",
        "laboratory" to "Laboratorio", "studio" to "Estudio")
    fun summarize(memory: MichiMemory?, now: Long, zone: java.time.ZoneId): MichiHabitSummary {
        if (memory == null || !memory.learning || now <= 0 || now < memory.highWater) return MichiHabitSummary()
        fun day(at: Long) = java.time.Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toEpochDay()
        val today = day(now)
        val dated = memory.recent(now, limit = MichiMemory.MAX_EPISODES).filter {
            it.observedAt <= now && day(it.observedAt) in (today - WINDOW_DAYS + 1)..today
        }
        // Rank by distinct days, not repeated care on the same day. A tie is inconclusive.
        fun <T : Any> winner(episodes: List<MichiEpisode>, key: (MichiEpisode) -> T?): MichiHabitEvidence<T>? {
            val ranked = episodes.mapNotNull { episode -> key(episode)?.let { it to episode } }
                .groupBy({ it.first }, { it.second }).map { (value, list) ->
                    MichiHabitEvidence(value, list.map { day(it.observedAt) }.distinct().size, list.size)
                }.sortedByDescending { it.days }
            val first = ranked.firstOrNull() ?: return null
            return first.takeIf { it.days >= MIN_DAYS && it.days > (ranked.getOrNull(1)?.days ?: 0) }
        }
        val room = winner(dated) { e -> e.room?.takeIf { MichiHabitActivity.from(e.kind) != null } }
        val game = winner(dated) { e -> when (e.kind) {
            MichiMemoryKind.SNAKE -> MichiFavorite.SNAKE
            MichiMemoryKind.HANGMAN -> MichiFavorite.HANGMAN
            else -> null
        } }
        val activity = winner(dated) { MichiHabitActivity.from(it.kind) }
        val byRoom = MichiMemory.ROOMS.mapNotNull { id ->
            winner(dated.filter { it.room == id }) { MichiHabitActivity.from(it.kind) }?.let { id to it }
        }.toMap()
        return MichiHabitSummary(room, game, activity, byRoom)
    }
}
