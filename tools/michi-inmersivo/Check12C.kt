import com.renea.arete_social.feature.tamagotchi.brain.*
import java.security.*
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlin.coroutines.*
private fun <T> immediate(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(object : Continuation<T> {
        override val context = EmptyCoroutineContext
        override fun resumeWith(value: Result<T>) { result = value }
    })
    return checkNotNull(result).getOrThrow()
}
fun main() {
    var checks = 0
    fun verify(ok: Boolean) { check(ok) { "Fallo ${checks+1}" }; checks++ }
    val gen = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
    val a = gen.generateKeyPair(); val b = gen.generateKeyPair(); val evil = gen.generateKeyPair()
    fun key(k: KeyPair) = Base64.getEncoder().encodeToString(k.public.encoded)
    fun sign(k: KeyPair, text: String) = Base64.getEncoder().encodeToString(Signature.getInstance("SHA256withECDSA").run {
        initSign(k.private); update(text.toByteArray(Charsets.UTF_8)); sign()
    })
    var now = 1_800_000_000_000L
    val sender = MichiPeer("owner-a", "cat-a", 1); val local = MichiPeer("owner-b", "cat-b", 2)
    fun trust(peer: MichiPeer = sender) = MichiLiveTrust(MichiMessageAuthorization(local, peer, true, false, true, false, now, true), key(a), key(b))
    fun proposal(id: String = "message123456789", peer: MichiPeer = sender): MichiSignedProposal {
        val msg = MichiStructuredMessage(1,id,peer,local,MichiMessageKind.GREETING,now,now+60_000)
        val p = MichiSignedProposal(msg, "")
        return p.copy(signature = sign(a,p.unsignedReceipt(now).proposalData()))
    }
    fun session() = MichiSocialSession(local) { now }
    var ledger = MichiEncounterLedger(); var writes = 0
    fun accept(s: MichiSocialSession, p: MichiSignedProposal, live: () -> MichiLiveTrust? = { trust() }, signer: KeyPair = b,
               beforeCommit: () -> Unit = {}, afterCommit: () -> Unit = {}, write: Boolean = true) = immediate {
        s.accept(p.message.id,live,{ sign(signer,it) }) commit@{ receipt, authorize ->
            beforeCommit()
            val auth = authorize() ?: return@commit false
            val next = ledger.accept(receipt,auth,now) ?: return@commit false
            if (!write) return@commit false
            ledger = next; writes++; afterCommit(); true
        }
    }
    val p = proposal(); val s = session()
    verify(s.offer(p,trust())); verify(s.requests().size==1); verify(writes==0)
    verify(!s.offer(p,trust())); verify(!s.offer(proposal("another123456789"),trust()))
    val receipt = accept(s,p); verify(receipt!=null); verify(writes==1); verify(ledger.receipts.single()==receipt)
    verify(s.requests().isEmpty()); verify(accept(s,p)==null); verify(!s.offer(p,trust())); verify(writes==1)
    fun fresh(): Pair<MichiSocialSession,MichiSignedProposal> { now+=61_000; ledger=MichiEncounterLedger(); val ss=session(); val pp=proposal(); verify(ss.offer(pp,trust())); return ss to pp }
    run { val (ss,pp)=fresh(); verify(ss.reject(pp.message.id)); verify(!ss.reject(pp.message.id)); verify(!ss.offer(pp,trust())); verify(accept(ss,pp)==null) }
    run { val (ss,pp)=fresh(); now+=60_000; verify(ss.requests().isEmpty()); verify(accept(ss,pp)==null) }
    run { val (ss,pp)=fresh(); now--; verify(ss.requests().isEmpty()); now+=2; verify(!ss.offer(pp,trust())) }
    run { val (ss,pp)=fresh(); ss.close(); verify(accept(ss,pp)==null); verify(!ss.offer(pp,trust())) }
    run { val (ss,pp)=fresh(); verify(accept(ss,pp,signer=evil)==null); verify(!ss.offer(pp,trust())) }
    run { val (ss,pp)=fresh(); val w=writes; verify(accept(ss,pp,write=false)==null); verify(writes==w); verify(!ss.offer(pp,trust())) }
    run { val (ss,pp)=fresh(); val w=writes; verify(accept(ss,pp,beforeCommit={ss.close()})==null); verify(writes==w) }
    run { val (ss,pp)=fresh(); val w=writes; verify(accept(ss,pp,afterCommit={ss.close()})==null); verify(writes==w+1) }
    run { val (ss,pp)=fresh(); val w=writes; verify(accept(ss,pp,beforeCommit={now+=20_000})==null); verify(writes==w) }
    run { val (ss,pp)=fresh(); var allowed=true; val w=writes; verify(accept(ss,pp,live={if(allowed) trust() else null},beforeCommit={allowed=false})==null); verify(writes==w) }
    run { val (ss,pp)=fresh(); verify(accept(ss,pp,live={trust().copy(senderKey=key(evil))})==null) }
    for (friend in listOf(false,true)) for (remote in listOf(false,true)) for (blocked in listOf(false,true)) for (fg in listOf(false,true)) {
        val ss=session(); val t=trust(); verify(ss.offer(proposal(),t.copy(authorization=t.authorization.copy(friendshipConfirmed=friend,remoteConsentVerified=remote,blocked=blocked,foreground=fg)))==(friend&&remote&&!blocked&&fg))
    }
    run { val ss=session(); val pp=proposal(); verify(!ss.offer(pp.copy(signature="bad"),trust())); verify(!ss.offer(pp,trust().copy(senderKey=key(evil)))); verify(!ss.offer(pp,trust().copy(localKey=key(a)))) }
    run { val ss=session(); for(i in 0..8) { val peer=sender.copy(owner="peer-$i"); verify(ss.offer(proposal("message12345678$i",peer),trust(peer))==(i<8)) }; verify(ss.requests().size==8) }
    val facts = MichiChatFacts("CURIOSO",90,90,90,90,90,90,false,false,false,null,null)
    verify(MichiSocialPreview.answer(MichiSocialIntent.HISTORY,facts,now).contains("No puedo verificar"))
    verify(MichiSocialPreview.answer(MichiSocialIntent.HISTORY,facts.copy(confirmedEncounters=0),now).contains("No tengo encuentros"))
    verify(MichiSocialPreview.answer(MichiSocialIntent.HISTORY,facts.copy(confirmedEncounters=2),now).contains("2 encuentro"))
    println("Fase 12C: $checks comprobaciones superadas (firmas ECDSA reales; almacenamiento simulado).")
}
