import com.renea.arete_social.feature.tamagotchi.brain.*
import java.security.*
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlin.coroutines.*
private fun <T> runNow(block: suspend () -> T): T {
    var result: Result<T>? = null
    block.startCoroutine(object : Continuation<T> {
        override val context = EmptyCoroutineContext
        override fun resumeWith(outcome: Result<T>) { result = outcome }
    })
    return checkNotNull(result).getOrThrow()
}
fun main() = runNow {
    var checks = 0
    fun v(ok: Boolean) { check(ok) { "Fallo ${checks+1}" }; checks++ }
    // Exhaustively check the complete 120s elapsed-time window in 100ms increments.
    var elapsed = 100L
    val window = MichiForegroundConsent { elapsed }
    for (offset in 0L..120_000L step 100) { elapsed = 100L + offset; v(window.live() == (offset < 120_000)) }
    elapsed = 101; v(!window.live())
    val revoked = MichiForegroundConsent { elapsed }; v(revoked.live()); revoked.close(); v(!revoked.live()); elapsed++; v(!revoked.live())
    val rollback = MichiForegroundConsent { elapsed }; elapsed--; v(!rollback.live()); elapsed++; v(!rollback.live())
    val bad = MichiForegroundConsent { -1L }; v(!bad.live())
    val gen = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
    val a = gen.generateKeyPair(); val b = gen.generateKeyPair()
    fun key(k: KeyPair) = Base64.getEncoder().encodeToString(k.public.encoded)
    fun sign(k: KeyPair, raw: String) = Base64.getEncoder().encodeToString(Signature.getInstance("SHA256withECDSA").run { initSign(k.private); update(raw.toByteArray()); sign() })
    val alice = MichiPeer("alice", "cat-a", 1); val bob = MichiPeer("bob", "cat-b", 2)
    var wall = 1_800_000_000_000L
    var friend = true; var blocked = false; var foreground = true
    var writesA = 0; var writesB = 0
    var ledgerA = MichiEncounterLedger(); var ledgerB = MichiEncounterLedger()
    fun endpoint(sender: Boolean, consent: MichiForegroundConsent): MichiExchangeCoordinator = MichiExchangeCoordinator(
        if (sender) alice else bob, if (sender) bob else alice, key(if(sender) a else b), key(if(sender) b else a), sender,
        { wall }, { consent.live() && friend && !blocked && foreground }, { sign(if(sender) a else b,it) },
        incoming@{ receipt, authorize ->
            val auth = authorize() ?: return@incoming false
            val next = ledgerB.accept(receipt, auth, wall) ?: return@incoming false
            ledgerB = next; writesB++; true
        }, outgoing@{ receipt, permitted ->
            if (!permitted()) return@outgoing false
            val next = ledgerA.acceptOutgoing(receipt,alice,bob,key(a),key(b),wall) ?: return@outgoing false
            ledgerA = next; writesA++; true
        })
    suspend fun ready(x: MichiExchangeCoordinator, y: MichiExchangeCoordinator): String {
        val hello = checkNotNull(x.begin()); val reply = checkNotNull(y.receive(hello)); x.receive(reply)
        v(x.status() == MichiExchangeState.READY_PROPOSAL)
        y.receive(checkNotNull(x.propose(MichiMessageKind.GREETING)))
        return y.pending().single().proposal.message.id
    }
    repeat(5) { i ->
        wall += 61_000L; elapsed += 100L
        val ca = MichiForegroundConsent { elapsed }; val cb = MichiForegroundConsent { elapsed }
        val x = endpoint(true, ca); val y = endpoint(false, cb)
        val id = ready(x,y); v(writesA == 0 && writesB == 0)
        when(i) { 0 -> cb.close(); 1 -> friend = false; 2 -> blocked = true; 3 -> foreground = false; else -> elapsed += 120_000L }
        v(y.acceptExplicitly(id) == null); v(writesB == 0)
        friend = true; blocked = false; foreground = true
        v(y.pending().isEmpty()); v(y.status() == MichiExchangeState.CLOSED)
    }
    val ca = MichiForegroundConsent { elapsed }; val cb = MichiForegroundConsent { elapsed }
    val x = endpoint(true, ca); val y = endpoint(false, cb)
    val id = ready(x,y); v(writesB == 0); val receipt = checkNotNull(y.acceptExplicitly(id)); v(writesB == 1)
    x.receive(receipt); v(writesA == 1); v(ledgerA.receipts == ledgerB.receipts)
    x.receive(receipt); v(writesA == 1)
    println("Fase 21C: $checks comprobaciones superadas (ventana de consentimiento y coordinador; transporte y guardado simulados).")
}
