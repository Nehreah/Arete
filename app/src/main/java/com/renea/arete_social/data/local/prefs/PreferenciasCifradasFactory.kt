package com.renea.arete_social.data.local.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Abre el formato existente. Cada almacén conserva su archivo y su política de errores. */
@Suppress("DEPRECATION")
internal object PreferenciasCifradasFactory {
    fun abrir(contexto: Context, nombre: String): SharedPreferences {
        val masterKey = MasterKey.Builder(contexto)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            contexto,
            nombre,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }
}
