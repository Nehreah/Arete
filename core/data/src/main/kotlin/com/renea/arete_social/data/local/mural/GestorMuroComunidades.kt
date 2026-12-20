package com.renea.arete_social.data.local.mural

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.domain.model.ArchivoComunidad
import com.renea.arete_social.domain.model.PublicacionMuro
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Gestor singleton para la persistencia local de publicaciones del muro de comunidades.
 * Almacena de forma permanente los mensajes, imágenes y likes de cada comunidad en SharedPreferences.
 */
object GestorMuroComunidades {

    private const val PREFS_NAME = "antired_muro_comunidades_prefs"
    private const val KEY_PUBLICACIONES_PREFIX = "muro_comunidad_"
    private const val KEY_LIKERS_PREFIX = "likers_pub_"
    private const val MAX_LIKERS_POR_POST = 500

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var prefs: SharedPreferences? = null
    private var contextoArchivos: Context? = null
    private var abrirPreferencias: (Context, String) -> SharedPreferences = { contexto, nombre ->
        contexto.getSharedPreferences(nombre, Context.MODE_PRIVATE)
    }
    @Volatile
    private var esUsuarioBloqueado: (String) -> Boolean = { false }

    private fun bloqueado(id: String?): Boolean =
        !id.isNullOrBlank() && runCatching { esUsuarioBloqueado(id) }.getOrDefault(false)

    /** Inyecta el predicado de bloqueo; los datos ya guardados de bloqueados dejan de mostrarse. */
    @Synchronized
    fun configurarBloqueo(predicado: (String) -> Boolean) {
        esUsuarioBloqueado = predicado
    }

    @Synchronized
    fun configurarPreferencias(abrir: (Context, String) -> SharedPreferences) {
        if (abrirPreferencias == abrir) return
        prefs = null
        abrirPreferencias = abrir
    }

    @Synchronized
    fun inicializar(context: Context) {
        if (prefs == null) {
            prefs = abrirPreferencias(context.applicationContext, PREFS_NAME)
            contextoArchivos = context.applicationContext
        }
    }

    @Synchronized
    fun obtenerPublicaciones(comunidadId: String): List<PublicacionMuro> {
        val sp = prefs ?: return emptyList()
        val raw = sp.getString("$KEY_PUBLICACIONES_PREFIX$comunidadId", null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<PublicacionMuro>>(raw)
                .filterNot { bloqueado(it.autorId) }
                .map { publicacion ->
                val imagen = publicacion.imagenUri?.let {
                    com.renea.arete_social.data.local.media.AlmacenMediaPerfil.archivoImagenLocal(it)?.absolutePath
                }
                publicacion.copy(imagenUri = imagen, fotoLanLocal = imagen != null && publicacion.fotoLanLocal)
            }
        }.getOrDefault(emptyList())
    }

    fun observarCambios(comunidadId: String): Flow<Unit> =
        observarPreferencia("$KEY_PUBLICACIONES_PREFIX$comunidadId")

    fun observarCambiosArchivos(comunidadId: String): Flow<Unit> =
        observarPreferencia("$KEY_ARCHIVOS_PREFIX$comunidadId")

