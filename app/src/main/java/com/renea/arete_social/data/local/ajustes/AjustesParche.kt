package com.renea.arete_social.data.local.ajustes

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.domain.model.EstadoPublicoMichi

/** Preferencias locales de Parche y estado efímero de Michi. */
object AjustesParche {
    private const val PREFS = "arete_parche"
    private const val ACTIVADO = "activado"
    private const val ESTADO = "estado_texto"
    private const val ESTADO_HASTA = "estado_hasta"
    private const val ESTADO_REVISION = "estado_revision"
    const val DURACION_ESTADO_MS = EstadoPublicoMichi.DURACION_MS

    fun activado(context: Context): Boolean = prefs(context).getBoolean(ACTIVADO, false)
    fun definirActivado(context: Context, activo: Boolean) {
        prefs(context).edit().putBoolean(ACTIVADO, activo).apply()
        // Compartir por cercanía solo se habilita cuando la persona activa Parche expresamente.
        AjustesPases.definirCompartir(context, activo)
    }

    @Synchronized
    fun guardarEstado(context: Context, texto: String, ahora: Long = System.currentTimeMillis()) {
        val limpio = texto.trim().take(60)
        val p = prefs(context)
        val revision = maxOf(ahora, revisionEstado(p) + 1)
        p.edit()
            .putString(ESTADO, limpio)
            .putLong(ESTADO_HASTA, if (limpio.isEmpty()) 0L else ahora + DURACION_ESTADO_MS)
            .putLong(ESTADO_REVISION, revision)
            .apply()
    }

    fun estado(context: Context, ahora: Long = System.currentTimeMillis()): String? =
        estadoPublico(context, ahora)?.texto?.takeIf { it.isNotEmpty() }

    @Synchronized
    fun estadoPublico(context: Context, ahora: Long = System.currentTimeMillis()): EstadoPublicoMichi? {
        val p = prefs(context)
        val revision = revisionEstado(p)
        if (revision <= 0) return null
        val texto = p.getString(ESTADO, null)?.trim().orEmpty().take(60)
        val vence = p.getLong(ESTADO_HASTA, 0L)
        if (texto.isNotEmpty() && vence > ahora) return EstadoPublicoMichi(revision, texto, vence)
        if (texto.isNotEmpty()) {
            p.edit().remove(ESTADO).remove(ESTADO_HASTA).putLong(ESTADO_REVISION, revision).apply()
        }
        return EstadoPublicoMichi(revision, "", 0L)
    }

    fun venceEstado(context: Context): Long = prefs(context).getLong(ESTADO_HASTA, 0L)

    private fun revisionEstado(p: SharedPreferences): Long =
        p.getLong(ESTADO_REVISION, (p.getLong(ESTADO_HASTA, 0L) - DURACION_ESTADO_MS).coerceAtLeast(0L))

    /** Limpia el estado efímero y la activación de Parche al cerrar sesión. */
    @Synchronized
    fun limpiar(context: Context) {
        val p = prefs(context)
        // Conservar una revisión de baja para el próximo inicio con la misma identidad.
        val revision = maxOf(System.currentTimeMillis(), revisionEstado(p) + 1)
        p.edit().clear().putLong(ESTADO_REVISION, revision).apply()
        AjustesPases.definirCompartir(context, false)
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
