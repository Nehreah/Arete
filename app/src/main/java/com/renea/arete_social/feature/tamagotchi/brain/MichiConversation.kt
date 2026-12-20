package com.renea.arete_social.feature.tamagotchi.brain

import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.Serializable

@Serializable
enum class MichiChatTopic { GREETING, NEEDS, HUNGER, WATER, ENERGY, MOOD, HEALTH, HYGIENE, MEMORY, GAMES, FAVORITE, ROUTINE, SOCIAL, HELP, UNKNOWN }

@Serializable
data class MichiChatTurn(val id: String, val at: Long, val question: String, val answer: String, val topic: MichiChatTopic) {
    fun valid() = id.length in 1..80 && at > 0 && question.length in 1..400 && answer.length in 1..1200
}

@Serializable
data class MichiChatHistory(val save: Boolean = false, val turns: List<MichiChatTurn> = emptyList(), val highWater: Long = 0) {
    fun normalized(now: Long): MichiChatHistory {
        val time = maxOf(now, highWater, 0)
        return copy(highWater = time, turns = if (!save) emptyList() else turns.asSequence()
            .filter { it.valid() && it.topic != MichiChatTopic.SOCIAL && it.at <= time && it.at > time - RETENTION }.distinctBy { it.id }
            .sortedBy { it.at }.toList().takeLast(MAX_TURNS))
    }
    fun append(turn: MichiChatTurn, now: Long): MichiChatHistory {
        val clean = normalized(now)
        return if (!save || turn.topic == MichiChatTopic.SOCIAL || now < highWater || turn.at != now || !turn.valid() || clean.turns.any { it.id == turn.id }) clean
            else clean.copy(turns = clean.turns + turn).normalized(now)
    }
    companion object { const val MAX_TURNS = 60; const val RETENTION = 30L * 24 * 60 * 60 * 1000 }
}

sealed interface MichiChatCommand {
    data object Read : MichiChatCommand
    data class Save(val enabled: Boolean) : MichiChatCommand
    data object Clear : MichiChatCommand
    data object ClearEncounters : MichiChatCommand
    data class Send(val text: String, val previous: MichiChatTopic? = null, val useContext: Boolean = false, val context: MichiContextSnapshot? = null, val localQuery: MichiLocalQuery? = null) : MichiChatCommand
}
data class MichiChatResult(val history: MichiChatHistory, val reply: MichiChatTurn? = null, val contextExpiresAt: Long? = null, val localQuery: MichiLocalQuery? = null)
data class MichiChatFacts(val temperament: String, val hunger: Int, val hydration: Int, val energy: Int,
    val happiness: Int, val hygiene: Int, val health: Int, val sleeping: Boolean, val sick: Boolean,
    val corrupted: Boolean, val memory: MichiMemory?, val routine: String?, val context: MichiContextSnapshot? = null, val ownerId: String = "", val contextEnabled: Boolean = false,
    val confirmedEncounters: Int? = null)

/** Session-only query metadata: never contains raw text, identities or social data. */
enum class MichiQueryPeriod { ALL, TODAY, YESTERDAY, DAY_BEFORE, LAST_SEVEN_DAYS, THIS_WEEK, LAST_WEEK }
enum class MichiAnswerMode { LIST, COUNT, LAST, XP }
data class MichiLocalQuery(val topic: MichiChatTopic, val kinds: Set<MichiMemoryKind> = emptySet(),
    val period: MichiQueryPeriod = MichiQueryPeriod.ALL, val room: String? = null, val mode: MichiAnswerMode = MichiAnswerMode.LIST)

