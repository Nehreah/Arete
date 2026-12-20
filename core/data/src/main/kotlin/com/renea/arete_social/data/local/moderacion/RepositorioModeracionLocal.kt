package com.renea.arete_social.data.local.moderacion

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.domain.model.MotivoReporte
import com.renea.arete_social.domain.model.TipoReporte
import com.renea.arete_social.domain.repository.EnvioDeReporteNoDisponible
import com.renea.arete_social.domain.repository.RepositorioModeracion

class RepositorioModeracionLocal(
    context: Context? = null,
    private val miUsuarioIdProveedor: (() -> String?)? = null,
    prefsOverride: SharedPreferences? = null,
    private val onUsuarioBloqueado: (suspend (String) -> Unit)? = null
) : RepositorioModeracion {

    private val prefs: SharedPreferences? =
        prefsOverride ?: context?.getSharedPreferences("antired_moderacion_local_prefs", Context.MODE_PRIVATE)

    private fun claveBloqueados(): String {
        val uid = miUsuarioIdProveedor?.invoke()?.trim()?.takeIf { it.isNotEmpty() }
        return if (uid != null) "usuarios_bloqueados_$uid" else "usuarios_bloqueados"
    }

    override suspend fun estaBloqueado(usuarioId: String): Boolean {
        if (usuarioId.isBlank()) return false
        val bloqueados = prefs?.getStringSet(claveBloqueados(), emptySet()) ?: emptySet()
        return bloqueados.contains(usuarioId)
    }

    override suspend fun bloquearUsuario(usuarioId: String): Result<Unit> {
        if (usuarioId.isBlank()) return Result.success(Unit)
        val clave = claveBloqueados()
        val actual = prefs?.getStringSet(clave, emptySet())?.toMutableSet() ?: mutableSetOf()
        actual.add(usuarioId)
        prefs?.edit()?.putStringSet(clave, actual)?.apply()
        onUsuarioBloqueado?.invoke(usuarioId)
        return Result.success(Unit)
    }

    override suspend fun desbloquearUsuario(usuarioId: String): Result<Unit> {
        if (usuarioId.isBlank()) return Result.success(Unit)
        val clave = claveBloqueados()
        val actual = prefs?.getStringSet(clave, emptySet())?.toMutableSet() ?: mutableSetOf()
        actual.remove(usuarioId)
        prefs?.edit()?.putStringSet(clave, actual)?.apply()
        return Result.success(Unit)
    }

    /** Synchronous local snapshot for foreground authorization. Null means unavailable. */
    fun bloqueosMichiActuales(): Set<String>? =
        prefs?.getStringSet(claveBloqueados(), emptySet())?.toSet()

    override suspend fun obtenerUsuariosBloqueados(): Set<String> {
        return prefs?.getStringSet(claveBloqueados(), emptySet()) ?: emptySet()
    }

    override suspend fun enviarReporte(
        tipo: TipoReporte,
        motivo: MotivoReporte,
        reportadoId: String?,
        referenciaId: String?,
        descripcion: String?,
        bloquearTambien: Boolean
    ): Result<Unit> {
        if (bloquearTambien && !reportadoId.isNullOrBlank()) {
            bloquearUsuario(reportadoId)
        }
        return Result.failure(EnvioDeReporteNoDisponible())
    }
}
