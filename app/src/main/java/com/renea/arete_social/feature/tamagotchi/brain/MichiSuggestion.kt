package com.renea.arete_social.feature.tamagotchi.brain

/** Optional, foreground-only UI proposal. Never starts a game or modifies care, XP or inventory. */
internal enum class MichiSuggestedGame(val label: String) { SNAKE("Bug Eater"), HANGMAN("Hangman") }
internal data class MichiSuggestion(val game: MichiSuggestedGame, val shownAt: Long)
internal object MichiSuggestionPolicy {
    const val WAIT_MS = 120_000L
    const val TTL_MS = 15_000L
    const val THOUGHT_GAP_MS = 5_000L

    fun eligible(needs: MichiNeeds, enabled: Boolean, foreground: Boolean, free: Boolean,
                 snake: Boolean, hangman: Boolean): Boolean = enabled && foreground && free &&
        MichiInitiative.calm(needs) && needs.energy > 55 && needs.health > 50 && (snake || hangman)

    fun choose(snake: Boolean, hangman: Boolean, favorite: MichiFavorite?,
               habitual: MichiFavorite?, style: MichiStyle): MichiSuggestedGame? {
        fun map(value: MichiFavorite?) = when (value) {
            MichiFavorite.SNAKE -> MichiSuggestedGame.SNAKE.takeIf { snake }
            MichiFavorite.HANGMAN -> MichiSuggestedGame.HANGMAN.takeIf { hangman }
            else -> null
        }
        return map(favorite) ?: map(habitual) ?: when {
            snake && hangman -> if (style.favorite == MichiObject.BOWL || style.favorite == MichiObject.SCRATCH)
                MichiSuggestedGame.SNAKE else MichiSuggestedGame.HANGMAN
            snake -> MichiSuggestedGame.SNAKE
            hangman -> MichiSuggestedGame.HANGMAN
            else -> null
        }
    }
    fun ready(started: Long, now: Long, idle: Boolean, eligible: Boolean, lastThought: Long?): Boolean =
        eligible && idle && started >= 0 && now >= started && now - started >= WAIT_MS &&
            (lastThought == null || (lastThought >= 0 && now >= lastThought && now - lastThought >= THOUGHT_GAP_MS))
    fun valid(proposal: MichiSuggestion, now: Long, eligible: Boolean, idle: Boolean,
              snake: Boolean, hangman: Boolean): Boolean = eligible && idle && proposal.shownAt >= 0 &&
        now >= proposal.shownAt && now - proposal.shownAt < TTL_MS &&
        (if (proposal.game == MichiSuggestedGame.SNAKE) snake else hangman)
}
