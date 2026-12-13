package com.renea.arete_social.feature.tamagotchi.brain

import java.util.Base64

/** No identity is disclosed until a fresh challenge from the selected, verified account is signed.
 * The caller must open an explicit foreground lease for one accepted friend, not a public profile. */
internal class MichiIdentitySession(private val local: MichiPeer, private val remoteOwner: String,
    private val localKey: String, private val remoteKey: String, private val initiator: Boolean,
    private val clock: () -> Long, private val permitted: () -> Boolean, private val sign: (String) -> String?) : AutoCloseable {
    private val started = clock()
    private var last = started
    private var step = 0
    private var closed = false
    private var first = ""
    private var second = ""
    private var peer: MichiPeer? = null
    private val noncePattern = Regex("[a-f0-9]{32}")
    private val ownerPattern = Regex("[a-zA-Z0-9_-]{1,128}")
    private val enc = Base64.getUrlEncoder().withoutPadding()
    private val dec = Base64.getUrlDecoder()
    private fun pack(parts: List<String>) = parts.joinToString(".") { enc.encodeToString(it.toByteArray(Charsets.UTF_8)) }
    private fun live(): Boolean {
        val now = clock()
        if (closed || started <= 0 || now < last || now-started >= 60_000L || !local.valid() ||
            !ownerPattern.matches(local.owner) || !ownerPattern.matches(remoteOwner) || local.owner == remoteOwner ||
            localKey == remoteKey || !runCatching(permitted).getOrDefault(false)) { close(); return false }
        last = now; return true
    }
    @Synchronized override fun close() { closed = true; peer = null; first = ""; second = "" }
    private fun signed(body: String) = "arete-michi-identity-v1|$body"
    private fun create(kind: String, identity: Boolean): String? {
        val fields = listOf("ID1",kind,local.owner,remoteOwner,first,second) +
            if (identity) listOf(local.character, local.birth.toString()) else emptyList()
        val body = pack(fields)
        val sig = sign(signed(body)) ?: return null
        if (!live() || !MichiEncounterCrypto.check(signed(body),sig,localKey)) return null
        return (body + "." + pack(listOf(sig))).takeIf { it.length <= 2048 }
    }
    private fun verified(raw: String, kind: String, identity: Boolean): List<String>? {
        if (!live() || raw.length !in 1..2048 || raw.any { it !in "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_-." }) return null
        val parts = runCatching { raw.split('.').map { String(dec.decode(it),Charsets.UTF_8) } }.getOrNull() ?: return null
        if (parts.size != (if(identity) 9 else 7) || pack(parts) != raw || parts[0] != "ID1" || parts[1] != kind ||
            parts[2] != remoteOwner || parts[3] != local.owner || !noncePattern.matches(parts[4]) ||
            (if(kind == "HELLO") parts[5].isNotEmpty() else !noncePattern.matches(parts[5]) || parts[4] == parts[5]) ||
            !MichiEncounterCrypto.check(signed(pack(parts.dropLast(1))),parts.last(),remoteKey)) return null
        return parts
    }
    private fun identity(parts: List<String>): MichiPeer? {
        val birth = parts[7].toLongOrNull()?.takeIf { it > 0 && it.toString() == parts[7] } ?: return null
        return MichiPeer(remoteOwner,parts[6],birth).takeIf { it.valid() }
    }
    @Synchronized fun begin(): String? {
        if (!live() || !initiator || step != 0) return null
        first = MichiSocialWire.nonce(); step = 1
        return create("HELLO",false).also { if(it == null) close() }
    }
    /** A reply is only a challenge; it never exposes pet identity to a replayed HELLO. */
    @Synchronized fun receive(raw: String): String? {
        if (!live()) return null
        return when {
            !initiator && step == 0 -> {
                val p = verified(raw,"HELLO",false) ?: return null
                first = p[4]; do { second = MichiSocialWire.nonce() } while(second == first)
                step = 1; create("CHALLENGE",false).also { if(it == null) close() }
            }
            initiator && step == 1 -> {
                val p = verified(raw,"CHALLENGE",false) ?: return null
                if (p[4] != first) return null
                second = p[5]; step = 2; create("PROOF",true).also { if(it == null) close() }
            }
            !initiator && step == 1 -> {
                val p = verified(raw,"PROOF",true) ?: return null
                if (p[4] != first || p[5] != second) return null
                val candidate = identity(p) ?: return null
                val reply = create("IDENTITY",true) ?: run { close(); return null }
                peer = candidate; step = 3; reply
            }
            initiator && step == 2 -> {
                val p = verified(raw,"IDENTITY",true) ?: return null
                if (p[4] != first || p[5] != second) return null
                peer = identity(p) ?: return null; step = 3; null
            }
            else -> null
        }
    }
    @Synchronized fun remote(): MichiPeer? = if (live() && step == 3) peer else null
}
