package com.renea.arete_social.feature.tamagotchi.brain
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random
fun main() {
    var checks = 0
    fun verify(ok: Boolean, why: String) { check(ok) { "Check ${checks+1}: $why" }; checks++ }
    val zone = ZoneId.of("America/Bogota")
    val now = Instant.parse("2026-12-12T17:00:00Z").toEpochMilli()
    val day = 86400000L
    fun care(id: String, ago: Int, room: String = "laboratory", kind: MichiMemoryKind = MichiMemoryKind.CLEAN) = MichiEpisode(id, kind, now-ago*day, room)
    fun game(id: String, ago: Int, kind: MichiMemoryKind = MichiMemoryKind.SNAKE) = MichiEpisode(id, kind, now-ago*day, extraXp=3)
    val examples = (0..3).map { care("c$it",it) } + (0..2).map { game("g$it",it) } + (0..1).map { game("h$it",it,MichiMemoryKind.HANGMAN) } + (0..1).map { care("r$it",it,"studio",MichiMemoryKind.PLAY) }
    val memory = MichiMemory(episodes=examples)
    fun summarize(m: MichiMemory? = memory, time: Long = now) = MichiHabits.summarize(m,time,zone)
    val summary=summarize()
    verify(summary.room==MichiHabitEvidence("laboratory",4,4),"room evidence")
    verify(summary.game==MichiHabitEvidence(MichiFavorite.SNAKE,3,3),"game evidence")
    verify(summary.activity==MichiHabitEvidence(MichiHabitActivity.TERMINAL,4,4),"activity evidence")
    verify(summary.byRoom.keys==setOf("laboratory"),"per-room minimum")
    verify(summarize(null)==MichiHabitSummary(),"missing")
    verify(summarize(memory.copy(learning=false))==MichiHabitSummary(),"disabled")
    verify(summarize(memory.copy(highWater=now+1))==MichiHabitSummary(),"clock rollback")
    verify(summarize(time=now+30*day)==MichiHabitSummary(),"expired")
    verify(summarize(memory.edit(MichiMemoryEdit.Clear,now))==MichiHabitSummary(),"clear")
    verify(summarize(memory.edit(MichiMemoryEdit.Delete("game:g2"),now)).game==null,"delete changes inference")
    verify(summarize(memory.copy(episodes=examples+game("h2",2,MichiMemoryKind.HANGMAN))).game==null,"tie")
    verify(summarize(memory.copy(episodes=examples+care("future",-1))).room==summary.room,"future excluded")
    verify(summarize(MichiMemory(episodes=listOf(care("a",29),care("b",28),care("c",0)))).room?.days==3,"window boundary")
    verify(summarize(MichiMemory(episodes=listOf(care("a",30),care("b",28),care("c",0)))).room==null,"outside window")
    verify(summarize(MichiMemory(episodes=(0..2).map{care("a$it",it,kind=MichiMemoryKind.HEAL)}))==MichiHabitSummary(),"medical is not preference")
    verify(summarize(MichiMemory(episodes=(0..2).map{care("a$it",it,kind=MichiMemoryKind.WAKE)}))==MichiHabitSummary(),"wake not counted as rest")
    verify(summarize(MichiMemory(episodes=listOf(care("a",0,kind=MichiMemoryKind.FEED),care("b",1,kind=MichiMemoryKind.SOLAR),care("c",2,kind=MichiMemoryKind.SOLAR)))).activity?.value==MichiHabitActivity.FOOD,"food variants grouped")
    verify(summarize(MichiMemory(episodes=List(100){care("dup",it%3)})).room==null,"duplicate receipt")
    for (n in 0..100) {
        val same = List(n){care("same$it",0,"studio",MichiMemoryKind.PLAY)}
        val r=summarize(memory.copy(episodes=examples+same))
        verify(r.room?.value=="laboratory", "same day does not outweigh days $n")
        verify(r.activity?.value==MichiHabitActivity.TERMINAL,"same day activities $n")
        verify(summarize(MichiMemory(episodes=same))==MichiHabitSummary(),"same day alone $n")
    }
    val facts=MichiChatFacts("CURIOSO",70,70,70,70,70,100,false,false,false,memory,null)
    fun ask(q:String, m:MichiMemory=memory) = MichiConversation.respond(q,facts.copy(memory=m),now,zone).second
    verify("Laboratorio" in ask("¿Cuál es tu habitación favorita?"),"chat room")
    verify("Bug Eater" in ask("¿Cuál es tu juego favorito?"),"chat game")
    verify("Computador" in ask("¿Cuál es tu actividad favorita?"),"chat activity")
    verify("Hangman" in ask("juego favorito",memory.copy(favorite=MichiFavorite.HANGMAN)),"explicit beats inference")
    verify("No tengo" in ask("juego favorito",memory.copy(learning=false)),"disabled chat inference")
    verify("No tengo suficientes" in ask("habitación favorita",memory.edit(MichiMemoryEdit.Clear,now)),"clear chat inference")
    val targets=listOf(MichiTarget(1,0,2,MichiObject.TERMINAL),MichiTarget(2,0,2,MichiObject.SCRATCH),MichiTarget(3,0,2,MichiObject.FOUNTAIN),MichiTarget(4,0,2,MichiObject.BOWL),MichiTarget(5,0,2,MichiObject.BED),MichiTarget(6,0,2,MichiObject.MEDICAL),MichiTarget(7,0,2))
    val p=MichiPerception(MichiNeeds(90,90,90,90,90,90,false),targets,true,false,10000,style=MichiStyles.curious,wallTimeMs=now)
    var before=0;var after=0
    for(seed in 0 until 2000) {
        val a=MichiBrain.decide(p,MichiBrainMemory(),Random(seed))!!
        val b=MichiBrain.decide(p.copy(historicalObject=MichiObject.TERMINAL),MichiBrainMemory(),Random(seed))!!
        if(a.target?.objectKind==MichiObject.TERMINAL)before++
        if(b.target?.objectKind==MichiObject.TERMINAL)after++
        for(n in listOf(p.needs.copy(sick=true),p.needs.copy(hydration=10),p.needs.copy(hunger=10),p.needs.copy(energy=10),p.needs.copy(hygiene=10),p.needs.copy(happiness=10))) {
            val q=p.copy(needs=n)
            verify(MichiBrain.decide(q,MichiBrainMemory(),Random(seed))==MichiBrain.decide(q.copy(historicalObject=MichiObject.TERMINAL),MichiBrainMemory(),Random(seed)),"urgent priority unchanged $seed")
        }
    }
    verify(after>before,"history influences observation")
    verify(MichiPeriod.at(8)==MichiPeriod.MORNING && MichiQueryPeriod.TODAY.name=="TODAY","joint compile of routine and query periods")
    println("Fase 19: $checks comprobaciones JVM superadas. Selecciones PC sin/con historial: $before/$after de 2000.")
}
