import com.renea.arete_social.feature.tamagotchi.brain.*
import java.security.*
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlin.coroutines.*
private fun <T> runNow(block: suspend () -> T): T {
    var outcome: Result<T>? = null
    block.startCoroutine(object : Continuation<T> { override val context = EmptyCoroutineContext; override fun resumeWith(result: Result<T>) { outcome = result } })
    return checkNotNull(outcome).getOrThrow()
}
fun main() = runNow {
    var checks = 0
    fun v(b: Boolean) { check(b) { "Fallo ${checks+1}" }; checks++ }
    val gen=KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
    val a=gen.generateKeyPair(); val b=gen.generateKeyPair(); val c=gen.generateKeyPair()
    fun key(k: KeyPair) = Base64.getEncoder().encodeToString(k.public.encoded)
    fun sign(k: KeyPair,s: String) = Base64.getEncoder().encodeToString(Signature.getInstance("SHA256withECDSA").run { initSign(k.private); update(s.toByteArray()); sign() })
    val alice=MichiPeer("alice","michi-a",1); val bob=MichiPeer("bob","michi-b",2)
    var now=1_800_000_000_000L; var allowed=true; var writeAllowed=true
    var revokeDuringWrite=false; var left=MichiEncounterLedger(); var right=MichiEncounterLedger(); var writesA=0; var writesB=0
    fun endpoint(sender: Boolean) = MichiExchangeCoordinator(if(sender) alice else bob, if(sender) bob else alice,
        key(if(sender) a else b),key(if(sender) b else a),sender,{now},{allowed},{sign(if(sender) a else b,it)},
        incoming@{r, auth ->
            if (!writeAllowed || sender) return@incoming false
            val next=right.accept(r,auth()?:return@incoming false,now)?:return@incoming false
            right=next; writesB++; if(revokeDuringWrite) allowed=false; true
        }, outgoing@{r, permit ->
            if (!writeAllowed || !sender || !permit()) return@outgoing false
            val next=left.acceptOutgoing(r,alice,bob,key(a),key(b),now)?:return@outgoing false
            left=next; writesA++; true
        })
    suspend fun handshake(x:MichiExchangeCoordinator,y:MichiExchangeCoordinator): Pair<String,String> {
        val hello=checkNotNull(x.begin()); val reply=checkNotNull(y.receive(hello)); v(y.receive(hello)==null)
        v(x.receive(reply)==null); v(x.status()==MichiExchangeState.READY_PROPOSAL); return hello to reply
    }
    suspend fun offer(x:MichiExchangeCoordinator,y:MichiExchangeCoordinator): String {
        val raw=checkNotNull(x.propose(MichiMessageKind.GREETING)); v(y.receive(raw)==null);v(y.pending().size==1);v(y.receive(raw)==null);return y.pending().single().proposal.message.id
    }
    val x=endpoint(true);val y=endpoint(false)
    v(x.propose(MichiMessageKind.GREETING)==null);v(y.begin()==null);v(y.acceptExplicitly("fake")==null)
    handshake(x,y);val id=offer(x,y);v(writesA==0&&writesB==0);v(y.acceptExplicitly("wrong")==null)
    val ack=checkNotNull(y.acceptExplicitly(id));v(y.status()==MichiExchangeState.SAVED_LOCAL);v(writesB==1&&writesA==0)
    v(y.acceptExplicitly(id)==null);v(x.receive(ack)==null);v(x.status()==MichiExchangeState.CONFIRMED);v(writesA==1)
    v(left.receipts==right.receipts);v(x.receive(ack)==null);v(writesA==1)
    val r=left.receipts.single();v(left.acceptOutgoing(r,alice,bob,key(a),key(b),now)==null)
    v(left.clearHistory(now).acceptOutgoing(r,alice,bob,key(a),key(b),now)==null)
    v(MichiEncounterLedger().acceptOutgoing(r,bob,alice,key(b),key(a),now)==null)
    v(MichiEncounterLedger().acceptOutgoing(r,alice,bob,key(a),key(c),now)==null)
    v(MichiEncounterLedger().acceptOutgoing(r.copy(acceptedAt=now+1),alice,bob,key(a),key(b),now)==null)
    v(MichiEncounterLedger().acceptOutgoing(r.copy(senderSignature="x"),alice,bob,key(a),key(b),now)==null)
    v(MichiEncounterLedger().acceptOutgoing(r,alice,bob,key(a),key(b),now+20_000)==null)
    now+=61_000
    val x2=endpoint(true);val y2=endpoint(false);handshake(x2,y2);val id2=offer(x2,y2)
    v(y2.rejectExplicitly(id2));v(y2.pending().isEmpty());v(y2.acceptExplicitly(id2)==null);v(writesB==1)
    val x3=endpoint(true);val y3=endpoint(false);handshake(x3,y3);val id3=offer(x3,y3)
    allowed=false;v(y3.acceptExplicitly(id3)==null);allowed=true;v(y3.status()==MichiExchangeState.CLOSED);v(writesB==1)
    val x4=endpoint(true);val y4=endpoint(false);handshake(x4,y4);val id4=offer(x4,y4)
    writeAllowed=false;v(y4.acceptExplicitly(id4)==null);v(y4.status()==MichiExchangeState.CLOSED);v(writesB==1);writeAllowed=true
    val x5=endpoint(true);val y5=endpoint(false);handshake(x5,y5);val id5=offer(x5,y5)
    revokeDuringWrite=true;v(y5.acceptExplicitly(id5)==null);v(writesB==2);v(writesA==1);allowed=true;revokeDuringWrite=false
    now+=61_000
    val x6=endpoint(true);val y6=endpoint(false);handshake(x6,y6);val id6=offer(x6,y6)
    val ack6=checkNotNull(y6.acceptExplicitly(id6));writeAllowed=false;v(x6.receive(ack6)==null);v(x6.status()==MichiExchangeState.CLOSED);v(writesA==1);writeAllowed=true
    val x7=endpoint(true);val y7=endpoint(false);handshake(x7,y7);val id7=offer(x7,y7);now+=60_000
    v(y7.pending().isEmpty());v(y7.acceptExplicitly(id7)==null);v(y7.status()==MichiExchangeState.CLOSED)
    val x8=endpoint(true);now--;v(x8.begin()==null);now+=2;v(x8.status()==MichiExchangeState.CLOSED)
    println("Fase 21A: $checks comprobaciones superadas (ECDSA real, escritura y enlace simulados).")
}
