package com.renea.arete_social.feature.miausnake.data

import com.renea.arete_social.feature.miausnake.match.MatchLedger
import com.renea.arete_social.feature.miausnake.social.ChallengeBook
import com.renea.arete_social.feature.miausnake.social.DailyBook
import com.renea.arete_social.feature.miausnake.social.DeferredOutbox
import com.renea.arete_social.feature.miausnake.social.SeenIds

/** Persistencia de retos, cola diferida, duelos cercanos y última medición de transporte. */
interface SocialStore {
    fun loadChallenges(): ChallengeBook
    fun saveChallenges(book: ChallengeBook)
    fun loadDaily(): DailyBook
    fun saveDaily(book: DailyBook)
    fun loadOutbox(): DeferredOutbox
    fun saveOutbox(outbox: DeferredOutbox)
    fun loadSeen(): SeenIds
    fun saveSeen(seen: SeenIds)

    fun loadMatches(): MatchLedger
    fun saveMatches(ledger: MatchLedger)

    fun loadSpike(): String?
    fun saveSpike(text: String)
}

class InMemorySocialStore : SocialStore {
    private var challenges = ChallengeBook.EMPTY
    private var daily = DailyBook.EMPTY
    private var outbox = DeferredOutbox.EMPTY
    private var seen = SeenIds.EMPTY
    private var matches = MatchLedger.EMPTY
    private var spike: String? = null
    override fun loadChallenges() = challenges
    override fun saveChallenges(book: ChallengeBook) { challenges = book }
    override fun loadDaily() = daily
    override fun saveDaily(book: DailyBook) { daily = book }
    override fun loadOutbox() = outbox
    override fun saveOutbox(outbox: DeferredOutbox) { this.outbox = outbox }
    override fun loadSeen() = seen
    override fun saveSeen(seen: SeenIds) { this.seen = seen }
    override fun loadMatches() = matches
    override fun saveMatches(ledger: MatchLedger) { matches = ledger }
    override fun loadSpike() = spike
    override fun saveSpike(text: String) { spike = text }
}
