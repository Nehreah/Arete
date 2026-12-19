package com.renea.arete_social.feature.auth

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.domain.model.SolicitudAmistad
import com.renea.arete_social.domain.repository.AmistadesServidor
import com.renea.arete_social.domain.repository.RepositorioAmistades
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Estado en memoria y persistencia de amigos y solicitudes de amistad.
 *
 * La fuente de verdad es el SERVIDOR (tabla "amistades"): [sincronizar] la descarga y
 * reemplaza este estado. SharedPreferences queda solo como copia para abrir la app sin red.
 */
object GestorAmistades {
    private var prefs: SharedPreferences? = null
    private var usuarioActualId: String? = null
    private var michiReadyAccount: String? = null
    @Volatile
    private var resolverIdentidad: com.renea.arete_social.domain.repository.ResolverIdentidad? = null
    @Volatile
    private var esUsuarioBloqueado: (String) -> Boolean = { false }

    fun configurarResolver(resolver: com.renea.arete_social.domain.repository.ResolverIdentidad?) {
        resolverIdentidad = resolver
    }

    fun configurarBloqueo(predicado: (String) -> Boolean) {
        esUsuarioBloqueado = predicado
    }

    private fun bloqueado(usuarioId: String?): Boolean =
        !usuarioId.isNullOrBlank() && runCatching { esUsuarioBloqueado(usuarioId) }.getOrDefault(false)

    private fun coincidenIds(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        val ta = a.trim()
        val tb = b.trim()
        if (ta.equals(tb, ignoreCase = true)) return true
        val sa = ta.removePrefix("invitado-local-")
        val sb = tb.removePrefix("invitado-local-")
        if (sa.equals(sb, ignoreCase = true)) return true
        return resolverIdentidad?.mismoUsuario(ta, tb) == true
    }

    private val _amigosIds = MutableStateFlow<Set<String>>(emptySet())
    val amigosIds: StateFlow<Set<String>> = _amigosIds.asStateFlow()

    private val _solicitudes = MutableStateFlow<List<SolicitudAmistad>>(emptyList())
    val solicitudes: StateFlow<List<SolicitudAmistad>> = _solicitudes.asStateFlow()

    private val _solicitudesEnviadasIds = MutableStateFlow<Set<String>>(emptySet())
    val solicitudesEnviadasIds: StateFlow<Set<String>> = _solicitudesEnviadasIds.asStateFlow()

    // Conjunto de solicitudes enviadas que han recibido acuse de recibo (ACK) por Bluetooth/red
    private val _solicitudesEntregadasIds = MutableStateFlow<Set<String>>(emptySet())
    val solicitudesEntregadasIds: StateFlow<Set<String>> = _solicitudesEntregadasIds.asStateFlow()

    // Se incrementa con cada cambio local. Si cambia mientras se descarga del servidor, esa
    // descarga ya está vieja y se descarta (la siguiente sincronización la corrige).
    @Volatile private var version = 0

    // Avisa a quien sincroniza (AreteNavHost) que conviene descargar ya las amistades del servidor.
    private val _pedirSincronizacion = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sincronizacionPedida: SharedFlow<Unit> = _pedirSincronizacion.asSharedFlow()

    /** Sesión con cuenta: las amistades las decide el servidor. Sin cuenta (invitado) solo viven en el teléfono. */
    private val conCuenta: Boolean
        get() = usuarioActualId?.let { it != "invitado" && !it.startsWith("invitado-local-") } == true

    fun pedirSincronizacion() {
        _pedirSincronizacion.tryEmit(Unit)
    }

    /**
     * Llegó (por BLE/WiFi/señal) el aviso de una solicitud nueva. Con cuenta NO se confía en el aviso
     * para cambiar nada: la solicitud ya está en el servidor, así que se descarga de allí.
     */
    fun recibirAvisoSolicitud(solicitud: SolicitudAmistad) {
        if (bloqueado(solicitud.remitenteId)) return
        agregarSolicitud(solicitud)
        if (conCuenta) pedirSincronizacion()
    }

