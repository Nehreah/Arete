package com.renea.arete_social.feature.tamagotchi.brain

import java.time.*
import kotlin.random.Random

fun main() {
    var checks = 0
    fun verify(ok: Boolean, why: String = "") { check(ok) { "Fallo ${checks+1}: $why" }; checks++ }
    val bogota = ZoneId.of("America/Bogota")
    val madrid = ZoneId.of("Europe/Madrid")
    val utc = ZoneId.of("UTC")
    fun at(day: Int, hour: Int, minute: Int = 0, zone: ZoneId = bogota): MichiRoutineTime =
        checkNotNull(MichiRoutineTime.at(LocalDate.of(2026, 3, 1).plusDays(day.toLong()).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli(), zone))
    val empty = MichiRoutineState()
    for (zone in listOf(bogota, madrid, utc, ZoneId.of("Pacific/Auckland"), ZoneId.of("America/New_York"))) {
        for (day in 0..40) for (hour in 0..23) for (minute in listOf(0, 15, 59)) {
            val time = at(day, hour, minute, zone)
            verify(time.period == MichiPeriod.at(Instant.ofEpochMilli(time.millis).atZone(zone).hour))
            verify(time.zone == zone.id)
            verify(empty.hint(time, false)?.goal == time.period.defaultGoal)
            verify(empty.copy(enabled=false).hint(time, false) == null)
            verify(empty.hint(time, true)?.goal == if (time.period == MichiPeriod.NIGHT) MichiRoutineGoal.EXPLORE else time.period.defaultGoal)
        }
    }
    verify(MichiRoutineTime.at(-1, bogota) == null)
    val boundaries = mapOf(6 to MichiPeriod.NIGHT, 7 to MichiPeriod.MORNING, 10 to MichiPeriod.MORNING, 11 to MichiPeriod.MIDDAY,
        14 to MichiPeriod.MIDDAY, 15 to MichiPeriod.AFTERNOON, 18 to MichiPeriod.AFTERNOON, 19 to MichiPeriod.EVENING, 22 to MichiPeriod.EVENING, 23 to MichiPeriod.NIGHT)
    boundaries.forEach { (h, p) -> verify(at(0,h).period == p) }
    var habits = empty
    for (i in 0..299) habits = habits.record(MichiObject.FOUNTAIN,"same-day-$i",at(0,9))
    verify(habits.samples.size==1); verify(habits.receipts.size==256); verify(habits.learned(MichiPeriod.MORNING, at(0,10))==null)
    habits=habits.record(MichiObject.FOUNTAIN,"day1",at(1,9)); verify(habits.learned(MichiPeriod.MORNING, at(1,9))==null)
    habits=habits.record(MichiObject.FOUNTAIN,"day2",at(2,9)); verify(habits.learned(MichiPeriod.MORNING, at(2,9))==MichiRoutineGoal.WATER)
    verify(habits.record(MichiObject.BOWL,"day2",at(2,9))==habits)
    verify(habits.record(MichiObject.BOWL,"rollback",at(1,9))==habits)
    verify(habits.learned(MichiPeriod.MORNING,at(1,9))==null)
    verify(habits.learned(MichiPeriod.MORNING,at(2,9,zone=madrid))==null)
    verify(habits.learned(MichiPeriod.MORNING,at(29,9))==MichiRoutineGoal.WATER)
    verify(habits.learned(MichiPeriod.MORNING,at(30,9))==null)
    val manual=habits.copy(overrides=mapOf(MichiPeriod.MORNING to MichiRoutineGoal.PLAY))
    verify(manual.hint(at(2,9),false)?.goal==MichiRoutineGoal.PLAY)
    verify(manual.clearLearned().overrides==manual.overrides)
    verify(manual.clearLearned().record(MichiObject.FOUNTAIN,"day2",at(2,9))==manual.clearLearned())
    verify(habits.copy(learning=false).hint(at(2,9),false)?.goal==MichiRoutineGoal.EXPLORE)
    verify(habits.copy(learning=false).record(MichiObject.BOWL,"disabled",at(3,9))==habits.copy(learning=false))
    verify(habits.copy(enabled=false).record(MichiObject.BOWL,"disabled",at(3,9))==habits.copy(enabled=false))
    verify(habits.record(MichiObject.MEDICAL,"invalid",at(3,9))==habits)
    var tie=empty
    for(day in 0..2) for(k in listOf(MichiObject.BOWL,MichiObject.FOUNTAIN)) tie=tie.record(k,"$day-$k",at(day,9))
    verify(tie.learned(MichiPeriod.MORNING,at(2,9))==null)
    var bounded=empty
    for(day in 0..90) for(h in listOf(7,11,15,19,23)) for(k in MichiObject.entries) {
        bounded=bounded.record(k,"$day-$h-$k",at(day,h)); verify(bounded.samples.size<=180); verify(bounded.receipts.size<=256)
        verify(bounded.samples.all { it.day >= at(day,h).day-29 })
    }
    val seen=empty.checkpoint(at(0,9))
    verify(empty.absence(at(0,9))==MichiAbsence.UNKNOWN)
    verify(seen.absence(at(0,9,4))==MichiAbsence.BRIEF)
    verify(seen.absence(at(0,9,5))==MichiAbsence.RETURNED)
    verify(seen.absence(at(1,9))==MichiAbsence.RETURNED)
    verify(seen.absence(at(1,9,1))==MichiAbsence.LONG)
    verify(seen.absence(at(0,8))==MichiAbsence.CLOCK_CHANGED)
    verify(seen.absence(at(0,15,zone=madrid))==MichiAbsence.CLOCK_CHANGED)
    verify(seen.checkpoint(at(0,8))==seen)
    verify(seen.checkpoint(at(90,9)).samples==seen.samples)
    val healthy=MichiNeeds(90,90,90,90,90,100,false)
    val targets=MichiObject.entries.mapIndexed { i,k -> MichiTarget(i,0,3,k,i,1) }
    val styles=listOf(MichiStyles.energetic,MichiStyles.quiet,MichiStyles.curious,MichiStyles.social,MichiStyles.foodie,MichiStyles.artist)
    val urgent=listOf(healthy.copy(sick=true,hydration=0) to MichiNeed.HEALTH,healthy.copy(hydration=0) to MichiNeed.WATER,
        healthy.copy(hunger=0) to MichiNeed.FOOD,healthy.copy(energy=0) to MichiNeed.ENERGY,healthy.copy(hygiene=0) to MichiNeed.HYGIENE,healthy.copy(happiness=0) to MichiNeed.PLAY)
    for (style in styles) for (goal in MichiRoutineGoal.entries) for (seed in 0..99) {
        val base=MichiPerception(healthy,targets,true,false,100000,style,routine=MichiRoutineHint(goal))
        val decision=checkNotNull(MichiBrain.decide(base,MichiBrainMemory(),Random(seed)))
        verify(decision.target==null || decision.target in targets)
        verify(MichiBrain.decide(base.copy(available=false),MichiBrainMemory(),Random(seed))==null)
        for ((need,reason) in urgent) {
            val d=checkNotNull(MichiBrain.decide(base.copy(needs=need),MichiBrainMemory(),Random(seed)))
            verify(d.reason==reason); verify(d.target?.objectKind?.need==reason)
            verify(d==MichiBrain.decide(base.copy(needs=need,routine=null),MichiBrainMemory(),Random(seed)))
        }
        if(goal==MichiRoutineGoal.REST) verify(MichiBrain.decide(base.copy(needs=healthy.copy(energy=65)),MichiBrainMemory(),Random(seed))?.action==MichiAction.REST)
    }
    fun terminalObservations(goal: MichiRoutineGoal?): Int = (0..999).count { seed ->
        val p=MichiPerception(healthy,targets,true,false,100000,MichiStyles.curious,routine=goal?.let(::MichiRoutineHint))
        MichiBrain.decide(p,MichiBrainMemory(),Random(seed))?.target?.objectKind==MichiObject.TERMINAL
    }
    val baseline=terminalObservations(null); val midday=terminalObservations(MichiRoutineGoal.TERMINAL)
    verify(midday>baseline,"el horario debe influir en la decisión")
    println("Observación del PC: $baseline/1000 base; $midday/1000 con rutina de PC")
    println("Fase 08: $checks comprobaciones superadas")
}
