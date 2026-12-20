package com.renea.arete_social.feature.tamagotchi.data

import com.renea.arete_social.feature.tamagotchi.brain.*

/** Adapter for the future authenticated foreground transport and approval UI.
 * No subscription is started here. The caller must supply independently verified live trust. */
internal class MichiSessionReceiver(private val local: MichiPeer, private val repository: PetRepositoryLocal,
    clock: () -> Long = System::currentTimeMillis) {
    private val session = MichiSocialSession(local, clock)
    fun receive(proposal: MichiSignedProposal, trust: MichiLiveTrust) = session.offer(proposal, trust)
    fun pending() = session.requests()
    fun reject(id: String) = session.reject(id)
    fun revoke() = session.close()
    suspend fun acceptExplicitly(id: String, trust: () -> MichiLiveTrust?, sign: (String) -> String?) =
        session.accept(id, trust, sign) { receipt, authorize -> repository.commitMichiEncounter(local, receipt, authorize) }
}
