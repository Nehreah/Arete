package com.renea.arete_social.feature.tamagotchi.brain

import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

/** Restricted, canonical, bounded wire format. No arbitrary text, names or authorization flags. */
internal object MichiSocialWire {
    const val MAX = 4096
    private val enc = Base64.getUrlEncoder().withoutPadding()
    private val dec = Base64.getUrlDecoder()
    private val noncePattern = Regex("[a-f0-9]{32}")
    enum class Kind { HELLO, REPLY, PROPOSAL, RECEIPT }
    data class Frame(val kind: Kind, val first: String, val second: String, val payload: List<String>, val signature: String) {
        fun body() = pack(listOf("1", kind.name, first, second) + payload)
    }
    fun nonce(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun pack(values: List<String>) = values.joinToString(".") { enc.encodeToString(it.toByteArray(Charsets.UTF_8)) }
    private fun unpack(raw: String): List<String>? = runCatching {
        if (raw.length !in 1..MAX || raw.any { it !in "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-." }) return null
        val parts = raw.split('.')
        if (parts.size !in 1..20) return null
        val values = parts.map { String(dec.decode(it), Charsets.UTF_8) }
        values.takeIf { pack(it) == raw }
    }.getOrNull()
    fun encode(f: Frame): String? = (f.body() + "." + pack(listOf(f.signature))).takeIf { decode(it) == f }
    fun decode(raw: String): Frame? {
        val a = unpack(raw) ?: return null
        if (a.size < 5 || a[0] != "1" || !noncePattern.matches(a[2])) return null
        val k = Kind.entries.firstOrNull { it.name == a[1] } ?: return null
        if (if (k == Kind.HELLO) a[3].isNotEmpty() else !noncePattern.matches(a[3]) || a[2] == a[3]) return null
        val p = a.subList(4, a.lastIndex)
        if (a.last().length !in 1..256) return null
        if (when(k) { Kind.HELLO, Kind.REPLY -> p.isNotEmpty(); Kind.PROPOSAL -> proposal(p) == null; Kind.RECEIPT -> receipt(p) == null }) return null
        return Frame(k,a[2],a[3],p.toList(),a.last())
    }
    private fun peer(p: MichiPeer) = listOf(p.owner,p.character,p.birth.toString())
    fun signing(f: Frame, from: MichiPeer, to: MichiPeer) = "arete-michi-wire-v1|" + pack(peer(from) + peer(to)) + "|" + f.body()
    fun proposalFields(p: MichiSignedProposal): List<String> = with(p.message) {
        listOf(version.toString(),id) + peer(sender) + peer(recipient) + listOf(kind.name,issuedAt.toString(),expiresAt.toString(),p.signature)
    }
    fun receiptFields(r: MichiEncounterReceipt) = proposalFields(MichiSignedProposal(r.message,r.senderSignature)) + listOf(r.acceptedAt.toString(),r.recipientSignature)
    private fun number(s: String): Long? = s.toLongOrNull()?.takeIf { it > 0 && it.toString() == s }
    fun proposal(p: List<String>): MichiSignedProposal? {
        if (p.size != 12 || p[0] != "1" || !p[1].matches(Regex("[a-zA-Z0-9_-]{16,80}")) || p[11].length !in 1..256) return null
        val a = MichiPeer(p[2],p[3],number(p[4]) ?: return null)
        val b = MichiPeer(p[5],p[6],number(p[7]) ?: return null)
        val kind = MichiMessageKind.entries.firstOrNull { it.name == p[8] } ?: return null
        val issued = number(p[9]) ?: return null; val expires = number(p[10]) ?: return null
        if (!a.valid() || !b.valid() || a.owner == b.owner || expires <= issued || expires-issued > MichiSocialMessagePolicy.TTL) return null
        return MichiSignedProposal(MichiStructuredMessage(1,p[1],a,b,kind,issued,expires),p[11])
    }
    fun receipt(p: List<String>): MichiEncounterReceipt? {
        if (p.size != 14 || p[13].length !in 1..256) return null
        val proposal = proposal(p.take(12)) ?: return null
        val at = number(p[12]) ?: return null
        if (at < proposal.message.issuedAt || at >= proposal.message.expiresAt) return null
        return proposal.unsignedReceipt(at).copy(recipientSignature=p[13])
    }
}

/** One explicit, foreground, single-proposal exchange. Instantiate anew for every channel lease.
 * `permitted` and pinned keys must come from local verified account/session state, never the wire.
 * A signed proposal demonstrates the remote owner's specific intent, not local acceptance. */
internal class MichiWireSession(private val local: MichiPeer, private val remote: MichiPeer,
    private val localKey: String, private val remoteKey: String, private val initiator: Boolean,
    private val clock: () -> Long, private val permitted: () -> Boolean, private val sign: (String) -> String?) {
    private val started = clock()
    private var last = started
    private var state = 0
    private var first = ""
    private var second = ""
    private var proposal: MichiSignedProposal? = null
    private var closed = false
    private fun live(): Boolean {
        val t = clock()
        if (closed || started <= 0 || t < last || t-started >= 120_000 || !local.valid() || !remote.valid() || local.owner == remote.owner || localKey == remoteKey ||
            !runCatching(permitted).getOrDefault(false)) { close(); return false }
        last=t; return true
    }
    @Synchronized fun close() { closed=true; proposal=null; first=""; second="" }
    private fun frame(k: MichiSocialWire.Kind,p: List<String> = emptyList()): String? {
        val f=MichiSocialWire.Frame(k,first,second,p,"")
        val sig=sign(MichiSocialWire.signing(f,local,remote)) ?: return null
        if (!live() || !MichiEncounterCrypto.check(MichiSocialWire.signing(f,local,remote),sig,localKey)) return null
        return MichiSocialWire.encode(f.copy(signature=sig))
    }
    @Synchronized fun begin(): String? {
        if (!live() || !initiator || state!=0) return null
        first=MichiSocialWire.nonce(); state=1
        return frame(MichiSocialWire.Kind.HELLO).also { if(it==null) close() }
    }
    private fun verified(raw: String, kind: MichiSocialWire.Kind): MichiSocialWire.Frame? {
        if (!live()) return null
        val f=MichiSocialWire.decode(raw) ?: return null
        if(f.kind!=kind || !MichiEncounterCrypto.check(MichiSocialWire.signing(f,remote,local),f.signature,remoteKey)) return null
        return f
    }
    @Synchronized fun reply(raw: String): String? {
        if(initiator || state!=0) return null
        val f=verified(raw,MichiSocialWire.Kind.HELLO) ?: return null
        first=f.first; do { second=MichiSocialWire.nonce() } while(second==first); state=2
        return frame(MichiSocialWire.Kind.REPLY).also { if(it==null) close() }
    }
    @Synchronized fun receiveReply(raw: String): Boolean {
        if(!initiator || state!=1) return false
        val f=verified(raw,MichiSocialWire.Kind.REPLY) ?: return false
        if(f.first!=first) return false
        second=f.second; state=2; return true
    }
    /** Explicit send action only. No automatic response or retry. */
    @Synchronized fun propose(kind: MichiMessageKind): String? {
        if(!live() || !initiator || state!=2 || last > Long.MAX_VALUE-MichiSocialMessagePolicy.TTL) return null
        val msg=MichiStructuredMessage(1,UUID.randomUUID().toString(),local,remote,kind,last,last+MichiSocialMessagePolicy.TTL)
        val draft=MichiSignedProposal(msg,"")
        val sig=sign(draft.unsignedReceipt(last).proposalData()) ?: return null
        val p=draft.copy(signature=sig)
        if(!MichiEncounterCrypto.check(p.unsignedReceipt(last).proposalData(),sig,localKey)) return null
        proposal=p; state=3
        return frame(MichiSocialWire.Kind.PROPOSAL,MichiSocialWire.proposalFields(p)).also { if(it==null) close() }
    }
    @Synchronized fun receiveProposal(raw: String): MichiSignedProposal? {
        if(initiator || state!=2) return null
        val f=verified(raw,MichiSocialWire.Kind.PROPOSAL) ?: return null
        if(f.first!=first || f.second!=second) return null
        val p=MichiSocialWire.proposal(f.payload) ?: return null
        val m=p.message
        if(m.sender!=remote || m.recipient!=local || m.issuedAt>last || m.expiresAt<=last || !MichiEncounterCrypto.check(p.unsignedReceipt(last).proposalData(),p.signature,remoteKey)) return null
        proposal=p; state=3; return p
    }
    /** Only a still-authorized received proposal can supply trust to the receiver coordinator. */
    @Synchronized fun trust(): MichiLiveTrust? {
        val p=proposal ?: return null
        if(initiator || state!=3 || !live() || p.message.expiresAt<=last) return null
        return MichiLiveTrust(MichiMessageAuthorization(local,remote,true,false,true,false,last,true),remoteKey,localKey)
    }
    /** Caller must supply the receipt returned by the receiver coordinator after durable storage. */
    @Synchronized fun acknowledge(r: MichiEncounterReceipt): String? {
        val p=proposal ?: return null
        if(initiator || state!=3 || !live() || p.message.expiresAt<=last || r.message!=p.message || r.senderSignature!=p.signature || r.acceptedAt>last ||
            !MichiEncounterCrypto.check(r.acceptanceData(),r.recipientSignature,localKey)) return null
        state=4
        return frame(MichiSocialWire.Kind.RECEIPT,MichiSocialWire.receiptFields(r)).also { close() }
    }
    /** Verified remote receipt; not a local durable commit. */
    @Synchronized fun receiveReceipt(raw: String): MichiEncounterReceipt? {
        val p=proposal ?: return null
        if(!initiator || state!=3) return null
        val f=verified(raw,MichiSocialWire.Kind.RECEIPT) ?: return null
        if(f.first!=first || f.second!=second) return null
        val r=MichiSocialWire.receipt(f.payload) ?: return null
        if(r.message!=p.message || r.senderSignature!=p.signature || r.acceptedAt>last || p.message.expiresAt<=last ||
            !MichiEncounterCrypto.check(r.acceptanceData(),r.recipientSignature,remoteKey)) return null
        close(); return r
    }
}
