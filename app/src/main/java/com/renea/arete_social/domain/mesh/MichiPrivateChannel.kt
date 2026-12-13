package com.renea.arete_social.domain.mesh

/** Dedicated, single-hop channel. Never route via generic chat, relay or outbox. */
internal object MichiPrivateChannel {
    const val ID = "michi-social-private-v1"
    const val MAX_CLEAR = 4096
    const val MAX_WIRE = 8192
    const val TTL_MS = 60_000L
    const val MAX_SESSION_MS = 120_000L
    const val MAX_FRAMES = 16
    private val ownerPattern = Regex("[a-zA-Z0-9_-]{1,128}")
    private val idPattern = Regex("[a-zA-Z0-9_-]{16,64}")
    fun owners(local: String, remote: String) = local != remote && ownerPattern.matches(local) && ownerPattern.matches(remote)
    fun localTransport(channel: String) = channel == "wifi" || channel == "ble"
    fun verifiedEncryption(origin: String?) = origin == "verificado" || origin == "oficial"
    fun encrypted(p: PaqueteMesh) = p.contenido.length in 1..MAX_WIRE && p.contenido.startsWith("ENC:v4:$ID:")
    fun accepts(p: PaqueteMesh, local: String, remote: String, now: Long): Boolean =
        owners(local, remote) && now > 0 && p.chatId == ID && p.remitenteId == remote &&
            p.destinatarioId == local && p.ttl == 1 && p.saltosRealizados == 0 && idPattern.matches(p.id) &&
            p.timestamp > 0 && p.timestamp <= now && now - p.timestamp < TTL_MS && encrypted(p) &&
            !p.firma.isNullOrBlank() && p.firma.length <= 256 && !p.clavePublicaRemitente.isNullOrBlank() && p.clavePublicaRemitente.length <= 512
}

/** A bounded foreground lease; after close, expiry, clock rollback or policy revocation it cannot reopen. */
internal class MichiPrivateLease(val local: String, val remote: String, private val started: Long,
    private val permitted: () -> Boolean) {
    private var last = started
    private var closed = false
    private val seen = mutableSetOf<String>()
    @Synchronized fun live(now: Long): Boolean {
        if (closed || started <= 0 || now < last || now - started >= MichiPrivateChannel.MAX_SESSION_MS ||
            !MichiPrivateChannel.owners(local, remote) || !runCatching(permitted).getOrDefault(false)) {
            closed = true; return false
        }
        last = now
        return true
    }
    @Synchronized fun claim(id: String, now: Long): Boolean = live(now) && seen.size < MichiPrivateChannel.MAX_FRAMES && seen.add(id)
    @Synchronized fun close() { closed = true; seen.clear() }
}
