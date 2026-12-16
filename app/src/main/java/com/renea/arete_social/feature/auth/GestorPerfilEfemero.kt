package com.renea.arete_social.feature.auth

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.domain.model.PublicacionPerfil
import com.renea.arete_social.domain.model.TipoPublicacionPerfil
import com.renea.arete_social.domain.model.VIGENCIA_BITACORA_MS
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import org.json.JSONArray
import org.json.JSONObject

object GestorPerfilEfemero {

    private const val PREFS_NAME = "antired_perfil_efemero_prefs"
    private const val KEY_PUBLICACIONES = "publicaciones_semanales_json"
    private const val KEY_MIGRADA = "bitacora_legada_migrada"

    private var prefs: SharedPreferences? = null
    private var usuarioActualId: String? = null
    private val _publicaciones = MutableStateFlow<List<PublicacionPerfil>>(emptyList())
    val publicaciones: StateFlow<List<PublicacionPerfil>> = _publicaciones.asStateFlow()

    @Synchronized
    fun inicializar(context: Context, usuarioId: String) {
        if (prefs != null && usuarioActualId == usuarioId) return
        limpiar()
        if (usuarioId.isBlank() || usuarioId == "invitado") return
        val destino = preferencias(context, usuarioId)
        val migrar = !destino.getBoolean(KEY_MIGRADA, false)
        val publicaciones = leerPublicacionesPropiasPersistidas(context, usuarioId)
        if (migrar && !guardarEnPrefs(destino, publicaciones, marcarMigrada = true)) return
        prefs = destino
        usuarioActualId = usuarioId
        _publicaciones.value = publicaciones
    }

    @Synchronized
    fun limpiar() {
        _publicaciones.value = emptyList()
        prefs = null
        usuarioActualId = null
    }

    private fun preferencias(context: Context, usuarioId: String): SharedPreferences =
        context.applicationContext.getSharedPreferences("${PREFS_NAME}_$usuarioId", Context.MODE_PRIVATE)

    @Synchronized
    internal fun leerPublicacionesPropiasPersistidas(context: Context, usuarioId: String): List<PublicacionPerfil> {
        val propias = preferencias(context, usuarioId)
        val almacenes = if (propias.getBoolean(KEY_MIGRADA, false)) listOf(propias)
        else listOf(propias, preferencias(context, "invitado"))
        return almacenes.flatMap(::leerPublicaciones)
            .filter { it.usuarioId == usuarioId }
            .distinctBy { it.id }
    }

    private fun leerPublicaciones(sp: SharedPreferences): List<PublicacionPerfil> {
        val rawJson = sp.getString(KEY_PUBLICACIONES, "[]") ?: "[]"
        val lista = mutableListOf<PublicacionPerfil>()
        val ahora = System.currentTimeMillis()

        runCatching {
            val jsonArray = JSONArray(rawJson)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val usuarioId = obj.optString("usuarioId")
                if (id.isBlank() || usuarioId.isBlank()) continue
                val autorNombre = obj.optString("autorNombre")
                val tipoStr = obj.optString("tipo", TipoPublicacionPerfil.TEXTO_RETRO.name)
                val tipo = runCatching { TipoPublicacionPerfil.valueOf(tipoStr) }.getOrDefault(TipoPublicacionPerfil.TEXTO_RETRO)
                val contenido = obj.optString("contenido")
                val timestamp = obj.optLong("timestamp", ahora)
                val likes = obj.optInt("likes", 0)

                val usuariosLike = mutableSetOf<String>()
                val likesArray = obj.optJSONArray("usuariosLike")
                if (likesArray != null) {
                    for (j in 0 until likesArray.length()) {
                        likesArray.optString(j).takeIf { it.isNotBlank() }?.let(usuariosLike::add)
                    }
                }

                val pub = PublicacionPerfil(
                    id = id,
                    usuarioId = usuarioId,
                    autorNombre = autorNombre,
                    tipo = tipo,
                    contenido = contenido,
                    timestamp = timestamp,
                    likes = likes,
                    usuariosLike = usuariosLike
                )

                // Solo conservar publicaciones que tengan menos de 7 días (vigencia semanal)
                if (pub.estaVigenteSemanal(ahora)) {
                    lista.add(pub)
                }
            }
        }

