package com.renea.arete_social.feature.tamagotchi.brain

import java.util.UUID
import kotlinx.serialization.Serializable

/** Wire candidate: a signed proposal is NOT a confirmed encounter. */
@Serializable
internal data class MichiSignedProposal(val message: MichiStructuredMessage, val signature: String) {
    fun unsignedReceipt(at: Long) = MichiEncounterReceipt(message, at, signature, "")
}

/** Supplied only by the authenticated local session. Never deserialize from a peer.
 * The remote consent flag requires independent verification by the future transport. */
internal data class MichiLiveTrust(val authorization: MichiMessageAuthorization,
    val senderKey: String, val localKey: String)

internal data class MichiPendingRequest(val proposal: MichiSignedProposal, val senderKey: String,
    val localKey: String, val receivedAt: Long)

/** Foreground-only, bounded receiver coordinator. No I/O, automatic approval or retries.
 * One instance per local pet session; close on account/pet change, background or revocation.
 * A caller may return an acknowledgement ONLY from accept() after durable commit. */
internal class MichiSocialSession(private val local: MichiPeer, private val clock: () -> Long) {
    private data class Approval(val request: MichiPendingRequest, val token: String, val at: Long)
    private val pending = linkedMapOf<String, MichiPendingRequest>()
    private val terminal = linkedMapOf<String, Long>()
    private var active: Approval? = null
    private var closed = false
    private var highWater = 0L

    private fun now(): Long? {
        val t = clock()
        if (t <= 0 || t < highWater || t > Long.MAX_VALUE - MichiSocialMessagePolicy.TTL) {
            close(); return null
        }
        highWater = t
        pending.entries.removeAll { it.value.proposal.message.expiresAt <= t }
        terminal.entries.removeAll { it.value <= t }
        return t
    }
    private fun valid(request: MichiPendingRequest, trust: MichiLiveTrust, t: Long, consent: Boolean): Boolean {
        val auth = trust.authorization
        return !closed && auth.local == local && trust.senderKey == request.senderKey && trust.localKey == request.localKey &&
            trust.senderKey != trust.localKey && trust.localKey.length in 1..512 &&
            MichiSocialMessagePolicy.accepts(request.proposal.message, auth.copy(localConsent = consent), t, emptySet(), null)
    }
    @Synchronized fun offer(proposal: MichiSignedProposal, trust: MichiLiveTrust): Boolean {
        val t = now() ?: return false
        val m = proposal.message
        if (closed || pending.size >= MAX_PENDING || terminal.size + pending.size >= MAX_TERMINAL ||
            m.id in pending || m.id in terminal || active?.request?.proposal?.message?.id == m.id ||
            pending.values.any { it.proposal.message.sender.owner == m.sender.owner } ||
            active?.request?.proposal?.message?.sender?.owner == m.sender.owner) return false
        val request = MichiPendingRequest(proposal, trust.senderKey, trust.localKey, t)
        // localConsent is provisionally true ONLY for checking non-consent fields before displaying a prompt.
        // No authorization for storage exists until accept() is invoked by a local user.
        if (!valid(request, trust, t, true) ||
            !MichiEncounterCrypto.check(proposal.unsignedReceipt(t).proposalData(), proposal.signature, trust.senderKey)) return false
        pending[m.id] = request
        return true
    }
    @Synchronized fun requests(): List<MichiPendingRequest> {
        now() ?: return emptyList()
        return if (closed) emptyList() else pending.values.toList()
    }
    @Synchronized fun reject(id: String): Boolean {
        now() ?: return false
        val request = pending.remove(id) ?: return false
        terminal[id] = request.proposal.message.expiresAt
        return true
    }
    @Synchronized fun close() { closed = true; pending.clear(); terminal.clear(); active = null }

    @Synchronized private fun approve(id: String, trust: MichiLiveTrust): Approval? {
        val t = now() ?: return null
        if (closed || active != null || terminal.size >= MAX_TERMINAL) return null
        val request = pending.remove(id) ?: return null
        terminal[id] = request.proposal.message.expiresAt // no automatic retries, even on write failure
        if (!valid(request, trust, t, true)) return null
        return Approval(request, UUID.randomUUID().toString(), t).also { active = it }
    }
    @Synchronized private fun authorize(approval: Approval, trust: MichiLiveTrust?): MichiEncounterAuthorization? {
        val t = now() ?: return null
        if (trust == null || active?.token != approval.token || t - approval.at >= MichiSocialMessagePolicy.CONSENT_AGE ||
            !valid(approval.request, trust, t, true)) return null
        return MichiEncounterAuthorization(trust.authorization.copy(localConsent = true, consentCheckedAt = minOf(approval.at, trust.authorization.consentCheckedAt)),
            approval.request.proposal.message.id, approval.request.senderKey, approval.request.localKey)
    }
    @Synchronized private fun finish(approval: Approval): Boolean {
        if (active?.token != approval.token || closed) return false
        active = null
        return true
    }
    /** Must be called by an explicit accept action, not a packet handler.
     * commit invokes authorize under its storage mutex immediately before transaction start.
     * Closing during a started durable write does not undo it, but suppresses the acknowledgement. */
    suspend fun accept(id: String, trust: () -> MichiLiveTrust?, sign: (String) -> String?,
        commit: suspend (MichiEncounterReceipt, () -> MichiEncounterAuthorization?) -> Boolean): MichiEncounterReceipt? {
        val approval = approve(id, trust() ?: return null) ?: return null
        try {
            val draft = approval.request.proposal.unsignedReceipt(approval.at)
            val receipt = draft.copy(recipientSignature = sign(draft.acceptanceData()) ?: return null)
            val auth = authorize(approval, trust()) ?: return null
            if (!MichiEncounterCrypto.verify(receipt, auth)) return null
            if (!commit(receipt) { authorize(approval, trust()) }) return null
            // A receipt is returned only after storage success and a still-live authorization.
            return if (authorize(approval, trust()) != null && finish(approval)) receipt else null
        } finally { finish(approval) }
    }
    companion object { const val MAX_PENDING = 8; const val MAX_TERMINAL = 64 }
}
