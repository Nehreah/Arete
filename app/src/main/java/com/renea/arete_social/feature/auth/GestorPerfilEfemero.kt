package com.renea.arete_social.feature.auth

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.domain.model.PublicacionPerfil
import com.renea.arete_social.domain.model.TipoPublicacionPerfil
import com.renea.arete_social.domain.model.VIGENCIA_BITACORA_MS
import com.renea.arete_social.domain.repository.AlmacenFotosBitacora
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
    private const val KEY_DEDUPLICADA = "bitacora_duplicados_exactos_migrados"
    private const val KEY_BAJAS = "bitacora_bajas_por_id"

    private var prefs: SharedPreferences? = null
    private var almacenFotos: AlmacenFotosBitacora? = null
    private var usuarioActualId: String? = null
    private var abrirPreferencias: (Context, String) -> SharedPreferences = { contexto, nombre ->
        contexto.getSharedPreferences(nombre, Context.MODE_PRIVATE)
    }
    private val _publicaciones = MutableStateFlow<List<PublicacionPerfil>>(emptyList())
    val publicaciones: StateFlow<List<PublicacionPerfil>> = _publicaciones.asStateFlow()

    @Synchronized
    internal fun configurarPreferencias(abrir: (Context, String) -> SharedPreferences) {
        if (abrirPreferencias == abrir) return
        limpiar()
        abrirPreferencias = abrir
    }

    @Synchronized
    fun inicializar(context: Context, usuarioId: String, fotos: AlmacenFotosBitacora) {
        if (prefs != null && usuarioActualId == usuarioId) return
        limpiar()
        if (usuarioId.isBlank() || usuarioId == "invitado") return
        val destino = preferencias(context, usuarioId)
        val migrar = !destino.getBoolean(KEY_MIGRADA, false)
        val previas = leerPublicaciones(destino)
        val deduplicar = !destino.getBoolean(KEY_DEDUPLICADA, false)
        val migradas = leerPublicacionesPropiasPersistidas(context, usuarioId).map { publicacion ->
            if (publicacion.tipo != TipoPublicacionPerfil.FOTO_MATRIX) return@map publicacion
            val ruta = fotos.guardarFotoBitacora(usuarioId, publicacion.contenido) ?: return@map publicacion
            publicacion.copy(contenido = ruta)
        }
        val publicaciones = if (deduplicar) sinDuplicadosHistoricos(migradas) else migradas
        val idsVigentes = publicaciones.mapTo(mutableSetOf()) { it.id }
        val retiradas = (previas + migradas).filter { it.usuarioId == usuarioId && it.id !in idsVigentes }
        if ((migrar || deduplicar || publicaciones != previas) &&
            !guardarEnPrefs(destino, publicaciones, marcarMigrada = migrar, marcarDeduplicada = deduplicar, bajas = retiradas)
        ) return
        prefs = destino
        almacenFotos = fotos
        usuarioActualId = usuarioId
        _publicaciones.value = publicaciones
        limpiarFotos(usuarioId, publicaciones)
    }

    @Synchronized
    fun limpiar() {
        _publicaciones.value = emptyList()
        prefs = null
        almacenFotos = null
        usuarioActualId = null
    }

    private fun preferencias(context: Context, usuarioId: String): SharedPreferences =
        abrirPreferencias(context.applicationContext, "${PREFS_NAME}_$usuarioId")

    @Synchronized
    internal fun leerPublicacionesPropiasPersistidas(context: Context, usuarioId: String): List<PublicacionPerfil> {
        val propias = preferencias(context, usuarioId)
        val almacenes = if (propias.getBoolean(KEY_MIGRADA, false)) listOf(propias)
        else listOf(propias, preferencias(context, "invitado"))
        return almacenes.flatMap(::leerPublicaciones)
            .filter { it.usuarioId == usuarioId && it.estaVigenteSemanal() }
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

                lista.add(pub)
            }
        }

        return lista
    }

    private data class HuellaLegada(
        val tipo: TipoPublicacionPerfil,
        val contenido: String,
        val timestamp: Long
    )

    /** Sin identificador de operación antiguo, solo unificamos coincidencias exactas de la misma cuenta. */
    private fun sinDuplicadosHistoricos(publicaciones: List<PublicacionPerfil>): List<PublicacionPerfil> {
        val unicas = linkedMapOf<HuellaLegada, PublicacionPerfil>()
        for (publicacion in publicaciones) {
            val clave = HuellaLegada(publicacion.tipo, publicacion.contenido, publicacion.timestamp)
            val anterior = unicas[clave]
            unicas[clave] = if (anterior == null) publicacion else {
                val usuarios = anterior.usuariosLike + publicacion.usuariosLike
                anterior.copy(usuariosLike = usuarios, likes = maxOf(anterior.likes, publicacion.likes, usuarios.size))
            }
        }
        return unicas.values.toList()
    }

    @Synchronized
    fun agregarPublicacionTexto(
        usuarioId: String, autorNombre: String, texto: String, id: String = java.util.UUID.randomUUID().toString()
    ): PublicacionPerfil? {
        if (usuarioId != usuarioActualId || texto.isBlank() || id.isBlank()) return null
        _publicaciones.value.firstOrNull { it.id == id }?.let {
            return it.takeIf { it.tipo == TipoPublicacionPerfil.TEXTO_RETRO && it.estaVigenteSemanal() }
        }
        if (bajasVigentes().has(id)) return null
        val nueva = PublicacionPerfil(
            id = id,
            usuarioId = usuarioId,
            autorNombre = autorNombre,
            tipo = TipoPublicacionPerfil.TEXTO_RETRO,
            contenido = texto.trim(),
            timestamp = System.currentTimeMillis()
        )
        return agregar(nueva)
    }

    @Synchronized
    fun agregarPublicacionFoto(
        usuarioId: String, autorNombre: String, fotoBase64OUrl: String, id: String = java.util.UUID.randomUUID().toString()
    ): PublicacionPerfil? {
        if (usuarioId != usuarioActualId || fotoBase64OUrl.isBlank() || id.isBlank()) return null
        _publicaciones.value.firstOrNull { it.id == id }?.let {
            return it.takeIf { it.tipo == TipoPublicacionPerfil.FOTO_MATRIX && it.estaVigenteSemanal() }
        }
        if (bajasVigentes().has(id)) return null
        val ruta = almacenFotos?.guardarFotoBitacora(usuarioId, fotoBase64OUrl) ?: return null
        val nueva = PublicacionPerfil(
            id = id,
            usuarioId = usuarioId,
            autorNombre = autorNombre,
            tipo = TipoPublicacionPerfil.FOTO_MATRIX,
            contenido = ruta,
            timestamp = System.currentTimeMillis()
        )
        return agregar(nueva).also { if (it == null) limpiarFotos(usuarioId, _publicaciones.value) }
    }

    @Synchronized
    fun editarPublicacion(id: String, autorId: String, tipo: TipoPublicacionPerfil, contenido: String): Boolean {
        if (autorId != usuarioActualId || contenido.isBlank()) return false
        val actual = _publicaciones.value.firstOrNull {
            it.id == id && it.usuarioId == autorId && it.tipo == tipo && it.estaVigenteSemanal()
        } ?: return false
        val nuevo = when (tipo) {
            TipoPublicacionPerfil.TEXTO_RETRO -> contenido.trim()
            TipoPublicacionPerfil.FOTO_MATRIX -> almacenFotos?.guardarFotoBitacora(autorId, contenido) ?: return false
        }
        return actualizarPublicaciones(_publicaciones.value.map { if (it.id == id) actual.copy(contenido = nuevo) else it })
            .also { if (!it && tipo == TipoPublicacionPerfil.FOTO_MATRIX) limpiarFotos(autorId, _publicaciones.value) }
    }

    @Synchronized
    fun depurarVencidas(cuenta: String): Boolean =
        cuenta == usuarioActualId && actualizarPublicaciones(_publicaciones.value.filter { it.estaVigenteSemanal() })

    @Synchronized
    internal fun publicacionesDeCuentaActiva(cuenta: String): List<PublicacionPerfil>? =
        _publicaciones.value.takeIf { cuenta == usuarioActualId }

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
        val cuenta = usuarioActualId ?: return false
        if (_publicaciones.value == lista) return true
        val anteriores = _publicaciones.value
        val ids = lista.mapTo(mutableSetOf()) { it.id }
        val bajas = anteriores.filterNot { it.id in ids }
        if (!guardarEnPrefs(sp, lista, bajas = bajas)) return false
        _publicaciones.value = lista
        val fotos = rutasFotos(lista)
        if (fotos != rutasFotos(anteriores)) almacenFotos?.limpiarFotosBitacora(cuenta, fotos)
        return true
    }

    private fun limpiarFotos(cuenta: String, publicaciones: List<PublicacionPerfil>) {
        almacenFotos?.limpiarFotosBitacora(cuenta, rutasFotos(publicaciones))
    }

    private fun rutasFotos(publicaciones: List<PublicacionPerfil>): List<String> =
        publicaciones.filter { it.tipo == TipoPublicacionPerfil.FOTO_MATRIX }.map { it.contenido }

    private fun bajasVigentes(sp: SharedPreferences? = prefs): JSONObject {
        val limite = System.currentTimeMillis() - VIGENCIA_BITACORA_MS
        val bajas = runCatching { JSONObject(sp?.getString(KEY_BAJAS, "{}") ?: "{}") }.getOrElse { JSONObject() }
        bajas.keys().asSequence().filter { bajas.optLong(it) <= limite }.toList().forEach(bajas::remove)
        return bajas
    }

    private fun guardarEnPrefs(
        sp: SharedPreferences,
        lista: List<PublicacionPerfil>,
        marcarMigrada: Boolean = false,
        marcarDeduplicada: Boolean = false,
        bajas: List<PublicacionPerfil> = emptyList()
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
            val bajasPrevias = sp.getString(KEY_BAJAS, null)
            val ahora = System.currentTimeMillis()
            val idsRetirados = bajasVigentes(sp)
            bajas.forEach { idsRetirados.put(it.id, ahora) }
            val edit = sp.edit().putString(KEY_PUBLICACIONES, jsonArray.toString())
                .putString(KEY_BAJAS, idsRetirados.toString())
            if (marcarMigrada) edit.putBoolean(KEY_MIGRADA, true)
            if (marcarDeduplicada) edit.putBoolean(KEY_DEDUPLICADA, true)
            val persistido = edit.commit()
            if (!persistido) {
                // commit también modifica la copia en memoria cuando falla la escritura.
                val restaurar = sp.edit().putString(KEY_PUBLICACIONES, previo)
                    .putString(KEY_BAJAS, bajasPrevias)
                if (marcarMigrada) restaurar.remove(KEY_MIGRADA)
                if (marcarDeduplicada) restaurar.remove(KEY_DEDUPLICADA)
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