        return lista
    }

    @Synchronized
    fun agregarPublicacionTexto(usuarioId: String, autorNombre: String, texto: String): PublicacionPerfil? {
        if (usuarioId != usuarioActualId || texto.isBlank()) return null
        val nueva = PublicacionPerfil(
            usuarioId = usuarioId,
            autorNombre = autorNombre,
            tipo = TipoPublicacionPerfil.TEXTO_RETRO,
            contenido = texto.trim(),
            timestamp = System.currentTimeMillis()
        )
        return agregar(nueva)
    }

    @Synchronized
    fun agregarPublicacionFoto(usuarioId: String, autorNombre: String, fotoBase64OUrl: String): PublicacionPerfil? {
        if (usuarioId != usuarioActualId || fotoBase64OUrl.isBlank()) return null
        val nueva = PublicacionPerfil(
            usuarioId = usuarioId,
            autorNombre = autorNombre,
            tipo = TipoPublicacionPerfil.FOTO_MATRIX,
            contenido = fotoBase64OUrl,
            timestamp = System.currentTimeMillis()
        )
        return agregar(nueva)
    }

    private fun agregar(nueva: PublicacionPerfil): PublicacionPerfil? {
        val actualizadas = listOf(nueva) + _publicaciones.value.filter { it.estaVigenteSemanal() }
        return nueva.takeIf { actualizarPublicaciones(actualizadas) }
    }

    @Synchronized
    fun toggleLike(publicacionId: String, miUsuarioId: String): Boolean {
        if (miUsuarioId != usuarioActualId) return false
        val listaActual = _publicaciones.value
        val actualizada = listaActual.map { pub ->
            if (pub.id == publicacionId) {
                val yaDioLike = pub.usuariosLike.contains(miUsuarioId)
                val nuevosLikesSet = if (yaDioLike) {
                    pub.usuariosLike - miUsuarioId
                } else {
                    pub.usuariosLike + miUsuarioId
                }
                pub.copy(
                    likes = nuevosLikesSet.size,
                    usuariosLike = nuevosLikesSet
                )
            } else {
                pub
            }
        }
        return actualizarPublicaciones(actualizada)
    }

    @Synchronized
    fun registrarLikeRemoto(publicacionId: String, usuarioId: String) {
        val listaActual = _publicaciones.value
        val actualizada = listaActual.map { pub ->
            if (pub.id == publicacionId) {
                val nuevoSet = pub.usuariosLike + usuarioId
                pub.copy(
                    likes = nuevoSet.size,
                    usuariosLike = nuevoSet
                )
            } else {
                pub
            }
        }
        actualizarPublicaciones(actualizada)
    }

    @Synchronized
    fun eliminarPublicacion(publicacionId: String, autorId: String): Boolean {
        if (autorId != usuarioActualId) return false
        return actualizarPublicaciones(_publicaciones.value.filterNot { it.id == publicacionId })
    }

    fun obtenerPublicacionesUsuario(usuarioId: String) = _publicaciones.map { lista ->
        lista.filter { it.usuarioId == usuarioId && it.estaVigenteSemanal() }
    }

    fun obtenerFotosUsuario(usuarioId: String) = _publicaciones.map { lista ->
        lista.filter { it.usuarioId == usuarioId && it.tipo == TipoPublicacionPerfil.FOTO_MATRIX && it.estaVigenteSemanal() }
    }

    fun obtenerTextosUsuario(usuarioId: String) = _publicaciones.map { lista ->
        lista.filter { it.usuarioId == usuarioId && it.tipo == TipoPublicacionPerfil.TEXTO_RETRO && it.estaVigenteSemanal() }
    }

    private fun actualizarPublicaciones(lista: List<PublicacionPerfil>): Boolean {
        val sp = prefs ?: return false
        if (_publicaciones.value == lista) return true
        if (!guardarEnPrefs(sp, lista)) return false
        _publicaciones.value = lista
        return true
    }

    private fun guardarEnPrefs(
        sp: SharedPreferences,
        lista: List<PublicacionPerfil>,
        marcarMigrada: Boolean = false
    ): Boolean =
        runCatching {
            val jsonArray = JSONArray()
            for (pub in lista) {
                val obj = JSONObject().apply {
                    put("id", pub.id)
                    put("usuarioId", pub.usuarioId)
                    put("autorNombre", pub.autorNombre)
                    put("tipo", pub.tipo.name)
                    put("contenido", pub.contenido)
                    put("timestamp", pub.timestamp)
                    put("likes", pub.likes)
                    val likesArr = JSONArray()
                    pub.usuariosLike.forEach { likesArr.put(it) }
                    put("usuariosLike", likesArr)
                }
                jsonArray.put(obj)
            }
            val previo = sp.getString(KEY_PUBLICACIONES, null)
            val edit = sp.edit().putString(KEY_PUBLICACIONES, jsonArray.toString())
            if (marcarMigrada) edit.putBoolean(KEY_MIGRADA, true)
            val persistido = edit.commit()
            if (!persistido) {
                // commit también modifica la copia en memoria cuando falla la escritura.
                val restaurar = sp.edit().putString(KEY_PUBLICACIONES, previo)
                if (marcarMigrada) restaurar.remove(KEY_MIGRADA)
                restaurar.apply()
            }
            persistido
        }.getOrDefault(false)
}

/** Retira las publicaciones vencidas de una pantalla abierta sin esperar una nueva sincronización. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<List<PublicacionPerfil>>.soloPublicacionesVigentes(): Flow<List<PublicacionPerfil>> =
    transformLatest { publicaciones ->
        var vigentes = publicaciones.filter { it.estaVigenteSemanal() }
        emit(vigentes)
        while (vigentes.isNotEmpty()) {
            val siguiente = vigentes.minOf { it.timestamp.coerceAtMost(Long.MAX_VALUE - VIGENCIA_BITACORA_MS) } +
                VIGENCIA_BITACORA_MS
            delay((siguiente - System.currentTimeMillis()).coerceAtLeast(1L))
            vigentes = vigentes.filter { it.estaVigenteSemanal() }
            emit(vigentes)
        }
    }.distinctUntilChanged()
