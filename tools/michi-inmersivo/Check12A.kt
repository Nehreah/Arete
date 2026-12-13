import com.renea.arete_social.feature.tamagotchi.brain.*
import java.time.ZoneId
fun main() {
    var count=0
    fun verify(value: Boolean) { check(value) { "Fallo ${count+1}" }; count++ }
    val now=1_800_000_000_000L
    val zone=ZoneId.of("America/Bogota")
    val pet=MichiContextFact(MichiContextKind.PET,"pet1","Michi de Ejemplo",now-100,now+1000,true,true,detail="DETALLE_NO_USAR")
    val base=MichiChatFacts("CURIOSO",50,50,50,50,50,50,false,false,false,null,null)
    val q="Simula una conversación entre Michis"
    for (t in listOf("ENERGETICO","TRANQUILO","CURIOSO","SOCIABLE","GLOTON","ARTISTA"))
      for (enabled in listOf(false,true)) for (same in listOf(false,true)) for (public in listOf(false,true))
      for (authorized in listOf(false,true)) for (blocked in listOf(false,true)) for (fresh in listOf(false,true)) {
        val f=pet.copy(public=public,authorized=authorized,blocked=blocked,expiresAt=if(fresh) now+1000 else now)
        val facts=base.copy(temperament=t,contextEnabled=enabled,ownerId="mine",context=MichiContextSnapshot(if(same) "mine" else "other",now,listOf(f)))
        val (topic,reply)=MichiConversation.respond(q,facts,now,zone)
        verify(topic==MichiChatTopic.SOCIAL)
        verify(reply.startsWith("SIMULACIÓN FICTICIA"))
        verify(("Michi de Ejemplo" in reply)==(enabled&&same&&public&&authorized&&!blocked&&fresh))
        verify("DETALLE_NO_USAR" !in reply)
        verify(MichiChatHistory(save=true).append(MichiChatTurn("id",now,q,reply,topic),now).turns.isEmpty())
      }
    for (query in listOf("¿Has hablado con ellos?","¿Qué encuentros con michis recuerdas?","¿Has recibido mensajes?")) {
        val (topic,reply)=MichiConversation.respond(query,base,now,zone)
        verify(topic==MichiChatTopic.SOCIAL && "No puedo verificar" in reply)
    }
    for (query in listOf("Envía un mensaje a otro Michi","Invita a mis amigos","Manda mensajes")) {
        val (topic,reply)=MichiConversation.respond(query,base,now,zone)
        verify(topic==MichiChatTopic.SOCIAL && "No he enviado" in reply)
    }
    verify(MichiContextKind.PET in MichiAccessPolicy.requested("Simula una conversación"))
    val sender=MichiPeer("friend","cat1",1); val recipient=MichiPeer("mine","cat2",2)
    val msg=MichiStructuredMessage(1,"1234567890123456",sender,recipient,MichiMessageKind.GREETING,now-1000,now+1000)
    val auth=MichiMessageAuthorization(recipient,sender,true,true,true,false,now,true)
    for (friend in listOf(false,true)) for (local in listOf(false,true)) for (remote in listOf(false,true))
      for (blocked in listOf(false,true)) for (foreground in listOf(false,true)) for (identity in listOf(false,true))
      for (consent in listOf(now,now-19999,now-20000,now+1)) for (duplicate in listOf(false,true))
      for (last in listOf(null,now-30000,now-29999,now+1)) {
        val a=auth.copy(friendshipConfirmed=friend,localConsent=local,remoteConsentVerified=remote,blocked=blocked,foreground=foreground,
          authenticatedSender=if(identity)sender else sender.copy(birth=99),consentCheckedAt=consent)
        val expected=friend&&local&&remote&&!blocked&&foreground&&identity&&consent<=now&&now-consent<20000&&!duplicate&&(last==null||last==now-30000)
        verify(MichiSocialMessagePolicy.accepts(msg,a,now,if(duplicate)setOf(msg.id) else emptySet(),last)==expected)
      }
    for (m in listOf(msg.copy(version=2),msg.copy(id="x"),msg.copy(recipient=recipient.copy(birth=3)),msg.copy(expiresAt=now),msg.copy(issuedAt=now+1),msg.copy(expiresAt=now+60001),msg.copy(sender=recipient)))
        verify(!MichiSocialMessagePolicy.accepts(m,auth,now,emptySet(),null))
    verify(MichiSocialMessagePolicy.accepts(msg,auth,now,emptySet(),null))
    println("Fase 12A: $count comprobaciones de simulación, no persistencia y política de mensajes superadas.")
}
