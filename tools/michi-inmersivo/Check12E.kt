import com.renea.arete_social.feature.tamagotchi.brain.*
import java.security.*
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlin.coroutines.*
private fun <T> runNow(block: suspend () -> T): T {
    var r: Result<T>? = null
    block.startCoroutine(object : Continuation<T> { override val context = EmptyCoroutineContext; override fun resumeWith(result: Result<T>) { r=result } })
    return checkNotNull(r).getOrThrow()
}
fun main() {
    var checks=0
    fun v(b:Boolean){check(b){"Fallo ${checks+1}"};checks++}
    val gen=KeyPairGenerator.getInstance("EC").apply{initialize(ECGenParameterSpec("secp256r1"))}
    val a=gen.generateKeyPair();val b=gen.generateKeyPair();val evil=gen.generateKeyPair()
    fun key(k:KeyPair)=Base64.getEncoder().encodeToString(k.public.encoded)
    fun sign(k:KeyPair,s:String)=Base64.getEncoder().encodeToString(Signature.getInstance("SHA256withECDSA").run{initSign(k.private);update(s.toByteArray());sign()})
    val alice=MichiPeer("owner-a","cat-á",1);val bob=MichiPeer("owner-b","cat-b",2)
    var t=1_800_000_000_000L;var allowed=true
    fun sender()=MichiWireSession(alice,bob,key(a),key(b),true,{t},{allowed},{sign(a,it)})
    fun receiver()=MichiWireSession(bob,alice,key(b),key(a),false,{t},{allowed},{sign(b,it)})
    fun handshake(x:MichiWireSession,y:MichiWireSession):Pair<String,String>{val h=checkNotNull(x.begin());val r=checkNotNull(y.reply(h));v(x.receiveReply(r));return h to r}
    val x=sender();val y=receiver();v(x.propose(MichiMessageKind.GREETING)==null)
    val (hello,reply)=handshake(x,y);v(!x.receiveReply(reply));v(y.reply(hello)==null);v(y.trust()==null)
    val raw=checkNotNull(x.propose(MichiMessageKind.GREETING));val frame=checkNotNull(MichiSocialWire.decode(raw))
    v(MichiSocialWire.encode(frame)==raw);v(x.propose(MichiMessageKind.GREETING)==null)
    val p=checkNotNull(y.receiveProposal(raw));v(y.receiveProposal(raw)==null);v(p.message.sender==alice);v(p.message.recipient==bob)
    val coord=MichiSocialSession(bob){t};v(coord.offer(p,checkNotNull(y.trust())));v(coord.requests().size==1)
    var ledger=MichiEncounterLedger();var writes=0
    val receipt=checkNotNull(runNow{coord.accept(p.message.id,y::trust,{sign(b,it)}) commit@{r,auth->
        val next=ledger.accept(r,auth()?:return@commit false,t)?:return@commit false
        ledger=next;writes++;true
    }})
    v(writes==1);v(ledger.receipts.single()==receipt)
    val ack=checkNotNull(y.acknowledge(receipt));v(x.receiveReceipt(ack)==receipt);v(x.receiveReceipt(ack)==null);v(y.acknowledge(receipt)==null)
    v(MichiSocialWire.receipt(MichiSocialWire.receiptFields(receipt))==receipt)
    val y2=receiver();val r2=checkNotNull(y2.reply(hello));v(r2!=reply);v(y2.receiveProposal(raw)==null);v(y2.trust()==null)
    val x2=sender();val y3=receiver();val h2=checkNotNull(x2.begin());v(!x2.receiveReply(reply));v(x2.receiveReply(checkNotNull(y3.reply(h2))))
    val raw2=checkNotNull(x2.propose(MichiMessageKind.GAME_INVITATION));v(x2.receiveReceipt(ack)==null)
    val f2=checkNotNull(MichiSocialWire.decode(raw2));val bad=f2.copy(signature=sign(evil,MichiSocialWire.signing(f2,alice,bob)))
    v(y3.receiveProposal(checkNotNull(MichiSocialWire.encode(bad)))==null)
    val altered=f2.copy(payload=f2.payload.toMutableList().also{it[8]="GREETING"});v(y3.receiveProposal(checkNotNull(MichiSocialWire.encode(altered)))==null)
    v(y3.receiveProposal(raw2)!=null);allowed=false;v(y3.trust()==null);allowed=true;v(y3.trust()==null)
    val x3=sender();val y4=receiver();handshake(x3,y4);val raw3=checkNotNull(x3.propose(MichiMessageKind.GREETING));t+=60_000;v(y4.receiveProposal(raw3)==null)
    val x4=sender();t--;v(x4.begin()==null);t+=2;v(x4.begin()==null)
    val x5=sender();t+=120_000;v(x5.begin()==null)
    for(s in listOf("", "!", ".",raw+"=",raw+".AA","A".repeat(4097)))v(MichiSocialWire.decode(s)==null)
    for(i in frame.payload.indices){val fields=frame.payload.toMutableList();fields[i]="";v(MichiSocialWire.proposal(fields)==null)}
    for(i in listOf(0,4,7,9,10)){val fields=frame.payload.toMutableList();fields[i]="01";v(MichiSocialWire.proposal(fields)==null)}
    val random=java.util.Random(12)
    repeat(3000){val invalid="!"+random.nextLong();v(MichiSocialWire.decode(invalid)==null)}
    val x6=sender();val y6=receiver();handshake(x6,y6);val p6=checkNotNull(y6.receiveProposal(checkNotNull(x6.propose(MichiMessageKind.GREETING))))
    val c6=MichiSocialSession(bob){t};v(c6.offer(p6,checkNotNull(y6.trust())));v(c6.reject(p6.message.id));v(c6.requests().isEmpty());y6.close();v(y6.trust()==null);v(writes==1)
    println("Fase 12E: $checks comprobaciones superadas (ECDSA real; transporte y escritura simulados).")
}
