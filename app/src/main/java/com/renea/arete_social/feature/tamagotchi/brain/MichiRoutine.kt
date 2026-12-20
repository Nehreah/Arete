package com.renea.arete_social.feature.tamagotchi.brain

import java.time.Instant
import java.time.ZoneId

/** Local calendar, not a prediction of the owner's schedule. */
internal enum class MichiPeriod(val label: String, val defaultGoal: MichiRoutineGoal) {
    MORNING("Mañana · 07–11 h", MichiRoutineGoal.EXPLORE),
    MIDDAY("Mediodía · 11–15 h", MichiRoutineGoal.TERMINAL),
    AFTERNOON("Tarde · 15–19 h", MichiRoutineGoal.PLAY),
    EVENING("Noche · 19–23 h", MichiRoutineGoal.REST),
    NIGHT("Madrugada · 23–07 h", MichiRoutineGoal.REST);
    companion object {
        fun at(hour: Int): MichiPeriod = when (hour) {
            in 7..10 -> MORNING; in 11..14 -> MIDDAY; in 15..18 -> AFTERNOON
            in 19..22 -> EVENING; else -> NIGHT
        }
    }
}
internal enum class MichiRoutineGoal(val label: String, val target: MichiObject?) {
    EXPLORE("Explorar", null), FOOD("Acercarse a la comida", MichiObject.BOWL),
    WATER("Acercarse al agua", MichiObject.FOUNTAIN), REST("Descansar", MichiObject.BED),
    PLAY("Acercarse al rascador", MichiObject.SCRATCH), TERMINAL("Observar el PC", MichiObject.TERMINAL);
    companion object { fun forObject(kind: MichiObject) = entries.firstOrNull { it.target == kind } }
}
internal data class MichiRoutineTime(val millis: Long, val zone: String, val day: Long, val period: MichiPeriod) {
    companion object {
        fun at(millis: Long, zone: ZoneId): MichiRoutineTime? = if (millis < 0) null else runCatching {
            val local = Instant.ofEpochMilli(millis).atZone(zone)
            MichiRoutineTime(millis, zone.id, local.toLocalDate().toEpochDay(), MichiPeriod.at(local.hour))
        }.getOrNull()
    }
}
internal data class MichiHabitSample(val period: MichiPeriod, val goal: MichiRoutineGoal, val day: Long, val zone: String)
internal data class MichiRoutineHint(val goal: MichiRoutineGoal) {
    fun bonus(kind: MichiObject): Int = if (goal.target == kind || goal == MichiRoutineGoal.EXPLORE && kind == MichiObject.FLOOR) 10 else 0
}
internal data class MichiRoutineState(
    val enabled: Boolean = true, val learning: Boolean = true,
    val overrides: Map<MichiPeriod, MichiRoutineGoal> = emptyMap(),
    val samples: List<MichiHabitSample> = emptyList(), val receipts: List<String> = emptyList(),
    val lastRecord: Long = 0L, val lastSeen: Long = 0L, val lastZone: String = ""
) {
    companion object { const val MAX_SAMPLES = 180; const val MAX_RECEIPTS = 256; const val MAX_DAYS = 30L; const val MIN_DAYS = 3 }
    fun learned(period: MichiPeriod, time: MichiRoutineTime): MichiRoutineGoal? {
        if (!learning || time.millis < lastRecord) return null
        val ranked = samples.asSequence().filter { it.period == period && it.zone == time.zone && it.day <= time.day && it.day >= time.day - MAX_DAYS + 1 }
            .groupBy { it.goal }.mapValues { (_, records) -> records.map { it.day }.distinct().size }
            .entries.sortedWith(compareByDescending<Map.Entry<MichiRoutineGoal, Int>> { it.value }.thenBy { it.key.ordinal })
        val best = ranked.firstOrNull() ?: return null
        return best.key.takeIf { best.value >= MIN_DAYS && best.value > (ranked.getOrNull(1)?.value ?: 0) }
    }
    fun goal(period: MichiPeriod, time: MichiRoutineTime, nocturnal: Boolean): MichiRoutineGoal =
        overrides[period] ?: learned(period, time) ?: if (nocturnal && period == MichiPeriod.NIGHT) MichiRoutineGoal.EXPLORE else period.defaultGoal
    fun hint(time: MichiRoutineTime?, nocturnal: Boolean): MichiRoutineHint? = if (!enabled || time == null) null else MichiRoutineHint(goal(time.period, time, nocturnal))
    fun record(kind: MichiObject, receipt: String, time: MichiRoutineTime?): MichiRoutineState {
        val goal = MichiRoutineGoal.forObject(kind) ?: return this
        if (!enabled || !learning || time == null || time.millis < lastRecord || receipt.isBlank() || receipt.length > 80 || receipt in receipts) return this
        val sample = MichiHabitSample(time.period, goal, time.day, time.zone)
        val retained = samples.filter { it.day >= time.day - MAX_DAYS + 1 }
        return copy(samples = (retained.filterNot { it == sample } + sample).takeLast(MAX_SAMPLES),
            receipts = (receipts + receipt).takeLast(MAX_RECEIPTS), lastRecord = time.millis)
    }
    fun clearLearned() = copy(samples = emptyList()) // keep deduplication and clock watermark
    fun checkpoint(time: MichiRoutineTime?): MichiRoutineState = if (time == null || time.millis < lastSeen) this else copy(lastSeen = time.millis, lastZone = time.zone)
    fun absence(time: MichiRoutineTime?): MichiAbsence = when {
        time == null || lastSeen <= 0L -> MichiAbsence.UNKNOWN
        time.zone != lastZone || time.millis < lastSeen -> MichiAbsence.CLOCK_CHANGED
        time.millis - lastSeen < 5 * 60_000L -> MichiAbsence.BRIEF
        time.millis - lastSeen <= 24 * 60 * 60_000L -> MichiAbsence.RETURNED
        else -> MichiAbsence.LONG
    }
}
internal enum class MichiAbsence(val label: String) {
    UNKNOWN("Sin registro de sesión anterior"), CLOCK_CHANGED("Reloj o zona horaria distintos; intervalo no disponible"),
    BRIEF("Intervalo breve desde la última sesión"), RETURNED("Estado actualizado desde la última sesión"),
    LONG("Regreso tras un intervalo prolongado; sin actividades inventadas")
}
