import com.renea.arete_social.feature.tamagotchi.brain.*
import java.security.*
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlin.coroutines.*
import kotlin.random.Random
private fun <T> runNow(block: suspend () -> T): T {
    var outcome: Result<T>? = null
    block.startCoroutine(object : Continuation<T> { override val context = EmptyCoroutineContext; override fun resumeWith(result: Result<T>) { outcome = result } })
    return checkNotNull(outcome).getOrThrow()
}
fun main() = runNow {
    var checks=0
    fun v(b:Boolean){check(b){"Fallo ${checks+1}"};checks++}
    val gen=KeyPairGenerator.getInstance("EC").apply{initialize(ECGenParameterSpec("secp256r1"))}
    val a=gen.generateKeyPair(); val b=gen.generateKeyPair();val c=gen.generateKeyPair()
    fun key(k:KeyPair)=Base64.getEncoder().encodeToString(k.public.encoded)
    fun sign(k:KeyPair,s:String)=Base64.getEncoder().encodeToString(Signature.getInstance("SHA256withECDSA").run{initSign(k.private);update(s.toByteArray());sign()})
    val alice=MichiPeer("alice","michi-a",123);val bob=MichiPeer("bob","michi-b",456)
    var now=1_800_000_000_000L;var allowA=true;var allowB=true
    fun x(remote:KeyPair=b)=MichiIdentitySession(alice,bob.owner,key(a),key(remote),true,{now},{allowA},{sign(a,it)})
    fun y(remote:KeyPair=a)=MichiIdentitySession(bob,alice.owner,key(b),key(remote),false,{now},{allowB},{sign(b,it)})
    fun decode(raw:String)=raw.split('.').map{String(Base64.getUrlDecoder().decode(it),Charsets.UTF_8)}
    val x=x();val y=y();v(x.remote()==null);v(y.remote()==null);v(y.begin()==null)
    val hello=checkNotNull(x.begin());v(decode(hello).size==7);v(x.begin()==null)
    val challenge=checkNotNull(y.receive(hello));v(decode(challenge).size==7);v(y.remote()==null);v(y.receive(hello)==null)
    val proof=checkNotNull(x.receive(challenge));v(decode(proof)[6]==alice.character);v(x.remote()==null);v(x.receive(challenge)==null)
    val identity=checkNotNull(y.receive(proof));v(y.remote()==alice);v(decode(identity)[6]==bob.character);v(y.receive(proof)==null)
    v(x.receive(identity)==null);v(x.remote()==bob);v(x.receive(identity)==null)
    val replay=y();val replayChallenge=checkNotNull(replay.receive(hello));v(decode(replayChallenge).size==7);v(replayChallenge!=challenge);v(replay.receive(proof)==null);v(replay.remote()==null)
    val x2=x();val h2=checkNotNull(x2.begin());v(h2!=hello);v(x2.receive(challenge)==null);v(x2.remote()==null)
    v(y(c).receive(hello)==null);val wrong=x(c);val hw=checkNotNull(wrong.begin());val cw=checkNotNull(y().receive(hw));v(wrong.receive(cw)==null)
    val revoked=y();val rc=checkNotNull(revoked.receive(hello));v(decode(rc).size==7);allowB=false;v(revoked.receive(proof)==null);allowB=true;v(revoked.receive(hello)==null)
    val exp=x();v(exp.begin()!=null);now+=60_000;v(exp.remote()==null);v(exp.begin()==null)
    val rollback=y();now--;v(rollback.receive(hello)==null);now++
    val malformed=y();val rng=Random(21);repeat(1000){val raw=List(rng.nextInt(1,150)){"abc.012!?-_"[rng.nextInt(11)]}.joinToString("");v(malformed.receive(raw)==null);v(malformed.remote()==null)}
    v(malformed.receive("a".repeat(2049))==null)
    val t=y();val fields=hello.split('.').toMutableList();fields[2]=Base64.getUrlEncoder().withoutPadding().encodeToString("mallory".toByteArray());v(t.receive(fields.joinToString("."))==null)
    // End-to-end handoff of authenticated identities to the actual phase-21A coordinator.
    val i=x();val j=y();val h=checkNotNull(i.begin());val ch=checkNotNull(j.receive(h));val p=checkNotNull(i.receive(ch));val r=checkNotNull(j.receive(p));i.receive(r)
    var left=MichiEncounterLedger();var right=MichiEncounterLedger()
    val em=MichiExchangeCoordinator(alice,checkNotNull(i.remote()),key(a),key(b),true,{now},{allowA},{sign(a,it)}, {_,_->false}, {receipt,auth->
        if(!auth()) false else left.acceptOutgoing(receipt,alice,bob,key(a),key(b),now)?.let{left=it;true}?:false })
    val re=MichiExchangeCoordinator(bob,checkNotNull(j.remote()),key(b),key(a),false,{now},{allowB},{sign(b,it)}, {receipt,auth->
        auth()?.let{right.accept(receipt,it,now)}?.let{right=it;true}?:false }, {_,_->false})
    val hello2=checkNotNull(em.begin());val reply2=checkNotNull(re.receive(hello2));em.receive(reply2);v(em.status()==MichiExchangeState.READY_PROPOSAL)
    re.receive(checkNotNull(em.propose(MichiMessageKind.GREETING)));v(re.pending().size==1);v(left.receipts.isEmpty()&&right.receipts.isEmpty())
    val ack=checkNotNull(re.acceptExplicitly(re.pending().single().proposal.message.id));em.receive(ack)
    v(em.status()==MichiExchangeState.CONFIRMED);v(left.receipts.size==1&&left.receipts==right.receipts)
    i.close();v(i.remote()==null);j.close();v(j.remote()==null)
    println("Fase 21B: $checks comprobaciones superadas (identificación ECDSA real; transporte y almacenamiento simulados).")
}
