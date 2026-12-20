package com.renea.arete_social.feature.tamagotchi.brain

import kotlinx.serialization.Serializable
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Both signatures cover the exact participants, kind and time. No names, chat text or location. */
@Serializable
data class MichiEncounterReceipt(val message: MichiStructuredMessage, val acceptedAt: Long,
    val senderSignature: String, val recipientSignature: String) {
    fun proposalData(): String = canonical("arete-michi-proposal-v1", listOf(message.version.toString(), message.id,
        message.sender.owner, message.sender.character, message.sender.birth.toString(), message.recipient.owner,
        message.recipient.character, message.recipient.birth.toString(), message.kind.name,
        message.issuedAt.toString(), message.expiresAt.toString()))
    fun acceptanceData(): String = canonical("arete-michi-acceptance-v1", listOf(proposalData(), senderSignature, acceptedAt.toString()))
    private fun canonical(domain: String, fields: List<String>) = buildString {
        append(domain).append('|')
        fields.forEach { append(it.length).append(':').append(it).append('|') }
    }
}

/** NOT decoded from a peer packet. A future caller must obtain keys from verified account bindings,
 * and consent from the live local UI/session, not from fields asserted by the sender. */
internal data class MichiEncounterAuthorization(val messageAuth: MichiMessageAuthorization,
    val approvedMessageId: String, val senderVerifiedKey: String, val localVerifiedKey: String)

@Serializable
internal data class MichiEncounterReplay(val idHash: String, val peerHash: String, val committedAt: Long, val expiresAt: Long)

@Serializable
internal data class MichiEncounterLedger(val receipts: List<MichiEncounterReceipt> = emptyList(),
    val replay: List<MichiEncounterReplay> = emptyList(), val highWater: Long = 0) {
    fun pruned(now: Long): MichiEncounterLedger {
        val clock = maxOf(now, highWater)
        return copy(receipts = receipts.filter { it.acceptedAt > clock - RETENTION && it.acceptedAt <= clock },
            replay = replay.filter { it.expiresAt > clock }, highWater = clock)
    }
    /** Clearing visible history does not reopen still-live messages or reset the rate limit. */
    fun clearHistory(now: Long) = pruned(now).copy(receipts = emptyList())
    fun accept(receipt: MichiEncounterReceipt, auth: MichiEncounterAuthorization, now: Long): MichiEncounterLedger? {
        if (now <= 0 || now > Long.MAX_VALUE - MichiSocialMessagePolicy.TTL || now < highWater || receipts.size > MAX_HISTORY || replay.size > MAX_REPLAY) return null
        val clean = pruned(now)
        val msg = receipt.message
        if (auth.approvedMessageId != msg.id || receipt.acceptedAt < msg.issuedAt || receipt.acceptedAt > now ||
            receipt.acceptedAt >= msg.expiresAt || now - receipt.acceptedAt >= MichiSocialMessagePolicy.CONSENT_AGE) return null
        val id = digest(msg.id)
        val peer = digest(msg.sender.owner)
        val last = clean.replay.filter { it.peerHash == peer }.maxOfOrNull { it.committedAt }
        if (clean.replay.any { it.idHash == id } || clean.receipts.any { it.message.id == msg.id } || clean.replay.size >= MAX_REPLAY) return null
        if (!MichiSocialMessagePolicy.accepts(msg, auth.messageAuth, now, emptySet(), last)) return null
        if (!MichiEncounterCrypto.verify(receipt, auth)) return null
        // A rate-limit marker outlives the message if accepted just before its expiry.
        val until = maxOf(msg.expiresAt, now + MichiSocialMessagePolicy.MIN_INTERVAL)
        val marker = MichiEncounterReplay(id, peer, now, until)
        return clean.copy(receipts = (listOf(receipt) + clean.receipts).take(MAX_HISTORY), replay = clean.replay + marker)
    }
    /** Sender-side commit after a verified receipt for the explicitly sent proposal.
     * The caller supplies the exact active peers and pinned keys, never wire-provided trust. */
    fun acceptOutgoing(receipt: MichiEncounterReceipt, local: MichiPeer, remote: MichiPeer,
        localKey: String, remoteKey: String, now: Long): MichiEncounterLedger? {
        val msg = receipt.message
        if (now <= 0 || now > Long.MAX_VALUE - MichiSocialMessagePolicy.TTL || now < highWater ||
            receipts.size > MAX_HISTORY || replay.size > MAX_REPLAY || !local.valid() || !remote.valid() ||
            local.owner == remote.owner || localKey == remoteKey || msg.sender != local || msg.recipient != remote ||
            msg.version != 1 || !msg.id.matches(Regex("[a-zA-Z0-9_-]{16,80}")) ||
            msg.issuedAt <= 0 || msg.issuedAt > now || msg.expiresAt <= now || msg.expiresAt <= msg.issuedAt ||
            msg.expiresAt - msg.issuedAt > MichiSocialMessagePolicy.TTL || receipt.acceptedAt < msg.issuedAt ||
            receipt.acceptedAt > now || now - receipt.acceptedAt >= MichiSocialMessagePolicy.CONSENT_AGE) return null
        val clean = pruned(now)
        val id = digest(msg.id); val peer = digest(remote.owner)
        if (clean.replay.any { it.idHash == id } || clean.receipts.any { it.message.id == msg.id } ||
            clean.replay.size >= MAX_REPLAY || clean.replay.any { it.peerHash == peer && now - it.committedAt < MichiSocialMessagePolicy.MIN_INTERVAL }) return null
        if (!MichiEncounterCrypto.check(receipt.proposalData(), receipt.senderSignature, localKey) ||
            !MichiEncounterCrypto.check(receipt.acceptanceData(), receipt.recipientSignature, remoteKey)) return null
        val marker = MichiEncounterReplay(id, peer, now, maxOf(msg.expiresAt, now + MichiSocialMessagePolicy.MIN_INTERVAL))
        return clean.copy(receipts = (listOf(receipt) + clean.receipts).take(MAX_HISTORY), replay = clean.replay + marker)
    }
    companion object {
        const val MAX_HISTORY = 300
        const val MAX_REPLAY = 512
        const val RETENTION = 30L * 24 * 60 * 60 * 1000
        private fun digest(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        fun key(local: MichiPeer) = "encounters_" + MichiMemory.key(local.owner, local.character, local.birth)
    }
}

internal object MichiEncounterCrypto {
    fun verify(receipt: MichiEncounterReceipt, auth: MichiEncounterAuthorization): Boolean {
        if (auth.senderVerifiedKey == auth.localVerifiedKey) return false
        return check(receipt.proposalData(), receipt.senderSignature, auth.senderVerifiedKey) &&
            check(receipt.acceptanceData(), receipt.recipientSignature, auth.localVerifiedKey)
    }
    fun check(data: String, sig: String, key: String): Boolean {
        if (sig.length !in 1..256 || key.length !in 1..512) return false
        return runCatching {
            val decoder = Base64.getDecoder()
            val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decoder.decode(key)))
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(publicKey); update(data.toByteArray(Charsets.UTF_8)); verify(decoder.decode(sig))
            }
        }.getOrDefault(false)
    }
}