    /** Llegó el aviso de que una solicitud mía fue respondida (o de una amistad nueva). */
    fun recibirAvisoRespuesta(otroId: String, aceptada: Boolean) {
        if (bloqueado(otroId)) return
        val teniaSolicitudEnviada = tieneSolicitudEnviada(otroId)
        quitarSolicitudEnviada(otroId)
        if (aceptada && teniaSolicitudEnviada) {
            agregarAmigo(otroId)
        }
        if (conCuenta) {
            pedirSincronizacion()
        }
    }

    /** Reemplaza el estado local por lo que dice el servidor. */
    fun reemplazarDesdeServidor(datos: AmistadesServidor) {
        val amigosRemotos = datos.amigosIds.filterNot(::bloqueado)
        val solicitudesRemotas = datos.solicitudesRecibidas.filterNot { bloqueado(it.remitenteId) }
        val enviadasRemotas = datos.solicitudesEnviadasIds.filterNot(::bloqueado).toSet()
        if (conCuenta) {
            // H-01: Con cuenta, se reemplaza estrictamente sin unión para no retener amigos locales fraudulentos
            _amigosIds.value = amigosRemotos.toSet()
            _solicitudes.value = solicitudesRemotas
            _solicitudesEnviadasIds.value = enviadasRemotas - amigosRemotos.toSet()
        } else {
            _amigosIds.value = (amigosRemotos + _amigosIds.value.filterNot(::bloqueado)).toSet()
            val conocidas = solicitudesRemotas.map { it.remitenteId }.toSet()
            val localesExtra = _solicitudes.value.filter {
                it.remitenteId !in conocidas && it.remitenteId !in _amigosIds.value && !bloqueado(it.remitenteId)
            }
            _solicitudes.value = solicitudesRemotas + localesExtra
            _solicitudesEnviadasIds.value = (enviadasRemotas + _solicitudesEnviadasIds.value.filterNot(::bloqueado)) - _amigosIds.value
        }
        guardarEnPrefs()
    }

    /**
     * Descarga las amistades de [miId] del servidor. Devuelve true si se aplicaron.
     * Sin red (o con un cambio local en medio) conserva el estado actual.
     */
    suspend fun sincronizar(repositorio: RepositorioAmistades, miId: String): Boolean {
        val versionInicial = version
        val datos = runCatching { repositorio.obtenerTodas(miId) }.getOrNull() ?: return false
        if (version != versionInicial) return false
        reemplazarDesdeServidor(datos)
        return true
    }

    @Synchronized
    fun inicializar(
        context: Context? = null,
        usuarioId: String? = null,
        prefsOverride: SharedPreferences? = null
    ) {
        val targetUid = usuarioId ?: "invitado"
        if (prefs != null && usuarioActualId == targetUid) return
        michiReadyAccount = null
        usuarioActualId = targetUid
        if (context != null) {
            val destinoPrefs = context.applicationContext.getSharedPreferences("antired_amistades_v2_$targetUid", Context.MODE_PRIVATE)
            if (targetUid != "invitado") {
                migrarLegadoSiExiste(context, destinoPrefs)
            }
            prefs = destinoPrefs
        } else if (prefsOverride != null) {
            prefs = prefsOverride
        }
        cargarDesdePrefs()
        if ((context != null || prefsOverride != null) && prefs != null) michiReadyAccount = targetUid
    }

    @Synchronized
    fun limpiar() {
        michiReadyAccount = null
        _amigosIds.value = emptySet()
        _solicitudes.value = emptyList()
        _solicitudesEnviadasIds.value = emptySet()
        _solicitudesEntregadasIds.value = emptySet()
        prefs = null
        usuarioActualId = null
    }

    private fun migrarLegadoSiExiste(context: Context, destinoPrefs: SharedPreferences) {
        runCatching {
            val legado = context.getSharedPreferences("antired_amistades_v2", Context.MODE_PRIVATE)
            if (legado.contains("amigos_ids") || legado.contains("solicitudes_json")) {
                val destVacio = !destinoPrefs.contains("amigos_ids") && !destinoPrefs.contains("solicitudes_json")
                if (destVacio) {
                    val ed = destinoPrefs.edit()
                    legado.getStringSet("amigos_ids", null)?.let { ed.putStringSet("amigos_ids", it.toSet()) }
                    legado.getStringSet("solicitudes_enviadas_ids", null)?.let { ed.putStringSet("solicitudes_enviadas_ids", it.toSet()) }
                    legado.getStringSet("solicitudes_entregadas_ids", null)?.let { ed.putStringSet("solicitudes_entregadas_ids", it.toSet()) }
                    legado.getString("solicitudes_json", null)?.let { ed.putString("solicitudes_json", it) }
                    ed.commit()
                }
                legado.edit().clear().commit()
            }
        }
    }

