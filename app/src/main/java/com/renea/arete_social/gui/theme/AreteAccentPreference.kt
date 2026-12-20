package com.renea.arete_social.gui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Preferencia local estrictamente visual para el acento secundario de Aréte Nocturno.
 * Aislada de GestorSesionLocal, perfil público y comunicaciones.
 */
object AreteAccentPreference {
    private const val PREFS_NAME = "arete_ui_accent_prefs"
    private const val KEY_ACCENT = "arete_ui_accent_v1"

    var accent by mutableStateOf(AreteAccent.VIOLET)
        private set

    @Volatile
    private var loaded = false

    fun cargarSiNecesario(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val appCtx = context.applicationContext
            val raw = appCtx
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_ACCENT, null)
            accent = AreteAccent.fromStorageId(raw)
            loaded = true
        }
    }

    fun establecer(context: Context, nuevoAcento: AreteAccent) {
        accent = nuevoAcento
        loaded = true
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACCENT, nuevoAcento.storageId)
            .apply()
    }

    fun restablecer(context: Context) {
        establecer(context, AreteAccent.VIOLET)
    }
}
