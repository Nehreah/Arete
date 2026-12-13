import com.renea.arete_social.feature.tamagotchi.brain.*
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

fun main() {
    var count = 0
    fun verify(value: Boolean) { check(value) { "Fallo ${count+1}" }; count++ }
    val gen = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
    val senderKey = gen.generateKeyPair(); val recipientKey = gen.generateKeyPair(); val attacker = gen.generateKeyPair()
    fun publicKey(k: KeyPair) = Base64.getEncoder().encodeToString(k.public.encoded)
    fun sign(k: KeyPair, data: String) = Base64.getEncoder().encodeToString(Signature.getInstance("SHA256withECDSA").run {
        initSign(k.private); update(data.toByteArray(Charsets.UTF_8)); sign()
    })
    val now = 1_800_000_000_000L
    val sender = MichiPeer("owner-a", "cat-a", 1L); val local = MichiPeer("owner-b", "cat-b", 2L)
    val msg = MichiStructuredMessage(1,"abcdefgh12345678",sender,local,MichiMessageKind.GREETING,now-1000,now+59000)
    val a = MichiEncounterAuthorization(MichiMessageAuthorization(local,sender,true,true,true,false,now,true),msg.id,publicKey(senderKey),publicKey(recipientKey))
    fun signed(m: MichiStructuredMessage, at: Long, sk: KeyPair = senderKey, rk: KeyPair = recipientKey): MichiEncounterReceipt {
        val r = MichiEncounterReceipt(m,at,"", "")
        val p = r.copy(senderSignature=sign(sk,r.proposalData()))
        return p.copy(recipientSignature=sign(rk,p.acceptanceData()))
    }
    val r = signed(msg,now); val empty = MichiEncounterLedger()
    val stored = checkNotNull(empty.accept(r,a,now)); verify(stored.receipts == listOf(r)); verify(stored.replay.size==1)
    verify(stored.accept(r,a,now)==null)
    val cleared = stored.clearHistory(now); verify(cleared.receipts.isEmpty()); verify(cleared.accept(r,a,now)==null)
    verify(cleared.replay==stored.replay); verify(stored.pruned(now+MichiEncounterLedger.RETENTION).receipts.isEmpty())
    verify(stored.pruned(now+59000).replay.isEmpty())
    verify(empty.accept(r,a.copy(approvedMessageId="different"),now)==null)
    for (friend in listOf(false,true)) for (localConsent in listOf(false,true)) for (remoteConsent in listOf(false,true))
      for (blocked in listOf(false,true)) for (foreground in listOf(false,true)) for (identity in listOf(false,true)) {
        val auth=a.copy(messageAuth=a.messageAuth.copy(friendshipConfirmed=friend,localConsent=localConsent,remoteConsentVerified=remoteConsent,
            blocked=blocked,foreground=foreground,authenticatedSender=if(identity)sender else sender.copy(birth=9)))
        verify((empty.accept(r,auth,now)!=null)==(friend&&localConsent&&remoteConsent&&!blocked&&foreground&&identity))
      }
    for (altered in listOf(msg.copy(id="0123456789abcdef"),msg.copy(kind=MichiMessageKind.GAME_INVITATION),
        msg.copy(issuedAt=now-500),msg.copy(expiresAt=now+58000),msg.copy(sender=sender.copy(character="other")),
        msg.copy(recipient=local.copy(birth=3)))) {
        val auth=a.copy(approvedMessageId=altered.id,messageAuth=a.messageAuth.copy(local=altered.recipient,authenticatedSender=altered.sender))
        verify(empty.accept(r.copy(message=altered),auth,now)==null)
    }
    for (bad in listOf(r.copy(acceptedAt=now-1),r.copy(senderSignature="bad"),r.copy(recipientSignature="bad"),
      signed(msg,now,attacker,recipientKey),signed(msg,now,senderKey,attacker),r.copy(senderSignature="a".repeat(257)))) verify(empty.accept(bad,a,now)==null)
    verify(empty.accept(r,a.copy(senderVerifiedKey=publicKey(attacker)),now)==null)
    verify(empty.accept(r,a.copy(localVerifiedKey=publicKey(attacker)),now)==null)
    verify(empty.accept(r,a.copy(senderVerifiedKey="broken"),now)==null)
    verify(empty.accept(r,a.copy(localVerifiedKey=publicKey(senderKey)),now)==null)
    for (age in listOf(0L,1L,19999L,20000L,59000L,60000L)) {
        val t=now+age; val auth=a.copy(messageAuth=a.messageAuth.copy(consentCheckedAt=t))
        verify((empty.accept(r,auth,t)!=null)==(age<20000L))
    }
    for (delta in listOf(1L,29999L,30000L,59000L,60000L)) {
        val t=now+delta; val m=msg.copy(id="newmessage12345678",issuedAt=t-1,expiresAt=t+1000)
        val auth=a.copy(approvedMessageId=m.id,messageAuth=a.messageAuth.copy(consentCheckedAt=t))
        val receipt=signed(m,t)
        verify((stored.accept(receipt,auth,t)!=null)==(delta>=30000L))
        verify((cleared.accept(receipt,auth,t)!=null)==(delta>=30000L))
    }
    val shortMsg=msg.copy(expiresAt=now+1); val short=signed(shortMsg,now)
    val late=checkNotNull(empty.accept(short,a,now)); verify(late.pruned(now+1).replay.size==1)
    verify(late.pruned(now+30000).replay.isEmpty())
    verify(stored.accept(r,a,now-1)==null)
    verify(empty.copy(replay=List(MichiEncounterLedger.MAX_REPLAY){MichiEncounterReplay("id$it","peer$it",now,now+1000)}).accept(r,a,now)==null)
    val history=empty.copy(receipts=List(MichiEncounterLedger.MAX_HISTORY){r.copy(message=msg.copy(id="past$it"))})
    verify(history.accept(r,a,now)?.receipts?.size==MichiEncounterLedger.MAX_HISTORY)
    val keys=(1L..500L).map{MichiEncounterLedger.key(local.copy(birth=it))}.toSet()
    verify(keys.size==500);verify(MichiEncounterLedger.key(local)!=MichiEncounterLedger.key(local.copy(owner="other")))
    verify(MichiEncounterLedger.key(local)!=MichiEncounterLedger.key(local.copy(character="other")))
    println("Fase 12B: $count comprobaciones superadas, con firmas ECDSA reales generadas en JVM.")
}