    private fun cargarDesdePrefs() {
        val p = prefs ?: return
        val amigosSet = (p.getStringSet("amigos_ids", emptySet()) ?: emptySet()).filterNot(::bloqueado).toSet()
        _amigosIds.value = amigosSet

        val enviadasSet = (p.getStringSet("solicitudes_enviadas_ids", emptySet()) ?: emptySet()).filterNot(::bloqueado).toSet()
        _solicitudesEnviadasIds.value = enviadasSet

        val entregadasSet = (p.getStringSet("solicitudes_entregadas_ids", emptySet()) ?: emptySet()).filterNot(::bloqueado).toSet()
        _solicitudesEntregadasIds.value = entregadasSet.intersect(_solicitudesEnviadasIds.value)

        val jsonStr = p.getString("solicitudes_json", "[]") ?: "[]"
        val lista = mutableListOf<SolicitudAmistad>()
        runCatching {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                lista.add(
                    SolicitudAmistad(
                        id = obj.optString("id"),
                        remitenteId = obj.optString("remitenteId"),
                        remitenteNombre = obj.optString("remitenteNombre"),
                        remitenteFoto = obj.optString("remitenteFoto").takeIf { it.isNotBlank() },
                        timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                    )
                )
            }
        }
        _solicitudes.value = lista.filterNot { bloqueado(it.remitenteId) }
    }

    private fun guardarEnPrefs() {
        version++
        val p = prefs ?: return
        p.edit()
            .putStringSet("amigos_ids", _amigosIds.value)
            .putStringSet("solicitudes_enviadas_ids", _solicitudesEnviadasIds.value)
            .putStringSet("solicitudes_entregadas_ids", _solicitudesEntregadasIds.value)
            .apply()

        val arr = JSONArray()
        for (s in _solicitudes.value) {
            val obj = JSONObject().apply {
                put("id", s.id)
                put("remitenteId", s.remitenteId)
                put("remitenteNombre", s.remitenteNombre)
                put("remitenteFoto", s.remitenteFoto ?: "")
                put("timestamp", s.timestamp)
            }
            arr.put(obj)
        }
        p.edit().putString("solicitudes_json", arr.toString()).apply()
    }

    /** Exact accepted friendship for the currently loaded account; fail closed during a switch. */
    @Synchronized internal fun amistadMichiActual(owner: String, remote: String): Boolean =
        michiReadyAccount == owner && usuarioActualId == owner && prefs != null && owner != remote && remote in _amigosIds.value

    fun esAmigo(usuarioId: String): Boolean {
        if (bloqueado(usuarioId)) return false
        return _amigosIds.value.any { coincidenIds(it, usuarioId) }
    }

    fun tieneSolicitud(usuarioId: String): Boolean {
        if (bloqueado(usuarioId)) return false
        return _solicitudes.value.any { coincidenIds(it.remitenteId, usuarioId) }
    }

    fun tieneSolicitudEnviada(usuarioId: String): Boolean {
        if (bloqueado(usuarioId)) return false
        return _solicitudesEnviadasIds.value.any { coincidenIds(it, usuarioId) }
    }

    fun estaSolicitudEntregada(usuarioId: String): Boolean {
        if (bloqueado(usuarioId)) return false
        return _solicitudesEntregadasIds.value.any { coincidenIds(it, usuarioId) }
    }

    fun marcarSolicitudEnviada(usuarioId: String) {
        if (bloqueado(usuarioId)) return
        val nuevo = _solicitudesEnviadasIds.value.toMutableSet()
        nuevo.add(usuarioId)
        _solicitudesEnviadasIds.value = nuevo
        guardarEnPrefs()
    }

    fun marcarSolicitudEntregada(usuarioId: String) {
        if (!tieneSolicitudEnviada(usuarioId)) return
        val nuevo = _solicitudesEntregadasIds.value.toMutableSet()
        if (nuevo.add(usuarioId)) {
            _solicitudesEntregadasIds.value = nuevo
            guardarEnPrefs()
        }
    }

    fun cancelarSolicitudEnviada(usuarioId: String) {
        val nuevo = _solicitudesEnviadasIds.value.filterNot { coincidenIds(it, usuarioId) }.toSet()
        _solicitudesEnviadasIds.value = nuevo

        val entregadas = _solicitudesEntregadasIds.value.filterNot { coincidenIds(it, usuarioId) }.toSet()
        _solicitudesEntregadasIds.value = entregadas

        guardarEnPrefs()
    }

    fun quitarSolicitudEnviada(usuarioId: String) {
        cancelarSolicitudEnviada(usuarioId)
    }

    fun agregarAmigo(usuarioId: String) {
        if (bloqueado(usuarioId)) return
        val nuevo = _amigosIds.value.toMutableSet()
        if (nuevo.none { coincidenIds(it, usuarioId) }) {
            nuevo.add(usuarioId)
        }
        _amigosIds.value = nuevo

        _solicitudesEnviadasIds.value = _solicitudesEnviadasIds.value.filterNot { coincidenIds(it, usuarioId) }.toSet()
        _solicitudesEntregadasIds.value = _solicitudesEntregadasIds.value.filterNot { coincidenIds(it, usuarioId) }.toSet()
        _solicitudes.value = _solicitudes.value.filterNot { coincidenIds(it.remitenteId, usuarioId) }
        guardarEnPrefs()
    }

    @Volatile var onAmigoEliminado: ((String) -> Unit)? = null

    fun eliminarAmigo(usuarioId: String) {
        _amigosIds.value = _amigosIds.value.filterNot { coincidenIds(it, usuarioId) }.toSet()
        _solicitudesEnviadasIds.value = _solicitudesEnviadasIds.value.filterNot { coincidenIds(it, usuarioId) }.toSet()
        _solicitudesEntregadasIds.value = _solicitudesEntregadasIds.value.filterNot { coincidenIds(it, usuarioId) }.toSet()
        guardarEnPrefs()
        onAmigoEliminado?.invoke(usuarioId)
    }

    fun agregarSolicitud(solicitud: SolicitudAmistad) {
        if (bloqueado(solicitud.remitenteId) || esAmigo(solicitud.remitenteId)) return
        val lista = _solicitudes.value.filterNot { coincidenIds(it.remitenteId, solicitud.remitenteId) }.toMutableList()
        lista.add(0, solicitud)
        _solicitudes.value = lista
        guardarEnPrefs()
    }

    fun rechazarSolicitud(remitenteId: String) {
        val lista = _solicitudes.value.filterNot { coincidenIds(it.remitenteId, remitenteId) }
        _solicitudes.value = lista
        guardarEnPrefs()
    }

    /** Borra de este dispositivo todo vínculo, solicitud o aviso asociado al usuario bloqueado. */
    @Synchronized
    fun purgarDatosDeUsuario(esMismoUsuario: (String) -> Boolean): Int {
        var purgados = 0
        fun coincide(id: String?) = !id.isNullOrBlank() && esMismoUsuario(id)
        val amigos = _amigosIds.value.filterNot(::coincide)
        val solicitudes = _solicitudes.value.filterNot { coincide(it.remitenteId) }
        val enviadas = _solicitudesEnviadasIds.value.filterNot(::coincide)
        val entregadas = _solicitudesEntregadasIds.value.filterNot(::coincide)
        purgados += _amigosIds.value.size - amigos.size
        purgados += _solicitudes.value.size - solicitudes.size
        purgados += _solicitudesEnviadasIds.value.size - enviadas.size
        purgados += _solicitudesEntregadasIds.value.size - entregadas.size
        _amigosIds.value = amigos.toSet()
        _solicitudes.value = solicitudes
        _solicitudesEnviadasIds.value = enviadas.toSet()
        _solicitudesEntregadasIds.value = entregadas.toSet()
        prefs?.let { p ->
            val claves = p.all.keys.filter {
                it == "amigos_ids" || it == "solicitudes_enviadas_ids" ||
                    it == "solicitudes_entregadas_ids" || it == "solicitudes_json"
            }
            if (claves.isNotEmpty()) guardarEnPrefs()
        }
        return purgados
    }
}
