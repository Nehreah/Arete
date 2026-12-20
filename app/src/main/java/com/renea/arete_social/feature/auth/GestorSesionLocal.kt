package com.renea.arete_social.feature.auth

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Recuerda, en el propio dispositivo, cuál fue el último usuario con sesión
 * iniciada (con cuenta o invitado) de forma 100% local, síncrona y sin red.
 */
object GestorSesionLocal {

    private const val PREFS_NAME = "antired_sesion_local_prefs"
    private const val KEY_ULTIMO_USUARIO_ID = "ultimo_usuario_id"
    private const val KEY_ULTIMO_NOMBRE = "ultimo_nombre_perfil"
    private const val KEY_ULTIMA_FOTO = "ultima_foto_perfil"
    private const val KEY_ULTIMA_PORTADA = "ultima_portada_perfil"
    private const val KEY_MODO_TEMA = "modo_tema_comunidad"
    private const val KEY_ONBOARDING_COMPLETADO = "onboarding_completado_v1"
    private const val KEY_NOMBRE_MICHI = "nombre_michi_mascota"
    private const val KEY_BATERIA_SOLICITADA = "optimizacion_bateria_solicitada_v1" // gitleaks:allow (nombre de preferencia, no un secreto)
    private const val KEY_ULTIMA_LAT = "ultima_ubicacion_lat"
    private const val KEY_ULTIMA_LON = "ultima_ubicacion_lon"
    private const val KEY_ULTIMA_UBI_TS = "ultima_ubicacion_ts"

    private var prefs: SharedPreferences? = null
    private var migrarRuta: (String?, Boolean) -> String? = { ruta, _ -> rutaSinMigrar(ruta) }
    private val _usuarioActivo = MutableStateFlow<String?>(null)
    val usuarioActivo = _usuarioActivo.asStateFlow()
    private val _visibilidad = MutableStateFlow(com.renea.arete_social.domain.model.Visibilidad.VISIBLE)
    val visibilidad: kotlinx.coroutines.flow.StateFlow<com.renea.arete_social.domain.model.Visibilidad> =
        _visibilidad.asStateFlow()


    fun inicializar(context: Context, migrarRuta: (String?, Boolean) -> String?) {
        if (prefs != null) return
        this.migrarRuta = migrarRuta
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _usuarioActivo.value = obtenerUltimoUsuario()
        _visibilidad.value = obtenerUltimaVisibilidad()
    }

    internal fun inicializarConPrefs(prefsParaPrueba: SharedPreferences?) {
        prefs = prefsParaPrueba
        migrarRuta = { ruta, _ -> rutaSinMigrar(ruta) }
        _usuarioActivo.value = obtenerUltimoUsuario()
        _visibilidad.value = obtenerUltimaVisibilidad()
    }

    private fun rutaSinMigrar(ruta: String?): String? =
        ruta?.takeIf { it.isNotBlank() && !it.startsWith("data:image/") }

    /** Se llama tras registrar(), iniciarSesion() o entrarComoInvitado() exitosos. */
    fun guardarUltimoUsuario(usuarioId: String) {
        prefs?.edit()?.putString(KEY_ULTIMO_USUARIO_ID, usuarioId)?.apply()
        _usuarioActivo.value = obtenerUltimoUsuario()
    }

    fun obtenerUltimoUsuario(): String? = prefs?.getString(KEY_ULTIMO_USUARIO_ID, null)

    /**
     * Último nombre de perfil conocido en este dispositivo (registro/login, o la
     * última vez que [obtenerPorId] respondió con red). Es lo que se ve sin wifi:
     * en el perfil propio como respaldo, y en el radar BLE como nombre anunciado
     * a otros — ver [com.renea.arete_social.data.proximity.ble.ProximityManagerBle].
     */
    fun guardarUltimoNombre(nombre: String) {
        if (nombre.isBlank()) return
        prefs?.edit()?.putString(KEY_ULTIMO_NOMBRE, nombre)?.apply()
    }

    fun obtenerUltimoNombre(): String? = prefs?.getString(KEY_ULTIMO_NOMBRE, null)

    fun guardarUltimaFoto(foto: String?) {
        val editor = prefs?.edit() ?: return
        if (foto.isNullOrBlank() || foto.startsWith("data:")) {
            editor.remove(KEY_ULTIMA_FOTO)
        } else {
            editor.putString(KEY_ULTIMA_FOTO, foto)
        }
        editor.apply()
    }

    fun obtenerUltimaFoto(): String? {
        val f = prefs?.getString(KEY_ULTIMA_FOTO, null)
        return migrarRuta(f, true)
    }

    /** Última portada conocida (ruta o URL), para mostrarla sin red. Con null o vacío se borra (la quitaron). */
    fun guardarUltimaPortada(portada: String?) {
        val editor = prefs?.edit() ?: return
        if (portada.isNullOrBlank() || portada.startsWith("data:")) {
            editor.remove(KEY_ULTIMA_PORTADA)
        } else {
            editor.putString(KEY_ULTIMA_PORTADA, portada)
        }
        editor.apply()
    }

