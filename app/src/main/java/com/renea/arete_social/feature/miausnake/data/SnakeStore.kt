package com.renea.arete_social.feature.miausnake.data

import android.content.Context
import com.renea.arete_social.feature.miausnake.levels.ProgressBook

/** Persistencia de Miau Snake. Una interfaz para poder probar la lógica sin Android. */
interface SnakeStore {
    fun loadProgress(): ProgressBook
    fun saveProgress(book: ProgressBook)
    fun loadPrefs(): SnakePrefs
    fun savePrefs(prefs: SnakePrefs)
}

class InMemorySnakeStore : SnakeStore {
    private var book = ProgressBook.EMPTY
    private var prefs = SnakePrefs()
    override fun loadProgress() = book
    override fun saveProgress(book: ProgressBook) { this.book = book }
    override fun loadPrefs() = prefs
    override fun savePrefs(prefs: SnakePrefs) { this.prefs = prefs }
}

/** SharedPreferences, particionadas por usuario cuando se provee [usuarioId]. */
class SharedPrefsSnakeStore(context: Context, usuarioId: String? = null) : SnakeStore {
    private val fileName = nombreArchivo(FILE, usuarioId)
    private val sp = context.applicationContext.getSharedPreferences(fileName, Context.MODE_PRIVATE)

    override fun loadProgress(): ProgressBook = ProgressBook.fromText(sp.getString(KEY_PROGRESS, null))

    override fun saveProgress(book: ProgressBook) {
        sp.edit().putString(KEY_PROGRESS, book.toText()).apply()
    }

    override fun loadPrefs(): SnakePrefs = SnakePrefsCodec.decode(sp.getString(KEY_PREFS, null))

    override fun savePrefs(prefs: SnakePrefs) {
        sp.edit().putString(KEY_PREFS, SnakePrefsCodec.encode(prefs)).apply()
    }

    private companion object {
        const val FILE = "arete_miausnake"
        const val KEY_PROGRESS = "progress_v1"
        const val KEY_PREFS = "prefs_v1"

        fun nombreArchivo(base: String, usuarioId: String?): String {
            val clean = usuarioId?.trim()?.replace(Regex("[^A-Za-z0-9_-]"), "_").orEmpty()
            return if (clean.isEmpty()) base else "${base}_$clean"
        }
    }
}
