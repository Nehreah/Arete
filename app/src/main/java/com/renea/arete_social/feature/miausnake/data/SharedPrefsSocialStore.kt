package com.renea.arete_social.feature.miausnake.data

import android.content.Context
import com.renea.arete_social.feature.miausnake.match.MatchLedger
import com.renea.arete_social.feature.miausnake.social.ChallengeBook
import com.renea.arete_social.feature.miausnake.social.DailyBook
import com.renea.arete_social.feature.miausnake.social.DeferredOutbox
import com.renea.arete_social.feature.miausnake.social.SeenIds

/** SharedPreferences propias de lo social, particionadas por usuario cuando se provee [usuarioId]. */
class SharedPrefsSocialStore(context: Context, usuarioId: String? = null) : SocialStore {
    private val fileName = nombreArchivo(FILE, usuarioId)
    private val sp = context.applicationContext.getSharedPreferences(fileName, Context.MODE_PRIVATE)

    override fun loadChallenges() = ChallengeBook.fromText(sp.getString(KEY_CHALLENGES, null))
    override fun saveChallenges(book: ChallengeBook) { sp.edit().putString(KEY_CHALLENGES, book.toText()).apply() }
    override fun loadDaily() = DailyBook.fromText(sp.getString(KEY_DAILY, null))
    override fun saveDaily(book: DailyBook) { sp.edit().putString(KEY_DAILY, book.toText()).apply() }
    override fun loadOutbox() = DeferredOutbox.fromText(sp.getString(KEY_OUTBOX, null))
    override fun saveOutbox(outbox: DeferredOutbox) { sp.edit().putString(KEY_OUTBOX, outbox.toText()).apply() }
    override fun loadSeen() = SeenIds.fromText(sp.getString(KEY_SEEN, null))
    override fun saveSeen(seen: SeenIds) { sp.edit().putString(KEY_SEEN, seen.toText()).apply() }
    override fun loadMatches() = MatchLedger.fromText(sp.getString(KEY_MATCHES, null))
    override fun saveMatches(ledger: MatchLedger) { sp.edit().putString(KEY_MATCHES, ledger.toText()).apply() }
    override fun loadSpike(): String? = sp.getString(KEY_SPIKE, null)
    override fun saveSpike(text: String) { sp.edit().putString(KEY_SPIKE, text).apply() }

    private companion object {
        const val FILE = "arete_miausnake_social"
        const val KEY_CHALLENGES = "challenges_v1"
        const val KEY_DAILY = "daily_v1"
        const val KEY_OUTBOX = "outbox_v1"
        const val KEY_SEEN = "seen_v1"
        const val KEY_MATCHES = "matches_v1"
        const val KEY_SPIKE = "spike_v1"

        fun nombreArchivo(base: String, usuarioId: String?): String {
            val clean = usuarioId?.trim()?.replace(Regex("[^A-Za-z0-9_-]"), "_").orEmpty()
            return if (clean.isEmpty()) base else "${base}_$clean"
        }
    }
}
