package com.renea.arete_social.feature.tamagotchi.brain

fun main() {
    var checks = 0
    fun verify(ok: Boolean, message: String) { check(ok) { "Check ${checks + 1}: $message" }; checks++ }
    val p = MichiSuggestionPolicy
    val calm = MichiNeeds(80, 80, 80, 80, 80, 100, false)
    val booleans = listOf(false, true)
    val styles = listOf(MichiStyles.energetic, MichiStyles.quiet, MichiStyles.curious,
        MichiStyles.social, MichiStyles.foodie, MichiStyles.artist)
    for (enabled in booleans) for (foreground in booleans) for (free in booleans)
        for (snake in booleans) for (hangman in booleans) {
            verify(p.eligible(calm, enabled, foreground, free, snake, hangman) ==
                (enabled && foreground && free && (snake || hangman)), "eligibility")
            for (bad in listOf(calm.copy(sick=true), calm.copy(hunger=30), calm.copy(hydration=30),
                calm.copy(energy=55), calm.copy(happiness=30), calm.copy(hygiene=30), calm.copy(health=50)))
                verify(!p.eligible(bad, enabled, foreground, free, snake, hangman), "urgent/rest priority")
            for (style in styles) for (fav in listOf(null) + MichiFavorite.entries)
                for (habit in listOf(null, MichiFavorite.SNAKE, MichiFavorite.HANGMAN)) {
                    val game = p.choose(snake, hangman, fav, habit, style)
                    verify((game != null) == (snake || hangman), "available game")
                    verify(game != MichiSuggestedGame.SNAKE || snake, "snake gate")
                    verify(game != MichiSuggestedGame.HANGMAN || hangman, "hangman gate")
                    if (fav == MichiFavorite.SNAKE && snake) verify(game == MichiSuggestedGame.SNAKE, "explicit snake")
                    if (fav == MichiFavorite.HANGMAN && hangman) verify(game == MichiSuggestedGame.HANGMAN, "explicit hangman")
                    if ((fav == null || fav !in listOf(MichiFavorite.SNAKE,MichiFavorite.HANGMAN)) && snake && hangman) {
                        if (habit == MichiFavorite.SNAKE) verify(game == MichiSuggestedGame.SNAKE, "habit snake")
                        if (habit == MichiFavorite.HANGMAN) verify(game == MichiSuggestedGame.HANGMAN, "habit hangman")
                    }
                }
        }
    val start = 500L
    for (delta in listOf(-501L,-1,0,1,119999,120000,120001,150000)) for (idle in booleans) for (eligible in booleans) {
        val now = start + delta
        for (last in listOf(null,-1L,now-5001,now-5000,now-4999,now,now+1)) {
            val expected = idle && eligible && delta >= p.WAIT_MS && (last == null || (last >= 0 && now-last >= p.THOUGHT_GAP_MS))
            verify(p.ready(start,now,idle,eligible,last)==expected,"delay or thought gap")
        }
    }
    verify(!p.ready(-1, 999999, true, true, null), "invalid monotonic start")
    for (game in MichiSuggestedGame.entries) for (delta in -10L..15010L step 17)
        for (eligible in booleans) for (idle in booleans) for (snake in booleans) for (hangman in booleans) {
            val proposal = MichiSuggestion(game,start)
            verify(p.valid(proposal,start+delta,eligible,idle,snake,hangman)==
                (eligible && idle && delta in 0 until p.TTL_MS && (if (game == MichiSuggestedGame.SNAKE) snake else hangman)), "expiration and revalidation")
        }
    verify(!p.valid(MichiSuggestion(MichiSuggestedGame.SNAKE,-1),0,true,true,true,true),"invalid timestamp")
    verify(p.valid(MichiSuggestion(MichiSuggestedGame.SNAKE,start),start+14999,true,true,true,false), "last valid millisecond")
    verify(!p.valid(MichiSuggestion(MichiSuggestedGame.SNAKE,start),start+15000,true,true,true,false), "exact expiration")
    println("Fase 20: $checks comprobaciones superadas")
}
