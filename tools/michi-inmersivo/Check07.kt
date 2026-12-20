package com.renea.arete_social.feature.tamagotchi.brain

import kotlin.random.Random

fun main() {
    var count = 0
    fun verify(ok: Boolean) { check(ok) { "Fallo ${count+1}" }; count++ }
    val healthy = MichiNeeds(90,90,90,90,90,100,false)
    val targets = MichiObject.entries.mapIndexed { i, k -> MichiTarget(i, 0, 3, k, i, 1) }
    val styles = listOf(MichiStyles.energetic, MichiStyles.quiet, MichiStyles.curious, MichiStyles.social, MichiStyles.foodie, MichiStyles.artist)
    val stats = styles.map { style ->
        val actions = mutableMapOf<MichiAction,Int>()
        repeat(1000) { seed ->
            val random = Random(seed)
            val base = MichiPerception(healthy, targets, true, false, 100000, style, wallTimeMs = 100000)
            val memory = MichiBrainMemory()
            val d = checkNotNull(MichiBrain.decide(base,memory,random))
            actions[d.action] = (actions[d.action] ?: 0) + 1
            verify(d.target == null || d.target in targets)
            verify(d == MichiBrain.decide(base,memory,Random(seed)))
            verify(style.idleDelay(random) in style.idleMin..style.idleMax)
            verify(d.pauseMs in 1400..3000)
            verify(MichiBrain.decide(base.copy(available=false),memory,random)==null)
            for ((needs, reason) in listOf(healthy.copy(sick=true,hydration=0) to MichiNeed.HEALTH,
                healthy.copy(hunger=0) to MichiNeed.FOOD, healthy.copy(hydration=0) to MichiNeed.WATER,
                healthy.copy(energy=0) to MichiNeed.ENERGY, healthy.copy(happiness=0) to MichiNeed.PLAY,
                healthy.copy(hygiene=0) to MichiNeed.HYGIENE)) {
                val q=checkNotNull(MichiBrain.decide(base.copy(needs=needs),memory,random))
                verify(q.reason==reason); verify(q.target?.objectKind?.need==reason)
                verify(q.thought==reason.thought)
                verify(q.emotion==when(reason){MichiNeed.ENERGY->MichiEmotion.TIRED; MichiNeed.PLAY->MichiEmotion.BORED; else->MichiEmotion.NEED})
                verify(MichiBrain.decide(base.copy(needs=needs,thoughtFrequency=MichiThoughtFrequency.OFF),memory,random)?.thought==null)
                verify(MichiBrain.decide(base.copy(needs=needs,thoughtFrequency=MichiThoughtFrequency.LOW),memory.copy(lastThoughtAt=10000+1),random)?.thought==null)
                verify(MichiBrain.decide(base.copy(needs=needs,thoughtFrequency=MichiThoughtFrequency.LOW),memory.copy(lastThoughtAt=10000),random)?.thought==reason.thought)
            }
            val night=base.copy(night=true,needs=healthy.copy(energy=50))
            verify(MichiBrain.decide(night,memory,random)?.action==MichiAction.REST)
            verify(MichiBrain.decide(night.copy(style=style.copy(nocturnal=true)),memory,random)?.action!=MichiAction.REST)
        }
        println("Perfil ${style.observation}: $actions")
        actions
    }
    verify(stats[0].getValue(MichiAction.EXPLORE)>stats[1].getValue(MichiAction.EXPLORE))
    verify(stats[2].getValue(MichiAction.OBSERVE)>stats[0].getValue(MichiAction.OBSERVE))
    for (kind in MichiObject.entries) {
        var pref=MichiPreferences()
        val valid=kind in setOf(MichiObject.BOWL,MichiObject.FOUNTAIN,MichiObject.BED,MichiObject.TERMINAL,MichiObject.SCRATCH)
        for(i in 1..300){
            val next=pref.record(kind,"receipt-$i",1000L)
            verify(next.record(kind,"receipt-$i",1000L)==next)
            verify(next.recentReceipts.size<=256)
            verify(next.bonus(kind,1000L) in 0..12)
            if(i<3 || !valid) verify(next.bonus(kind,1000L)==0)
            if(i>=3 && valid) verify(next.bonus(kind,1000L)>0)
            pref=next
        }
        verify(pref.bonus(kind,1000L+MichiPreferences.WEEK_MS*12)==0)
        verify(pref.bonus(kind,999)==0)
        verify(pref.record(kind,"rollback",999)==pref)
    }
    for(f in MichiThoughtFrequency.entries) {
        verify(!f.permits(-1,null)); verify(!f.permits(99,100)); verify(!f.permits(100,-1))
        verify(f.permits(100,null)==(f!=MichiThoughtFrequency.OFF))
        verify(!f.permits(f.intervalMs-1,0)); verify(f.permits(f.intervalMs,0)==(f!=MichiThoughtFrequency.OFF))
    }
    println("Fase 07: $count comprobaciones superadas")
}
