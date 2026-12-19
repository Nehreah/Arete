package com.renea.arete_social.data.crypto

import com.renea.arete_social.domain.crypto.PinesDeRemitente

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import com.renea.arete_social.data.local.prefs.PreferenciasCifradasFactory
import java.util.concurrent.ConcurrentHashMap

private const val PREFS_NAME_CIFRADO = "antired_pines_cifrado"
private const val TAG = "PinesIdentidad"

/**
 * Estado de verificación de la identidad criptográfica de un peer (TOFU).
 */
enum class EstadoVerificacionIdentidad {
    VERIFICADO,        // Clave de firma validada por contacto directo o QR verificado
    NO_VERIFICADO,     // Clave vista únicamente por Mesh (offline)
    ALERTA_CONFLICTO   // La clave de firma presentada difiere de la clave previamente conocida
}

/**
 * Almacén de pines de identidad de claves públicas asociadas a cada remitente (TOFU: Trust On First Use).
 * Persistido de forma segura en [EncryptedSharedPreferences] respaldado por el Android Keystore.
 * Falla cerrado si el Keystore no está disponible.
 */
class PinesIdentidad(
    private val context: Context? = null,
    private val prefsOverride: SharedPreferences? = null
) : PinesDeRemitente {

    private val prefs: SharedPreferences by lazy {
        prefsOverride ?: abrirPrefsCifradas(
            context ?: error("Context o prefsOverride requerido para inicializar PinesIdentidad")
        )
    }

    private val pinCache = ConcurrentHashMap<String, String>()
    private val estadoCache = ConcurrentHashMap<String, EstadoVerificacionIdentidad>()

    private fun claveCache(usuarioId: String): String =
        usuarioId.trim().replace("-", "").lowercase()

    private fun abrirPrefsCifradas(ctx: Context): SharedPreferences {
        return runCatching {
            PreferenciasCifradasFactory.abrir(ctx, PREFS_NAME_CIFRADO)
        }.getOrElse { error ->
            Log.e(TAG, "Keystore no disponible para pines de identidad. Fallando cerrado por seguridad.", error)
            throw SecurityException("Almacén seguro de pines de identidad no disponible: ${error.message}", error)
        }
    }

    private fun clavesCandidatas(usuarioId: String): List<String> {
        val limpia = usuarioId.trim()
        if (limpia.isEmpty()) return emptyList()
        val norm = limpia.replace("-", "").lowercase()
        return if (norm.isNotEmpty() && norm != limpia) {
            listOf(limpia, norm)
        } else {
            listOf(limpia)
        }
    }

    override fun obtener(usuarioId: String): String? {
        val k = claveCache(usuarioId)
        if (k.isEmpty()) return null
        pinCache[k]?.let { return it }
        for (c in clavesCandidatas(usuarioId)) {
            val p = prefs.getString("pin_$c", null) ?: prefs.getString(c, null)
            if (p != null) {
                if (pinCache.size > 512) pinCache.clear()
                pinCache[k] = p
                return p
            }
        }
        return null
    }

    override fun fijarRemitente(usuarioId: String, clavePublica: String, verificado: Boolean) {
        val estado = if (verificado) EstadoVerificacionIdentidad.VERIFICADO else EstadoVerificacionIdentidad.NO_VERIFICADO
        fijar(usuarioId, clavePublica, estado)
    }

    fun obtenerEstado(usuarioId: String): EstadoVerificacionIdentidad {
        val k = claveCache(usuarioId)
        if (k.isEmpty()) return EstadoVerificacionIdentidad.NO_VERIFICADO
        estadoCache[k]?.let { return it }
        for (c in clavesCandidatas(usuarioId)) {
            val str = prefs.getString("estado_$c", null)
            if (str != null) {
                val est = runCatching { EstadoVerificacionIdentidad.valueOf(str) }.getOrDefault(EstadoVerificacionIdentidad.NO_VERIFICADO)
                if (estadoCache.size > 512) estadoCache.clear()
                estadoCache[k] = est
                return est
            }
        }
        return EstadoVerificacionIdentidad.NO_VERIFICADO
    }

    fun fijar(
        usuarioId: String,
        clave: String,
        estado: EstadoVerificacionIdentidad = EstadoVerificacionIdentidad.NO_VERIFICADO
    ) {
        val pinExistente = obtener(usuarioId)
        val estadoExistente = obtenerEstado(usuarioId)
        if (pinExistente == clave && estadoExistente == EstadoVerificacionIdentidad.VERIFICADO &&
            estado == EstadoVerificacionIdentidad.NO_VERIFICADO
        ) return

        // S-02: Si ya existe un pin previo y la nueva clave es discordante:
        if (pinExistente != null && pinExistente != clave) {
            // Un contacto VERIFICADO nunca se degrada ni sobreescribe por un paquete NO_VERIFICADO
            if (estadoExistente == EstadoVerificacionIdentidad.VERIFICADO && estado != EstadoVerificacionIdentidad.VERIFICADO) {
                Log.w(TAG, "Intento de sobreescribir identidad VERIFICADA de $usuarioId rechazado por seguridad.")
                return
            }
            // Si estaba en NO_VERIFICADO y llega una clave distinta sin verificación, marcar conflicto
            if (estado != EstadoVerificacionIdentidad.VERIFICADO) {
                Log.w(TAG, "Conflicto TOFU al fijar clave para $usuarioId: se mantiene pin previo y se alerta conflicto.")
                actualizarEstado(usuarioId, EstadoVerificacionIdentidad.ALERTA_CONFLICTO)
                return
            }
        }

        val editor = prefs.edit()
        for (c in clavesCandidatas(usuarioId)) {
            editor.putString("pin_$c", clave)
            editor.putString("estado_$c", estado.name)
            editor.remove(c)
        }
        editor.commit()
        val k = claveCache(usuarioId)
        if (k.isNotEmpty()) {
            if (pinCache.size > 512) pinCache.clear()
            if (estadoCache.size > 512) estadoCache.clear()
            pinCache[k] = clave
            estadoCache[k] = estado
        }
    }

    fun actualizarEstado(usuarioId: String, estado: EstadoVerificacionIdentidad) {
        val editor = prefs.edit()
        for (c in clavesCandidatas(usuarioId)) {
            editor.putString("estado_$c", estado.name)
        }
        editor.commit()
        val k = claveCache(usuarioId)
        if (k.isNotEmpty()) {
            if (estadoCache.size > 512) estadoCache.clear()
            estadoCache[k] = estado
        }
    }

    /**
     * Elimina el pin y el estado de identidad asociado a [usuarioId].
     * Permite reiniciar el handshake TOFU cuando el usuario confía en que el par
     * reinstaló la app legítimamente o cambió de dispositivo.
     */
    fun borrar(usuarioId: String) {
        val editor = prefs.edit()
        for (c in clavesCandidatas(usuarioId)) {
            editor.remove("pin_$c")
            editor.remove("estado_$c")
            editor.remove(c)
        }
        editor.commit()
        val k = claveCache(usuarioId)
        if (k.isNotEmpty()) {
            pinCache.remove(k)
            estadoCache.remove(k)
        }
    }
}
