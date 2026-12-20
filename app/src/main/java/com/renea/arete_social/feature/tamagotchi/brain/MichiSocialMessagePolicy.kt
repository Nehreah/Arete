package com.renea.arete_social.feature.tamagotchi.brain

import kotlinx.serialization.Serializable

/** Contract for a future authenticated transport. No network, storage, reward or UI side effects. */
@Serializable
enum class MichiMessageKind { GREETING, GAME_INVITATION }
@Serializable
data class MichiPeer(val owner: String, val character: String, val birth: Long) {
    fun valid() = owner.isNotBlank() && owner.length <= 128 && character.isNotBlank() && character.length <= 128 && birth > 0
}
@Serializable
data class MichiStructuredMessage(val version: Int, val id: String, val sender: MichiPeer, val recipient: MichiPeer,
    val kind: MichiMessageKind, val issuedAt: Long, val expiresAt: Long)
/** These values MUST originate from trusted local/session and authenticated transport checks, never the packet. */
data class MichiMessageAuthorization(val local: MichiPeer, val authenticatedSender: MichiPeer,
    val friendshipConfirmed: Boolean, val localConsent: Boolean, val remoteConsentVerified: Boolean,
    val blocked: Boolean, val consentCheckedAt: Long, val foreground: Boolean)
object MichiSocialMessagePolicy {
    const val TTL = 60_000L
    const val CONSENT_AGE = 20_000L
    const val MIN_INTERVAL = 30_000L
    /** Pure gate only. A real receiver must atomically commit a receipt + rate limit before acknowledging. */
    fun accepts(message: MichiStructuredMessage, auth: MichiMessageAuthorization, now: Long,
        seenIds: Set<String>, lastFromPeerAt: Long?): Boolean {
        if (now <= 0 || message.version != 1 || !message.id.matches(Regex("[a-zA-Z0-9_-]{16,80}"))) return false
        if (!auth.foreground || !auth.friendshipConfirmed || !auth.localConsent || !auth.remoteConsentVerified || auth.blocked) return false
        if (!message.sender.valid() || !message.recipient.valid() || message.sender.owner == message.recipient.owner) return false
        if (message.recipient != auth.local || message.sender != auth.authenticatedSender) return false
        if (auth.consentCheckedAt <= 0 || auth.consentCheckedAt > now || now - auth.consentCheckedAt >= CONSENT_AGE) return false
        if (message.issuedAt <= 0 || message.issuedAt > now || message.expiresAt <= now || message.expiresAt <= message.issuedAt || message.expiresAt - message.issuedAt > TTL) return false
        if (message.id in seenIds || (lastFromPeerAt != null && (lastFromPeerAt <= 0 || lastFromPeerAt > now || now - lastFromPeerAt < MIN_INTERVAL))) return false
        return true
    }
}
