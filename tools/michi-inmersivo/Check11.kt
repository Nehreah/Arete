import com.renea.arete_social.feature.tamagotchi.brain.*
import java.time.ZoneId

fun main() {
    val now = 1_800_000_000_000L
    val zone = ZoneId.of("America/Bogota")
    var checks = 0
    fun verify(ok: Boolean) { check(ok) { "Check ${checks+1}" }; checks++ }
    val all = MichiContextKind.entries.toSet()
    val base = MichiContextFact(MichiContextKind.FRIEND,"f1","Persona A",now-100,now+1000,true,true)
    val facts = MichiChatFacts("CURIOSO",50,50,50,50,50,50,false,false,false,null,null)
    fun context(vararg facts: MichiContextFact) = MichiContextSnapshot("mine",now,facts.toList())
    fun answer(c: MichiContextSnapshot?, q: String, enabled: Boolean = true, owner: String = "mine") =
        MichiConversation.respond(q,facts.copy(context=c, ownerId=owner, contextEnabled=enabled),now,zone).second
    verify("Persona A" in answer(context(base),"amigos"))
    verify("Persona A" !in answer(context(base),"amigos",false))
    verify("Persona A" !in answer(context(base),"amigos",owner="other"))
    verify("Persona A" !in answer(context(base),"eventos"))
    verify(MichiAccessPolicy.requested("Amigas, michis, eventos, grupos y lugares") == all)
    verify(MichiAccessPolicy.requested("¿Qué hiciste hoy?").isEmpty())
    verify(MichiConversation.topic("¿Hay novedades?") == MichiChatTopic.SOCIAL)
    verify(MichiConversation.topic("amistades") == MichiChatTopic.SOCIAL)
    for (kind in all) for (public in listOf(false,true)) for (authorized in listOf(false,true)) for (blocked in listOf(false,true))
        for (observed in listOf(0L,now-300001,now-300000,now-299999,now,now+1))
            for (expires in listOf(now-1,now,now+1,now+20000)) for (event in listOf(null,now-1,now,now+1)) {
                val f=base.copy(kind=kind,public=public,authorized=authorized,blocked=blocked,observedAt=observed,expiresAt=expires,eventAt=event)
                val expected=public && authorized && !blocked && observed > 0 && observed <= now && now-observed<300000 && expires>now && (kind!=MichiContextKind.EVENT || (event?:0)>now)
                verify(MichiAccessPolicy.eligible(f,now)==expected)
                verify(MichiAccessPolicy.visible(context(f),"mine",all,now).isNotEmpty()==expected)
            }
    for (offset in listOf(-20001L,-20000,-19999,-1,0,1)) {
        val c=context(base).copy(capturedAt=now+offset)
        verify(MichiAccessPolicy.visible(c,"mine",all,now).isNotEmpty()==(offset<=0 && offset> -20000))
    }
    val many=(1..20).map { base.copy(sourceId="f$it", title="Name $it") }
    verify(MichiAccessPolicy.visible(context(*many.toTypedArray()),"mine",all,now).size==5)
    verify(MichiAccessPolicy.visible(context(base,base),"mine",all,now).size==1)
    verify(MichiAccessPolicy.visible(context(base.copy(sourceId="")),"mine",all,now).isEmpty())
    verify(MichiAccessPolicy.text("a\u0000\u202E\n b") == "a b")
    verify(MichiAccessPolicy.text("x".repeat(400)).length==80)
    val event=base.copy(kind=MichiContextKind.EVENT,title="Feria",eventAt=now+10)
    verify("Feria" in answer(context(event),"eventos"))
    val turn=MichiChatTurn("s",now,"amigos","Persona A",MichiChatTopic.SOCIAL)
    verify(MichiChatHistory(save=true).append(turn,now).turns.isEmpty())
    verify(MichiChatHistory(save=true,turns=listOf(turn)).normalized(now).turns.isEmpty())
    val ordinary=turn.copy(id="normal",topic=MichiChatTopic.GREETING)
    verify(MichiChatHistory(save=true).append(ordinary,now).turns==listOf(ordinary))
    println("Fase 11: $checks comprobaciones JVM de filtrado, vigencia, selección y no persistencia superadas.")
}
