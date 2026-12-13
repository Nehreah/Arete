package com.renea.arete_social.feature.tamagotchi.brain

/** One foreground, explicitly selected peer. No discovery, background delivery or automatic proposal.
 * A receiver's local save is not proof the initiator has saved the receipt. */
internal enum class MichiExchangeState {
    READY, WAIT_REPLY, READY_PROPOSAL, WAIT_PROPOSAL, WAIT_ACCEPT, WAIT_RECEIPT, SAVING, SAVED_LOCAL, CONFIRMED, CLOSED
}
internal class MichiExchangeCoordinator(
    private val local: MichiPeer, private val remote: MichiPeer,
    private val localKey: String, private val remoteKey: String, private val initiator: Boolean,
    private val clock: () -> Long, private val permitted: () -> Boolean, private val sign: (String) -> String?,
    private val commitIncoming: suspend (MichiEncounterReceipt, () -> MichiEncounterAuthorization?) -> Boolean,
    private val commitOutgoing: suspend (MichiEncounterReceipt, () -> Boolean) -> Boolean
) : AutoCloseable {
    private val started = clock()
    private var last = started
    private var state = MichiExchangeState.READY
    private val wire = MichiWireSession(local, remote, localKey, remoteKey, initiator, clock, permitted, sign)
    private val receiver = MichiSocialSession(local, clock)
    private fun terminal() = state in setOf(MichiExchangeState.SAVED_LOCAL, MichiExchangeState.CONFIRMED, MichiExchangeState.CLOSED)
    @Synchronized private fun live(): Boolean {
        val t = clock()
        if (terminal()) return false
        if (started <= 0 || t < last || t - started >= 120_000L || !runCatching(permitted).getOrDefault(false)) {
            close(); return false
        }
        last = t
        return true
    }
    @Synchronized fun status(): MichiExchangeState { live(); return state }
    @Synchronized fun pending(): List<MichiPendingRequest> {
        if (!live() || state != MichiExchangeState.WAIT_ACCEPT) return emptyList()
        val requests = receiver.requests()
        if (requests.isEmpty() || wire.trust() == null) { close(); return emptyList() }
        return requests
    }
    @Synchronized fun begin(): String? {
        if (!live() || !initiator || state != MichiExchangeState.READY) return null
        val frame = wire.begin() ?: return null
        state = MichiExchangeState.WAIT_REPLY
        return frame
    }
    @Synchronized fun propose(kind: MichiMessageKind): String? {
        if (!live() || !initiator || state != MichiExchangeState.READY_PROPOSAL) return null
        val frame = wire.propose(kind) ?: return null
        state = MichiExchangeState.WAIT_RECEIPT
        return frame
    }
    private data class Inbound(val reply: String? = null, val receipt: MichiEncounterReceipt? = null)
    @Synchronized private fun ingest(raw: String): Inbound? {
        if (!live()) return null
        return when (state) {
            MichiExchangeState.READY -> if (!initiator) wire.reply(raw)?.let {
                state = MichiExchangeState.WAIT_PROPOSAL; Inbound(reply = it)
            } else null
            MichiExchangeState.WAIT_REPLY -> if (wire.receiveReply(raw)) {
                state = MichiExchangeState.READY_PROPOSAL; Inbound()
            } else null
            MichiExchangeState.WAIT_PROPOSAL -> {
                val proposal = wire.receiveProposal(raw) ?: return null
                val trust = wire.trust() ?: return null
                if (!receiver.offer(proposal, trust)) { close(); return null }
                state = MichiExchangeState.WAIT_ACCEPT; Inbound()
            }
            MichiExchangeState.WAIT_RECEIPT -> wire.receiveReceipt(raw)?.let {
                state = MichiExchangeState.SAVING; Inbound(receipt = it)
            }
            else -> null
        }
    }
    /** An inbound HELLO may only answer inside an explicitly opened receiver session.
     * No inbound message can itself trigger approval. */
    suspend fun receive(raw: String): String? {
        val input = ingest(raw) ?: return null
        val receipt = input.receipt ?: return input.reply
        try {
            val saved = commitOutgoing(receipt) { live() }
            synchronized(this) {
                if (saved && live()) state = MichiExchangeState.CONFIRMED else close()
            }
        } finally { synchronized(this) { if (state == MichiExchangeState.SAVING) close() } }
        return null
    }
    @Synchronized private fun startAccept(id: String): Boolean {
        if (!live() || state != MichiExchangeState.WAIT_ACCEPT || pending().none { it.proposal.message.id == id }) return false
        state = MichiExchangeState.SAVING
        return true
    }
    suspend fun acceptExplicitly(id: String): String? {
        if (!startAccept(id)) return null
        var stored = false
        try {
            val receipt = receiver.accept(id, { if (live()) wire.trust() else null }, sign) { r, authorization ->
                commitIncoming(r) { if (live()) authorization() else null }.also { stored = it }
            }
            return synchronized(this) {
                if (!live()) return@synchronized null
                val frame = receipt?.let(wire::acknowledge)
                if (stored) state = MichiExchangeState.SAVED_LOCAL else close()
                frame
            }
        } finally { synchronized(this) { if (state == MichiExchangeState.SAVING) close() } }
    }
    @Synchronized fun rejectExplicitly(id: String): Boolean {
        if (!live() || state != MichiExchangeState.WAIT_ACCEPT || !receiver.reject(id)) return false
        close(); return true
    }
    @Synchronized override fun close() {
        if (!terminal()) state = MichiExchangeState.CLOSED
        wire.close(); receiver.close()
    }
}
