package com.renea.arete_social.feature.tamagotchi.data

import com.renea.arete_social.feature.tamagotchi.brain.*

/** Foreground receiver bridge. Caller owns verified keys, policy and transport lifetime.
 * No listener registration, automatic acceptance, retry or autonomous transmission. */
internal class MichiWireReceiver(local: MichiPeer, remote: MichiPeer, localKey: String, remoteKey: String,
    repository: PetRepositoryLocal, private val sign: (String) -> String?, permitted: () -> Boolean,
    clock: () -> Long = System::currentTimeMillis) : AutoCloseable {
    private val wire = MichiWireSession(local, remote, localKey, remoteKey, false, clock, permitted, sign)
    private val receiver = MichiSessionReceiver(local, repository, clock)
    fun receiveHello(raw: String): String? = wire.reply(raw)
    fun receiveProposal(raw: String): Boolean {
        val proposal = wire.receiveProposal(raw) ?: return false
        val trust = wire.trust() ?: return false
        return receiver.receive(proposal, trust).also { if (!it) close() }
    }
    fun pending(): List<MichiPendingRequest> = if (wire.trust() != null) receiver.pending() else emptyList()
    fun rejectExplicitly(id: String): Boolean = receiver.reject(id).also { if (it) close() }
    suspend fun acceptExplicitly(id: String): String? {
        val receipt = receiver.acceptExplicitly(id, wire::trust, sign)
        return if (receipt == null) { close(); null } else wire.acknowledge(receipt).also { close() }
    }
    override fun close() { wire.close(); receiver.revoke() }
}