    private fun observarPreferencia(clave: String): Flow<Unit> = callbackFlow {
        val sp = checkNotNull(prefs)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, modificada ->
            if (modificada == clave || modificada == null) trySend(Unit)
        }
        sp.registerOnSharedPreferenceChangeListener(listener)
        trySend(Unit)
        awaitClose { sp.unregisterOnSharedPreferenceChangeListener(listener) }
    }.buffer(Channel.CONFLATED)

    @Synchronized
    fun obtenerPublicacionesParaReplica(comunidadId: String): List<PublicacionMuro> =
        obtenerBajas(comunidadId) + obtenerPublicaciones(comunidadId)

    @Synchronized
    fun obtenerPublicacionParaReplica(comunidadId: String, id: String, autorId: String): PublicacionMuro? =
        obtenerBajas(comunidadId).firstOrNull { it.id == id && it.autorId == autorId }
            ?: obtenerPublicaciones(comunidadId).firstOrNull { it.id == id }

    private fun obtenerBajas(comunidadId: String): List<PublicacionMuro> =
        prefs?.getString("bajas_muro_$comunidadId", null)?.let { raw ->
            json.decodeFromString<List<PublicacionMuro>>(raw)
        }.orEmpty().filterNot { bloqueado(it.autorId) }

    @Synchronized
    fun guardarPublicacion(
        comunidadId: String,
        publicacion: PublicacionMuro,
        confirmarEscritura: Boolean = false,
        versionEsperada: PublicacionMuro? = null
    ): Boolean {
        if (publicacion.revision < 0L || bloqueado(publicacion.autorId)) return false
        val bajas = obtenerBajas(comunidadId)
        if (bajas.any { it.id == publicacion.id && it.autorId == publicacion.autorId }) return false
        val actuales = obtenerPublicaciones(comunidadId).toMutableList()
        val index = actuales.indexOfFirst { it.id == publicacion.id }
        if (versionEsperada != null) {
            val local = actuales.getOrNull(index) ?: return false
            if (local.revision != versionEsperada.revision || local.imagenUri != versionEsperada.imagenUri) return false
        }
        if (publicacion.retirada) {
            if (publicacion.revision == 0L || publicacion.texto.isNotEmpty() ||
                publicacion.imagenUri != null || publicacion.miniaturaFirmada != null || publicacion.fotoLan != null
            ) return false
            val anterior = actuales.getOrNull(index)
            if (anterior != null && (
                    publicacion.revision <= anterior.revision || publicacion.autorId != anterior.autorId ||
                        publicacion.oficial != anterior.oficial || publicacion.tiempo != anterior.tiempo ||
                        anterior.firmaAutor != null && publicacion.firmaAutor == null
                )
            ) return false
            if (index >= 0) actuales.removeAt(index)
            guardarListaInterna(comunidadId, actuales, confirmarEscritura = true, bajas = bajas + publicacion)
            return true
        }
        if (index >= 0) {
            val local = actuales[index]
            if (publicacion.autorId != local.autorId || publicacion.revision < local.revision ||
                (local.firmaAutor != null && publicacion.firmaAutor == null)
            ) return false
            if (publicacion.revision > local.revision) {
                if (publicacion.oficial != local.oficial || publicacion.tiempo != local.tiempo) return false
                actuales[index] = publicacion.copy(likes = local.likes, likedPorMi = local.likedPorMi)
            } else {
                val fusionada = publicacion.copy(
                    likes = local.likes, likedPorMi = local.likedPorMi,
                    pendiente = local.pendiente, replicada = local.replicada
                )
                if ((local.revision > 0L || local.firmaAutor != null || local.fotoLan != null) &&
                    (fusionada.copy(imagenUri = local.imagenUri) != local || local.imagenUri != null ||
                        fusionada.imagenUri == null)
                ) return false
                if (fusionada == local) {
                    if (confirmarEscritura) confirmarEstadoActual()
                    return false
                }
                actuales[index] = fusionada
            }
        } else {
            actuales.add(0, publicacion)
        }
        guardarListaInterna(comunidadId, actuales, confirmarEscritura)
        return true
    }

    @Synchronized
    fun guardarFotoLan(comunidadId: String, esperada: PublicacionMuro, ruta: String): Boolean {
        val actuales = obtenerPublicaciones(comunidadId).toMutableList()
        val index = actuales.indexOfFirst {
            it.id == esperada.id && it.autorId == esperada.autorId && it.revision == esperada.revision &&
                it.fotoLan == esperada.fotoLan && !it.fotoLanLocal && !it.retirada
        }
        if (index == -1 || esperada.fotoLan == null) return false
        actuales[index] = actuales[index].copy(imagenUri = ruta, fotoLanLocal = true)
        guardarListaInterna(comunidadId, actuales, confirmarEscritura = true)
        return true
    }

    @Synchronized
    fun confirmarReplica(
        comunidadId: String,
        publicacionId: String,
        coincide: (PublicacionMuro) -> Boolean
    ): Boolean {
        val publicaciones = obtenerPublicaciones(comunidadId).toMutableList()
        val index = publicaciones.indexOfFirst { it.id == publicacionId && it.pendiente && coincide(it) }
        if (index >= 0) {
            publicaciones[index] = publicaciones[index].copy(pendiente = false, replicada = true)
            guardarListaInterna(comunidadId, publicaciones, confirmarEscritura = true)
        } else {
            val bajas = obtenerBajas(comunidadId).toMutableList()
            val indiceBaja = bajas.indexOfFirst { it.id == publicacionId && it.pendiente && coincide(it) }
            if (indiceBaja == -1) return false
            bajas[indiceBaja] = bajas[indiceBaja].copy(pendiente = false, replicada = true)
            guardarListaInterna(comunidadId, publicaciones, confirmarEscritura = true, bajas = bajas)
        }
        return true
    }

    @Synchronized
    fun guardarLista(comunidadId: String, publicaciones: List<PublicacionMuro>) {
        runCatching {
            val retiradas = obtenerBajas(comunidadId).mapTo(mutableSetOf()) { it.id to it.autorId }
            val visibles = publicaciones.filterNot {
                it.retirada || bloqueado(it.autorId) || (it.id to it.autorId) in retiradas
            }
            guardarListaInterna(comunidadId, visibles, confirmarEscritura = false)
        }
    }

    private fun guardarListaInterna(
        comunidadId: String,
        publicaciones: List<PublicacionMuro>,
        confirmarEscritura: Boolean,
        bajas: List<PublicacionMuro>? = null
    ) {
        val sp = prefs ?: throw java.io.IOException("Almacenamiento del muro no disponible")
        val clave = "$KEY_PUBLICACIONES_PREFIX$comunidadId"
        val claveBajas = "bajas_muro_$comunidadId"
        val limitadas = publicaciones.take(200)
        val ids = limitadas.mapTo(mutableSetOf()) { it.id }
        val rutas = limitadas.mapNotNullTo(mutableSetOf()) { it.imagenUri }
        val anteriores = obtenerPublicaciones(comunidadId)
        val fotosRetiradas = anteriores.mapNotNull { it.imagenUri }.filterNot { it in rutas }
        val editor = sp.edit()
        editor.putString(clave, json.encodeToString(limitadas))
        if (bajas != null) editor.putString(claveBajas, json.encodeToString(bajas))
        val likesRetirados = anteriores.filter { it.id !in ids }
            .map { "${KEY_LIKERS_PREFIX}${comunidadId}_${it.id}" }
            .associateWith { sp.getString(it, null) }
        likesRetirados.keys.forEach { editor.remove(it) }
        if (confirmarEscritura || fotosRetiradas.isNotEmpty()) {
            val anterior = sp.getString(clave, null)
            val bajasAnteriores = if (bajas != null) sp.getString(claveBajas, null) else null
            if (!editor.commit()) {
                val restaurar = sp.edit()
                restaurar.putString(clave, anterior)
                if (bajas != null) restaurar.putString(claveBajas, bajasAnteriores)
                likesRetirados.forEach { (claveLikes, valor) -> restaurar.putString(claveLikes, valor) }
                restaurar.apply()
                throw java.io.IOException("No se pudo guardar el muro")
            }
            fotosRetiradas.forEach { ruta ->
                com.renea.arete_social.data.local.media.AlmacenMediaPerfil.borrarFotoMural(ruta)
            }
        } else editor.apply()
    }

    @Synchronized
    fun toggleLike(comunidadId: String, publicacionId: String, miUsuarioId: String): PublicacionMuro? {
        if (bloqueado(miUsuarioId)) return null
        val actuales = obtenerPublicaciones(comunidadId).toMutableList()
        val index = actuales.indexOfFirst { it.id == publicacionId }
        if (index < 0) return null

        val actual = actuales[index]
        val yaDioLike = actual.likedPorMi
        val nuevoLikes = if (yaDioLike) (actual.likes - 1).coerceAtLeast(0) else actual.likes + 1
        val likers = obtenerLikers(comunidadId, publicacionId).toMutableList()
        if (yaDioLike) {
            likers.remove(miUsuarioId)
        } else if (miUsuarioId.isNotBlank() && !likers.contains(miUsuarioId)) {
            likers.add(miUsuarioId)
        }
        guardarLikers(comunidadId, publicacionId, likers)
        val actualizada = actual.copy(
            likes = nuevoLikes,
            likedPorMi = !yaDioLike
        )
        actuales[index] = actualizada
        guardarLista(comunidadId, actuales)
        return actualizada
    }

    /**
     * Registra el like emitido por un peer remoto de forma idempotente (máx. 1 like por usuario remoto)
     * sin alterar el estado `likedPorMi` del usuario local.
     */
    @Synchronized
    fun registrarLikeRemoto(
        comunidadId: String,
        publicacionId: String,
        usuarioRemotoId: String,
        confirmarEscritura: Boolean = false
    ): PublicacionMuro? {
        if (usuarioRemotoId.isBlank() || bloqueado(usuarioRemotoId)) return null
        val actuales = obtenerPublicaciones(comunidadId).toMutableList()
        val index = actuales.indexOfFirst { it.id == publicacionId }
        if (index < 0) {
            if (confirmarEscritura) throw java.io.IOException("Todavía no está la publicación")
            return null
        }

        val likers = obtenerLikers(comunidadId, publicacionId).toMutableList()
        if (likers.contains(usuarioRemotoId)) {
            if (confirmarEscritura) confirmarEstadoActual()
            return null // Idempotente: ya contamos el like de este usuario
        }
        likers.add(usuarioRemotoId)

        val actual = actuales[index]
        val actualizada = actual.copy(likes = actual.likes + 1)
        actuales[index] = actualizada
        if (confirmarEscritura) {
            val editor = editorParaConfirmar()
            editor.putString("${KEY_LIKERS_PREFIX}${comunidadId}_$publicacionId",
                json.encodeToString(likers.takeLast(MAX_LIKERS_POR_POST)))
            editor.putString("$KEY_PUBLICACIONES_PREFIX$comunidadId", json.encodeToString(actuales))
            confirmar(editor)
        } else {
            guardarLikers(comunidadId, publicacionId, likers)
            guardarLista(comunidadId, actuales)
        }
        return actualizada
    }

    // commit() puede fallar después de publicar el cambio en memoria. Un reintento
    // que encuentra el dato duplicado aún debe confirmar que la generación llegó al disco.
    @Synchronized
    fun confirmarEstadoActual() {
        confirmar(editorParaConfirmar())
    }

    private fun editorParaConfirmar(): SharedPreferences.Editor =
        prefs?.edit() ?: throw java.io.IOException("Almacenamiento del muro no disponible")

    private fun confirmar(editor: SharedPreferences.Editor) {
        if (!editor.commit()) throw java.io.IOException("No se pudo guardar el muro")
    }

    private fun obtenerLikers(comunidadId: String, publicacionId: String): List<String> {
        val sp = prefs ?: return emptyList()
        val raw = sp.getString("${KEY_LIKERS_PREFIX}${comunidadId}_$publicacionId", null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<String>>(raw).filterNot(::bloqueado)
        }.getOrDefault(emptyList())
    }

    private fun guardarLikers(comunidadId: String, publicacionId: String, likers: List<String>) {
        val sp = prefs ?: return
        val visibles = likers.filterNot(::bloqueado)
        val acotados = if (visibles.size > MAX_LIKERS_POR_POST) visibles.takeLast(MAX_LIKERS_POR_POST) else visibles
        runCatching {
            sp.edit()
                .putString("${KEY_LIKERS_PREFIX}${comunidadId}_$publicacionId", json.encodeToString(acotados))
                .apply()
        }
    }

    private const val KEY_ARCHIVOS_PREFIX = "archivos_comunidad_"
    private const val MAX_ARCHIVOS_COMUNIDAD = 100
    private val ID_ARCHIVO_LAN = Regex("[a-zA-Z0-9_-]{1,64}")

    @Synchronized
    fun obtenerArchivos(comunidadId: String): List<ArchivoComunidad> =
        leerInventarioArchivos(comunidadId).filterNot { bloqueado(it.descriptor?.autorIk) }

    private fun leerInventarioArchivos(comunidadId: String): List<ArchivoComunidad> {
        val sp = prefs ?: return emptyList()
        val raw = sp.getString("$KEY_ARCHIVOS_PREFIX$comunidadId", null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<ArchivoComunidad>>(raw)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun guardarArchivo(
        comunidadId: String,
        archivo: ArchivoComunidad,
        confirmarEscritura: Boolean = false
    ) {
        if (bloqueado(archivo.descriptor?.autorIk)) return
        val actuales = leerInventarioArchivos(comunidadId).toMutableList()
        val index = actuales.indexOfFirst { it.id == archivo.id }
        if (index >= 0) {
            actuales[index] = archivo
        } else {
            actuales.add(0, archivo)
        }
        val clave = "$KEY_ARCHIVOS_PREFIX$comunidadId"
        val limitados = actuales.take(MAX_ARCHIVOS_COMUNIDAD)
        val rutasVigentes = limitados.mapTo(hashSetOf()) { it.url }
        val replicasRetiradas = actuales.drop(MAX_ARCHIVOS_COMUNIDAD)
            .filter { it.url !in rutasVigentes }
            .mapNotNull { replicaGestionada(comunidadId, it) }
        if (!confirmarEscritura && replicasRetiradas.isEmpty()) {
            runCatching { prefs?.edit()?.putString(clave, json.encodeToString(limitados))?.apply() }
            return
        }
        val sp = prefs ?: throw java.io.IOException("Almacenamiento de archivos no disponible.")
        val anterior = sp.getString(clave, null)
        val editor = sp.edit().putString(clave, json.encodeToString(limitados))
        if (!editor.commit()) {
            // SharedPreferences puede publicar el cambio en memoria aunque falle la escritura.
            sp.edit().putString(clave, anterior).apply()
            throw java.io.IOException("No se pudo publicar el archivo en el inventario.")
        }
        replicasRetiradas.forEach { runCatching { it.delete() } }
    }

    private fun replicaGestionada(comunidadId: String, archivo: ArchivoComunidad): File? {
        if (archivo.comunidadId != comunidadId || !ID_ARCHIVO_LAN.matches(comunidadId) ||
            !ID_ARCHIVO_LAN.matches(archivo.id)
        ) return null
        val replica = archivo.nombreReplicaLan() ?: return null
        val nombre = File(archivo.url).name
        if (nombre != replica && nombre != replica + ArchivoComunidad.SUFIJO_CIFRADO_LOCAL) return null
        val contexto = contextoArchivos ?: return null
        return runCatching {
            val base = File(contexto.filesDir.canonicalFile, "media/comunidades")
            val ruta = File(File(base, comunidadId), nombre)
            ruta.takeIf { archivo.url == it.absolutePath && it.canonicalFile == it && it.isFile }
        }.getOrNull()
    }

    /** Borra las publicaciones, bajas, likes y archivos locales del usuario bloqueado. */
    @Synchronized
    fun purgarDatosDeUsuario(esMismoUsuario: (String) -> Boolean): Int {
        val sp = prefs ?: return 0
        var cambios = 0
        val editor = sp.edit()
        val rutasFotoBorrar = mutableListOf<String>()
        val rutasArchivoBorrar = mutableListOf<String>()
        for (clave in sp.all.keys.toList()) {
            when {
                clave.startsWith(KEY_PUBLICACIONES_PREFIX) || clave.startsWith("bajas_muro_") -> {
                    val raw = sp.getString(clave, null) ?: continue
                    val lista = runCatching { json.decodeFromString<List<PublicacionMuro>>(raw) }
                        .getOrDefault(emptyList())
                    val filtradas = lista.filterNot { esMismoUsuario(it.autorId) }
                    if (filtradas.size != lista.size) {
                        cambios += lista.size - filtradas.size
                        rutasFotoBorrar += lista.filter { esMismoUsuario(it.autorId) }
                            .mapNotNull { it.imagenUri }
                        if (filtradas.isEmpty()) editor.remove(clave)
                        else editor.putString(clave, json.encodeToString(filtradas))
                    }
                }
                clave.startsWith(KEY_LIKERS_PREFIX) -> {
                    val raw = sp.getString(clave, null) ?: continue
                    val lista = runCatching { json.decodeFromString<List<String>>(raw) }
                        .getOrDefault(emptyList())
                    val filtradas = lista.filterNot(esMismoUsuario)
                    if (filtradas.size != lista.size) {
                        cambios += lista.size - filtradas.size
                        if (filtradas.isEmpty()) editor.remove(clave)
                        else editor.putString(clave, json.encodeToString(filtradas))
                    }
                }
                clave.startsWith(KEY_ARCHIVOS_PREFIX) -> {
                    val raw = sp.getString(clave, null) ?: continue
                    val lista = runCatching { json.decodeFromString<List<ArchivoComunidad>>(raw) }
                        .getOrDefault(emptyList())
                    val filtradas = lista.filterNot { esMismoUsuario(it.descriptor?.autorIk.orEmpty()) }
                    if (filtradas.size != lista.size) {
                        cambios += lista.size - filtradas.size
                        rutasArchivoBorrar += lista.filter { esMismoUsuario(it.descriptor?.autorIk.orEmpty()) }
                            .map { it.url }
                        if (filtradas.isEmpty()) editor.remove(clave)
                        else editor.putString(clave, json.encodeToString(filtradas))
                    }
                }
            }
        }
        if (cambios > 0) editor.apply()
        rutasFotoBorrar.distinct().forEach { ruta ->
            runCatching { com.renea.arete_social.data.local.media.AlmacenMediaPerfil.borrarFotoMural(ruta) }
        }
        rutasArchivoBorrar.distinct().forEach { ruta ->
            if (ruta.startsWith("/")) runCatching { java.io.File(ruta).takeIf(java.io.File::exists)?.delete() }
        }
        return cambios
    }

    @Synchronized
    fun limpiarTodo() {
        prefs?.edit()?.clear()?.commit()
    }
}