object MichiConversation {
    fun cleanInput(text: String): String = text.filter { !it.isISOControl() || it == '\n' || it == '\t' }.trim().take(400).trim()
    internal fun normalized(text: String) = Normalizer.normalize(text.lowercase(java.util.Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim()
    fun topic(text: String, previous: MichiChatTopic? = null): MichiChatTopic {
        val words = normalized(text).split(' ').toSet()
        fun has(vararg keys: String) = keys.any { it in words }
        return when {
            MichiSocialPreview.intent(text) != MichiSocialIntent.NONE || MichiAccessPolicy.requested(text).isNotEmpty() -> MichiChatTopic.SOCIAL
            has("gracias", "adios", "chao", "hasta") && words.all { it in setOf("gracias", "muchas", "adios", "chao", "hasta", "luego", "michi", "por", "todo") } -> MichiChatTopic.GREETING
            has("favorito", "favorita", "favoritos", "prefieres") -> MichiChatTopic.FAVORITE
            has("rutina", "rutinas", "horario", "habitos", "planeas", "plan") -> MichiChatTopic.ROUTINE
            has("partida", "partidas", "snake", "hangman", "bug", "juegos", "jugamos", "jugaste", "ahorcado", "partidita", "partiditas") -> MichiChatTopic.GAMES
            has("recuerdo", "recuerdos", "recuerdas", "recuerdes", "hiciste", "hicimos", "experiencias", "comiste", "comio", "bebiste", "bebio", "dormiste", "despertaste", "rascaste", "curaste", "actividades", "actividad", "tecleaste", "usaste") -> MichiChatTopic.MEMORY
            has("ayer", "hoy", "anteayer", "antes", "ultima", "ultimo", "semana") -> if (previous == MichiChatTopic.GAMES) MichiChatTopic.GAMES else MichiChatTopic.MEMORY
            has("hambre", "comida", "comer", "croquetas") -> MichiChatTopic.HUNGER
            has("sed", "agua", "hidratacion", "beber") -> MichiChatTopic.WATER
            has("energia", "cansado", "cansada", "dormir", "sueno", "descanso", "duermes", "dormido", "dormida") -> MichiChatTopic.ENERGY
            has("salud", "enfermo", "enferma", "medicina") -> MichiChatTopic.HEALTH
            has("higiene", "limpieza", "limpio", "limpia") -> MichiChatTopic.HYGIENE
            has("animo", "feliz", "felicidad", "triste", "contento", "contenta") -> MichiChatTopic.MOOD
            has("necesidades", "necesitas", "estado", "estas", "sientes") -> MichiChatTopic.NEEDS
            has("hola", "buenas", "saludos", "hey") -> MichiChatTopic.GREETING
            has("ayuda", "puedes", "sabes") -> MichiChatTopic.HELP
            else -> MichiChatTopic.UNKNOWN
        }
    }
    private val memoryTopics = setOf(MichiChatTopic.MEMORY, MichiChatTopic.GAMES)
    private val rooms = mapOf("santuario" to "sanctuary", "sala" to "lounge", "arcade" to "arcade", "laboratorio" to "laboratory", "estudio" to "studio")
    private fun historicalStat(words: Collection<String>): Boolean =
        words.any { it in setOf("ayer", "anteayer") } &&
            words.any { it in setOf("hambre", "sed", "energia", "salud", "animo", "higiene", "hidratacion") } &&
            words.none { it in setOf("comiste", "bebiste", "dormiste", "curaste", "actividades", "hiciste", "recuerdos", "partidas") }
    fun localQuery(text: String, previous: MichiChatTopic? = null, prior: MichiLocalQuery? = null): MichiLocalQuery? {
        val phrase = normalized(text)
        val words = phrase.split(' ').toSet()
        fun has(vararg keys: String) = keys.any { it in words }
        val base = topic(text, previous)
        if (base == MichiChatTopic.SOCIAL || historicalStat(words)) return null
        val period = when {
            has("anteayer") -> MichiQueryPeriod.DAY_BEFORE
            has("ayer") -> MichiQueryPeriod.YESTERDAY
            has("hoy") -> MichiQueryPeriod.TODAY
            phrase.contains("ultimos 7 dias") || phrase.contains("ultimos siete dias") -> MichiQueryPeriod.LAST_SEVEN_DAYS
            phrase.contains("semana pasada") -> MichiQueryPeriod.LAST_WEEK
            phrase.contains("esta semana") -> MichiQueryPeriod.THIS_WEEK
            else -> null
        }
        val mode = when {
            has("xp", "experiencia") && (has("cuanta", "cuanto", "ganaste", "ganamos", "xp")) -> MichiAnswerMode.XP
            has("cuantos", "cuantas", "cantidad") -> MichiAnswerMode.COUNT
            has("ultima", "ultimo", "reciente") -> MichiAnswerMode.LAST
            else -> null
        }
        val kinds = buildSet {
            if (has("snake", "bug")) add(MichiMemoryKind.SNAKE)
            if (has("hangman", "ahorcado")) add(MichiMemoryKind.HANGMAN)
            if (has("comiste", "comio", "comida", "croquetas", "alimentacion")) { add(MichiMemoryKind.FEED); add(MichiMemoryKind.SOLAR) }
            if (has("solar")) { remove(MichiMemoryKind.FEED); add(MichiMemoryKind.SOLAR) }
            if (has("bebiste", "bebio", "agua", "hidratacion")) add(MichiMemoryKind.DRINK)
            if (has("dormiste", "descanso", "acostaste")) { add(MichiMemoryKind.SLEEP); add(MichiMemoryKind.WAKE) }
            if (has("despertaste")) add(MichiMemoryKind.WAKE)
            if (has("rascaste", "rascador")) add(MichiMemoryKind.PLAY)
            if (has("tecleaste", "computador", "pc")) add(MichiMemoryKind.CLEAN)
            if (has("curaste", "medicina")) add(MichiMemoryKind.HEAL)
        }
        val room = rooms.entries.singleOrNull { it.key in words }?.value
        val short = phrase.removePrefix("y ")
        val follow = prior != null && prior.topic in memoryTopics && (short in setOf("hoy", "ayer", "anteayer", "cuantas", "cuantos", "cuantas veces", "la ultima", "el ultimo", "cuanta xp", "cuanta experiencia", "ultimos 7 dias", "ultimos siete dias", "esta semana", "la semana pasada", "semana pasada") || short in rooms.keys)
        if (follow && prior != null) return prior.copy(period = period ?: prior.period, mode = mode ?: prior.mode, room = room ?: prior.room)
        val explicitlyPast = base in memoryTopics || has("ahorcado", "acostaste") || phrase.contains("cuantas veces") && kinds.isNotEmpty()
        // Do not reinterpret an ordinary current-stat question as a recorded activity.
        if (!explicitlyPast) return null
        val selected = if (base == MichiChatTopic.GAMES) kinds.filter { it.isGame }.toSet() else kinds
        val resolvedTopic = if (base == MichiChatTopic.GAMES || selected.isNotEmpty() && selected.all { it.isGame }) MichiChatTopic.GAMES else MichiChatTopic.MEMORY
        return MichiLocalQuery(resolvedTopic, selected, period ?: MichiQueryPeriod.ALL, room, mode ?: MichiAnswerMode.LIST)
    }

    private fun style(temperament: String, variant: Int): String {
        val options = when (temperament) {
            "ENERGETICO" -> listOf("¡En marcha!", "Veamos.", "Vamos a revisar.")
            "TRANQUILO" -> listOf("Con calma.", "Veamos.", "Aquí tienes el dato.")
            "CURIOSO" -> listOf("Interesante.", "Voy a revisar.", "Esto encontré.")
            "SOCIABLE" -> listOf("¡Hola!", "Te cuento.", "Aquí está el dato.")
            "GLOTON" -> listOf("Veamos.", "Aquí están mis datos.", "Aquí va.")
            "ARTISTA" -> listOf("Un vistazo a mi mundo.", "Veamos los detalles.", "Aquí va el detalle.")
            else -> listOf("Veamos.", "Aquí están mis datos.", "Aquí va.")
        }
        return options[Math.floorMod(variant, options.size)]
    }
    fun respond(text: String, facts: MichiChatFacts, now: Long, zone: ZoneId, previous: MichiChatTopic? = null, prior: MichiLocalQuery? = null): Pair<MichiChatTopic, String> {
        val query = localQuery(text, previous, prior)
        val topic = query?.topic ?: topic(text, previous)
        val words = normalized(text).split(' ')
        fun stat(label: String, value: Int) = "$label: ${value.coerceIn(0, 100)}%."
        val historicalStat = historicalStat(words)
        val currentStats = if (query == null && topic in setOf(MichiChatTopic.NEEDS, MichiChatTopic.HUNGER, MichiChatTopic.WATER, MichiChatTopic.ENERGY, MichiChatTopic.MOOD, MichiChatTopic.HEALTH, MichiChatTopic.HYGIENE)) buildList {
            if (words.any { it in setOf("hambre", "comida", "croquetas") }) add(stat("Comida", facts.hunger))
            if (words.any { it in setOf("sed", "agua", "hidratacion") }) add(stat("Agua", facts.hydration))
            if (words.any { it in setOf("energia", "cansado", "cansada") }) add(stat("Energía", facts.energy))
            if (words.any { it in setOf("animo", "felicidad", "feliz") }) add(stat("Ánimo", facts.happiness))
            if (words.any { it in setOf("higiene", "limpieza") }) add(stat("Limpieza", facts.hygiene))
            if (words.any { it in setOf("salud", "enfermo", "enferma") }) add(stat("Salud", facts.health))
        } else emptyList()
        val answer = if (topic != MichiChatTopic.SOCIAL && historicalStat) "No guardo un historial de esas estadísticas; solo puedo consultar sus valores actuales y las actividades confirmadas." else if (currentStats.size > 1) currentStats.joinToString(" ") else when (topic) {
            MichiChatTopic.GREETING -> when {
                "gracias" in words -> "De nada."
                words.any { it in setOf("adios", "chao", "hasta") } -> "Hasta luego."
                else -> "Soy tu mascota virtual. Puedo contarte mis necesidades, rutinas y actividades registradas."
            }
            MichiChatTopic.NEEDS -> listOf(stat("Comida", facts.hunger), stat("Agua", facts.hydration), stat("Energía", facts.energy), stat("Ánimo", facts.happiness), stat("Limpieza", facts.hygiene), stat("Salud", facts.health), if (facts.corrupted) "Estoy fuera de línea." else if (facts.sleeping) "Estoy durmiendo." else "Estoy despierto.").joinToString(" ")
            MichiChatTopic.HUNGER -> stat("Mi nivel de comida", facts.hunger)
            MichiChatTopic.WATER -> stat("Mi hidratación", facts.hydration)
            MichiChatTopic.ENERGY -> stat("Mi energía", facts.energy) + if (facts.sleeping) " Estoy durmiendo." else " Estoy despierto."
            MichiChatTopic.MOOD -> stat("Mi indicador virtual de ánimo", facts.happiness)
            MichiChatTopic.HEALTH -> stat("Mi salud virtual", facts.health) + if (facts.sick) " Tengo el estado de enfermedad del juego." else " No tengo ese estado activo."
            MichiChatTopic.HYGIENE -> stat("Mi limpieza", facts.hygiene)
            MichiChatTopic.FAVORITE -> {
                val habits = MichiHabits.summarize(facts.memory, now, zone)
                when {
                    words.any { it in setOf("habitacion", "habitat", "sala", "lugar", "espacio") } ->
                        habits.room?.let { "Mi habitación con cuidados registrados en más días es ${MichiHabits.roomLabels[it.value]} (${it.days} días). Eso no demuestra que sea mi favorita." }
                            ?: "No tengo suficientes días de cuidados registrados para distinguir una habitación habitual."
                    words.any { it in setOf("juego", "juegos", "minijuego", "minijuegos") } -> {
                        val explicit = facts.memory?.favorite?.takeIf { it == MichiFavorite.SNAKE || it == MichiFavorite.HANGMAN }
                        explicit?.let { "Mi juego favorito indicado es ${it.label}." }
                            ?: habits.game?.let { "El juego con recompensas confirmadas en más días es ${it.value.label} (${it.days} días). Es un hábito observado, no una preferencia indicada." }
                            ?: "No tengo un juego favorito indicado ni suficientes días de partidas registradas para distinguir un hábito."
                    }
                    else -> facts.memory?.favorite?.let { "Mi actividad favorita indicada es ${it.label}." }
                        ?: habits.activity?.let { "Mi actividad de cuidado más habitual es ${it.value.label} (${it.days} días registrados). No tengo una actividad favorita indicada." }
                        ?: "No tengo una actividad favorita indicada en Recuerdos."
                }
            }
            MichiChatTopic.ROUTINE -> facts.routine?.let { "Mi rutina actual sugiere: $it. Es una preferencia, no una actividad ya realizada." } ?: "No tengo una rutina activa disponible."
            MichiChatTopic.MEMORY, MichiChatTopic.GAMES -> {
                val memory = facts.memory
                if (memory == null) "No puedo consultar mis recuerdos ahora." else {
                    val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                    val q = query ?: MichiLocalQuery(topic)
                    val monday = date.minusDays((date.dayOfWeek.value - 1).toLong())
                    val target = when (q.period) { MichiQueryPeriod.TODAY -> date; MichiQueryPeriod.YESTERDAY -> date.minusDays(1); MichiQueryPeriod.DAY_BEFORE -> date.minusDays(2); else -> null }
                    val episodes = memory.recent(now, limit = MichiMemory.MAX_EPISODES).filter {
                        val day = Instant.ofEpochMilli(it.observedAt).atZone(zone).toLocalDate()
                        it.observedAt <= now && (topic != MichiChatTopic.GAMES || it.kind.isGame) &&
                            (target == null || day == target) && (q.period != MichiQueryPeriod.LAST_SEVEN_DAYS || day in date.minusDays(6)..date) &&
                            (q.period != MichiQueryPeriod.THIS_WEEK || day in monday..date) &&
                            (q.period != MichiQueryPeriod.LAST_WEEK || day in monday.minusDays(7)..monday.minusDays(1)) &&
                            (q.kinds.isEmpty() || it.kind in q.kinds) && (q.room == null || it.room == q.room)
                    }
                    val scope = target?.let { " del $it" } ?: when (q.period) {
                        MichiQueryPeriod.LAST_SEVEN_DAYS -> " de los últimos 7 días"
                        MichiQueryPeriod.THIS_WEEK -> " de esta semana"
                        MichiQueryPeriod.LAST_WEEK -> " de la semana pasada"
                        else -> ""
                    }
                    fun describe(e: MichiEpisode): String = "${e.kind.label} (${Instant.ofEpochMilli(e.observedAt).atZone(zone).toLocalDate()})" +
                        (e.room?.let { room -> rooms.entries.firstOrNull { it.value == room }?.key?.let { " · $it" } }.orEmpty())
                    if (episodes.isEmpty()) "No tengo actividades confirmadas guardadas para esa consulta; eso no significa que no hayan ocurrido."
                    else when (q.mode) {
                        MichiAnswerMode.COUNT -> "Tengo ${episodes.size} registro(s)$scope. El recuento solo incluye actividades guardadas."
                        MichiAnswerMode.LAST -> "El registro más reciente de esa consulta: ${describe(episodes.first())}."
                        MichiAnswerMode.XP -> {
                            val games = episodes.filter { it.kind.isGame && it.extraXp != null }
                            if (games.isEmpty()) "No tengo recompensas de XP extra registradas para esa consulta."
                            else "Las ${games.size} partidas registradas suman ${games.sumOf { it.extraXp!!.toLong() }} XP extra; no es mi XP total."
                        }
                        MichiAnswerMode.LIST -> "Tengo ${episodes.size} registro(s)$scope. Los más recientes: " + episodes.take(3).joinToString("; ", transform = ::describe) + "."
                    }
                }
            }
            MichiChatTopic.SOCIAL -> if (MichiSocialPreview.intent(text) != MichiSocialIntent.NONE) MichiSocialPreview.answer(MichiSocialPreview.intent(text), facts, now) else if (!facts.contextEnabled) "Todavía no tengo acceso al contexto en esta sesión. Activa la consulta pública de Areté para preguntar por novedades." else MichiAccessPolicy.answer(facts.context, facts.ownerId, MichiAccessPolicy.requested(text), now, zone)
            MichiChatTopic.HELP -> "Puedes preguntarme por mi estado virtual, necesidades, recuerdos, partidas, actividad favorita y rutina. Este chat no ejecuta acciones ni envía mensajes."
            MichiChatTopic.UNKNOWN -> "No tengo una respuesta fiable para eso. Puedo consultar mis necesidades, recuerdos, partidas y rutina."
        }
        return topic to (if (topic == MichiChatTopic.UNKNOWN || topic == MichiChatTopic.SOCIAL) answer else "${style(facts.temperament, text.hashCode())} $answer")
    }
}
