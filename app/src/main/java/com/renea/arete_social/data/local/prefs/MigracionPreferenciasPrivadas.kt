package com.renea.arete_social.data.local.prefs

import android.content.Context
import android.content.SharedPreferences
import java.io.IOException

/** Migra una vez; la copia legada permanece disponible si no se puede confirmar el cifrado. */
internal object MigracionPreferenciasPrivadas {
    private const val MIGRADA = "__arete_migrada_a_keystore_v1"

    @Synchronized
    fun abrir(contexto: Context, nombreLegado: String): SharedPreferences {
        val app = contexto.applicationContext
        val destino = PreferenciasCifradasFactory.abrir(app, "${nombreLegado}_cifrado_v1")
        val legado = app.getSharedPreferences(nombreLegado, Context.MODE_PRIVATE)
        migrar(legado, destino)
        if (legado.all.isNotEmpty()) app.deleteSharedPreferences(nombreLegado)
        return destino
    }

    internal fun migrar(legado: SharedPreferences, destino: SharedPreferences) {
        if (destino.getBoolean(MIGRADA, false)) return
        val editor = destino.edit()
        for ((clave, valor) in legado.all) {
            when (valor) {
                is String -> editor.putString(clave, valor)
                is Boolean -> editor.putBoolean(clave, valor)
                is Int -> editor.putInt(clave, valor)
                is Long -> editor.putLong(clave, valor)
                is Float -> editor.putFloat(clave, valor)
                is Set<*> -> editor.putStringSet(clave, valor.map { it as String }.toSet())
                else -> throw IOException("Valor de preferencias no compatible.")
            }
        }
        editor.putBoolean(MIGRADA, true)
        if (!editor.commit()) {
            // Android puede haber actualizado su copia en memoria pese al fallo de disco.
            val restaurar = destino.edit()
            restaurar.remove(MIGRADA)
            restaurar.commit()
            throw IOException("No se pudo confirmar el guardado de preferencias cifradas.")
        }
    }
}
