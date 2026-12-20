package com.renea.arete_social.feature.tamagotchi.brain
fun main() {
    var checks = 0
    fun verify(ok: Boolean) { check(ok) { "check $checks" }; checks++ }
    val n = MichiNeeds(80,80,80,80,80,80,false)
    val base = MichiDecision(MichiAction.EXPLORE, MichiTarget(1,2,3), null, null,10,10000,1400)
    val scratch = MichiTarget(4,4,3,MichiObject.SCRATCH)
    val pc = MichiTarget(3,3,2,MichiObject.TERMINAL)
    val far = MichiTarget(5,5,4,MichiObject.SCRATCH)
    val medical = MichiTarget(2,2,1,MichiObject.MEDICAL)
    val targets = listOf(scratch,pc,far,medical)
    verify(MichiInitiative.followUp(base,n,targets,emptyList(),MichiStyles.energetic).target == scratch)
    verify(MichiInitiative.followUp(base,n,targets,listOf(4 to 4),MichiStyles.energetic).target == pc)
    verify(MichiInitiative.followUp(base,n,listOf(far,medical),emptyList(),null) == base)
    verify(MichiInitiative.followUp(base,n,targets,emptyList(),null).target == pc)
    for (action in MichiAction.entries) for (reason in MichiNeed.entries) {
        val original = base.copy(action=action,reason=reason)
        verify(MichiInitiative.followUp(original,n,targets,emptyList(),null)==original)
    }
    for (v in -1..100) {
        for ((needs,limit) in listOf(n.copy(hunger=v) to 30,n.copy(hydration=v) to 30,n.copy(energy=v) to 25,n.copy(happiness=v) to 30,n.copy(hygiene=v) to 30,n.copy(health=v) to 20)) {
            verify(MichiInitiative.calm(needs)==(v>limit))
            if(v<=limit) verify(MichiInitiative.followUp(base,needs,targets,emptyList(),null)==base)
        }
    }
    verify(!MichiInitiative.calm(n.copy(sick=true)))
    val wall = 1_800_000_000_000L
    fun ep(id:String,kind:MichiMemoryKind,age:Long) = MichiEpisode(id,kind,wall-age,if(kind.isGame) null else "studio",if(kind.isGame) 1 else null)
    val mem = MichiMemory(episodes=listOf(ep("a",MichiMemoryKind.SNAKE,1),ep("b",MichiMemoryKind.SNAKE,2),ep("c",MichiMemoryKind.DRINK,3)))
    var session = MichiInitiativeSession(1000)
    for (t in 0L..91_000L step 100L) verify(session.permits(t)==(t>=91_000))
    verify(session.candidate(mem,wall,90999)==null)
    verify(session.candidate(mem.copy(learning=false),wall,91000)==null)
    verify(session.candidate(mem.copy(highWater=wall+1),wall,91000)==null)
    verify(session.candidate(MichiMemory(),wall,91000)==null)
    verify(session.candidate(MichiMemory(episodes=listOf(ep("old",MichiMemoryKind.SNAKE,MichiInitiativeSession.MAX_AGE+1))),wall,91000)==null)
    verify(session.candidate(MichiMemory(episodes=listOf(ep("future",MichiMemoryKind.SNAKE,-1))),wall,91000)==null)
    val first = session.candidate(mem,wall,91000)!!
    verify(first.source=="game:a")
    session=session.shown(first,91000)
    verify(session.shown(first,211000)==session)
    verify(session.candidate(mem,wall,210999)==null)
    val second = session.candidate(mem,wall,211000)!!
    verify(second.source=="care:c")
    session=session.shown(second,211000)
    verify(session.candidate(mem,wall,9999999)==null)
    verify(!session.permits(0))
    verify(session.sources.size==2)
    println("$checks comprobaciones de iniciativa correctas")
}