    fun obtenerUltimaPortada(): String? {
        val p = prefs?.getString(KEY_ULTIMA_PORTADA, null)
        return migrarRuta(p, false)
    }

    /**
     * Preferencia de modo día/noche de la pantalla de Comunidad (Plan de Fidelidad Visual
     * v2, sección 3 — "Persistir preferencia de tema"). Mismo patrón que [guardarUltimaFoto]:
     * lectura local, síncrona, sin red. `null` = "sin preferencia guardada todavía", para
     * que el llamador decida el default (hoy: OSCURO, ver [ModoTema]).
     */
    fun guardarModoTema(modoTema: com.renea.arete_social.gui.theme.ModoTema) {
        prefs?.edit()?.putString(KEY_MODO_TEMA, modoTema.name)?.apply()
    }

    fun obtenerModoTema(): com.renea.arete_social.gui.theme.ModoTema? =
        prefs?.getString(KEY_MODO_TEMA, null)?.let {
            runCatching { com.renea.arete_social.gui.theme.ModoTema.valueOf(it) }.getOrNull()
        }

    fun guardarUltimaVisibilidad(visibilidad: com.renea.arete_social.domain.model.Visibilidad) {
        prefs?.edit()?.putString("ultima_visibilidad", visibilidad.name)?.apply()
        _visibilidad.value = obtenerUltimaVisibilidad()
    }

    fun obtenerUltimaVisibilidad(): com.renea.arete_social.domain.model.Visibilidad =
        prefs?.getString("ultima_visibilidad", null)?.let {
            com.renea.arete_social.domain.model.Visibilidad.desdeServidor(it)
        } ?: com.renea.arete_social.domain.model.Visibilidad.VISIBLE

    /** Devuelve true si el usuario ya completó la bienvenida inicial (alias, avatar, michi y términos +18). */
    fun estaOnboardingCompletado(): Boolean =
        prefs?.getBoolean(KEY_ONBOARDING_COMPLETADO, false) ?: false

    fun guardarOnboardingCompletado(completado: Boolean = true) {
        prefs?.edit()?.putBoolean(KEY_ONBOARDING_COMPLETADO, completado)?.apply()
    }

    fun guardarNombreMichi(nombre: String) {
        if (nombre.isNotBlank()) {
            prefs?.edit()?.putString(KEY_NOMBRE_MICHI, nombre.trim())?.apply()
        }
    }

    fun obtenerNombreMichi(): String =
        prefs?.getString(KEY_NOMBRE_MICHI, null) ?: "Michi"

    fun yaSolicitoOptimizacionBateria(): Boolean =
        prefs?.getBoolean(KEY_BATERIA_SOLICITADA, false) ?: false

    fun marcarOptimizacionBateriaSolicitada() {
        prefs?.edit()?.putBoolean(KEY_BATERIA_SOLICITADA, true)?.apply()
    }

    fun guardarUltimaUbicacion(latitud: Double, longitud: Double, timestamp: Long = System.currentTimeMillis()) {
        if (!latitud.isFinite() || !longitud.isFinite()) return
        if (latitud !in -90.0..90.0 || longitud !in -180.0..180.0) return
        if (latitud == 0.0 && longitud == 0.0) return
        prefs?.edit()
            ?.putString(KEY_ULTIMA_LAT, latitud.toString())
            ?.putString(KEY_ULTIMA_LON, longitud.toString())
            ?.putLong(KEY_ULTIMA_UBI_TS, timestamp)
            ?.apply()
    }

    fun obtenerUltimaUbicacion(): com.renea.arete_social.domain.model.Ubicacion? {
        val lat = prefs?.getString(KEY_ULTIMA_LAT, null)?.toDoubleOrNull() ?: return null
        val lon = prefs?.getString(KEY_ULTIMA_LON, null)?.toDoubleOrNull() ?: return null
        if (!lat.isFinite() || !lon.isFinite() || (lat == 0.0 && lon == 0.0)) return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        val ts = prefs?.getLong(KEY_ULTIMA_UBI_TS, 0L) ?: 0L
        return com.renea.arete_social.domain.model.Ubicacion(lat, lon, ts)
    }

    /** Se llama al cerrar sesión explícitamente desde Perfil: si no se
     * borrara, la próxima vez que se abra la app (incluso sin wifi) se
     * volvería a entrar sola con este mismo usuario, como si nunca se
     * hubiera cerrado sesión. */
    fun limpiar() {
        prefs?.edit()
            ?.remove(KEY_ULTIMO_USUARIO_ID)
            ?.remove(KEY_ULTIMO_NOMBRE)
            ?.remove(KEY_ULTIMA_FOTO)
            ?.remove(KEY_ULTIMA_PORTADA)
            ?.remove("ultima_visibilidad")
            ?.remove(KEY_ONBOARDING_COMPLETADO)
            ?.remove(KEY_NOMBRE_MICHI)
            ?.apply()
        _usuarioActivo.value = null
        _visibilidad.value = obtenerUltimaVisibilidad()
    }
}
