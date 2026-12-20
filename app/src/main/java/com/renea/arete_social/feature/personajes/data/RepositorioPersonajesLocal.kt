package com.renea.arete_social.feature.personajes.data

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.feature.personajes.model.Recuerdo
import com.renea.arete_social.feature.personajes.model.Relacion
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Interfaz de repositorio para gestionar el estado local de relaciones y recuerdos de personajes.
 */
interface RepositorioPersonajes {
    fun obtenerRelaciones(): List<Relacion>
    fun obtenerRelacion(otroOwnerId: String): Relacion?
    fun guardarRelacion(relacion: Relacion)
    fun obtenerRecuerdos(): List<Recuerdo>
    fun guardarRecuerdo(recuerdo: Recuerdo)
}

/**
 * Persistencia local offline de relaciones y recuerdos en SharedPreferences (JSON).
 */
class RepositorioPersonajesLocal(
    context: Context? = null,
    prefsOverride: SharedPreferences? = null
) : RepositorioPersonajes {

    private val prefs: SharedPreferences? =
        prefsOverride ?: context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun bloqueado(id: String?): Boolean =
        !id.isNullOrBlank() && runCatching { esUsuarioBloqueado(id) }.getOrDefault(false)

    @Synchronized
    override fun obtenerRelaciones(): List<Relacion> {
        val p = prefs ?: return emptyList()
        val raw = p.getString(KEY_RELACIONES, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<Relacion>>(raw) }.getOrDefault(emptyList())
            .filterNot { bloqueado(it.otroOwnerId) }
    }

    override fun obtenerRelacion(otroOwnerId: String): Relacion? {
        return obtenerRelaciones().find { it.otroOwnerId == otroOwnerId }
    }

    @Synchronized
    override fun guardarRelacion(relacion: Relacion) {
        if (bloqueado(relacion.otroOwnerId)) return
        val p = prefs ?: return
        val listaActual = obtenerRelaciones().filter { it.otroOwnerId != relacion.otroOwnerId }
        val nuevaLista = listaActual + relacion
        p.edit().putString(KEY_RELACIONES, json.encodeToString(nuevaLista)).apply()
    }

    @Synchronized
    override fun obtenerRecuerdos(): List<Recuerdo> {
        val p = prefs ?: return emptyList()
        val raw = p.getString(KEY_RECUERDOS, null) ?: return emptyList()
        val lista = runCatching { json.decodeFromString<List<Recuerdo>>(raw) }.getOrDefault(emptyList())
        return lista.filterNot { bloqueado(it.conQuienId) }.sortedByDescending { it.fechaMillis }
    }

    @Synchronized
    override fun guardarRecuerdo(recuerdo: Recuerdo) {
        if (bloqueado(recuerdo.conQuienId)) return
        val p = prefs ?: return
        val listaActual = obtenerRecuerdos().filter { it.id != recuerdo.id }
        val nuevaLista = (listOf(recuerdo) + listaActual).take(MAX_RECUERDOS_GUARDADOS)
        p.edit().putString(KEY_RECUERDOS, json.encodeToString(nuevaLista)).apply()
    }

    @Synchronized
    fun purgarDatosDeUsuario(esMismoUsuario: (String) -> Boolean): Int {
        val p = prefs ?: return 0
        var borrados = 0
        val editor = p.edit()
        p.getString(KEY_RELACIONES, null)?.let { raw ->
            val relaciones = runCatching { json.decodeFromString<List<Relacion>>(raw) }.getOrNull()
            if (relaciones != null) {
                val restantes = relaciones.filterNot { esMismoUsuario(it.otroOwnerId) }
                if (restantes.size != relaciones.size) {
                    borrados += relaciones.size - restantes.size
                    editor.putString(KEY_RELACIONES, json.encodeToString(restantes))
                }
            }
        }
        p.getString(KEY_RECUERDOS, null)?.let { raw ->
            val recuerdos = runCatching { json.decodeFromString<List<Recuerdo>>(raw) }.getOrNull()
            if (recuerdos != null) {
                val restantes = recuerdos.filterNot { esMismoUsuario(it.conQuienId) }
                if (restantes.size != recuerdos.size) {
                    borrados += recuerdos.size - restantes.size
                    editor.putString(KEY_RECUERDOS, json.encodeToString(restantes))
                }
            }
        }
        if (borrados > 0) editor.apply()
        return borrados
    }

    companion object {
        const val PREFS_NAME = "antired_personajes_social_db"
        private const val KEY_RELACIONES = "relaciones_json"
        private const val KEY_RECUERDOS = "recuerdos_json"
        private const val MAX_RECUERDOS_GUARDADOS = 50

        @Volatile
        private var esUsuarioBloqueado: (String) -> Boolean = { false }

        /** Permite que todas las instancias de la app respeten la lista de bloqueados actual. */
        fun configurarBloqueo(predicado: (String) -> Boolean) {
            esUsuarioBloqueado = predicado
        }
    }
}
