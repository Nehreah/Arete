package com.renea.arete_social.feature.tamagotchi.mensajes

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.feature.tamagotchi.brain.MichiBloqueo
import java.lang.ref.WeakReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Almacena el historial persistente de avisos y mensajes que Michi le da a su dueño.
 * Solo lectura para el usuario: Michi es el único que escribe aquí.
 */
class GestorHistorialMichi(
    context: Context,
    private val ownerId: String
) {
    private val prefs: SharedPreferences = context.getSharedPreferences(
        "antired_michi_chat_$ownerId",
        Context.MODE_PRIVATE
    )
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _mensajes = MutableStateFlow<List<MensajeMichiLocal>>(emptyList())
    val mensajes: StateFlow<List<MensajeMichiLocal>> = _mensajes.asStateFlow()

    init {
        registrar(this)
        cargarMensajes()
    }

    private fun cargarMensajes() {
        if (MichiBloqueo.bloqueado(ownerId)) {
            _mensajes.value = emptyList()
            return
        }
        val raw = prefs.getString(CLAVE_MENSAJES, null)
        if (!raw.isNullOrBlank()) {
            val lista = runCatching {
                json.decodeFromString<List<MensajeMichiLocal>>(raw)
            }.getOrDefault(emptyList())
            _mensajes.value = lista.sortedByDescending { it.timestamp }
        } else {
            _mensajes.value = emptyList()
        }
    }

    @Synchronized
    fun agregarMensaje(
        emisorNombre: String,
        texto: String,
        tipo: TipoMensajeMichi = TipoMensajeMichi.GENERAL
    ) {
        if (MichiBloqueo.bloqueado(ownerId)) return
        val nuevo = MensajeMichiLocal(
            id = UUID.randomUUID().toString(),
            emisorNombre = emisorNombre,
            texto = texto.trim(),
            timestamp = System.currentTimeMillis(),
            tipo = tipo
        )
        val listaActualizada = (listOf(nuevo) + _mensajes.value).take(MAX_MENSAJES)
        _mensajes.value = listaActualizada
        runCatching {
            prefs.edit().putString(CLAVE_MENSAJES, json.encodeToString(listaActualizada)).apply()
        }
    }

    /** Borra el historial si [esMismoUsuario] coincide con esta cuenta. */
    @Synchronized
    fun purgarSiCoincide(esMismoUsuario: (String) -> Boolean): Boolean {
        if (!esMismoUsuario(ownerId)) return false
        _mensajes.value = emptyList()
        runCatching { prefs.edit().clear().apply() }
        return true
    }

    companion object {
        private const val CLAVE_MENSAJES = "historial_mensajes"
        private const val MAX_MENSAJES = 120
        private val instancias = java.util.Collections.synchronizedList(mutableListOf<WeakReference<GestorHistorialMichi>>())

        internal fun registrar(instancia: GestorHistorialMichi) {
            instancias.removeAll { it.get() == null }
            instancias.add(WeakReference(instancia))
        }

        /** Purga instancias activas y prefs `antired_michi_chat_<ownerId>` que coincidan con el bloqueo. */
        fun purgarDatosDeUsuario(context: Context, esMismoUsuario: (String) -> Boolean): Int {
            var borrados = 0
            val copia = synchronized(instancias) { instancias.toList() }
            for (ref in copia) {
                if (ref.get()?.purgarSiCoincide(esMismoUsuario) == true) borrados++
            }
            val dir = runCatching { java.io.File(context.applicationContext.applicationInfo.dataDir, "shared_prefs") }.getOrNull()
            val archivos = dir?.listFiles()?.filter { it.name.startsWith("antired_michi_chat_") && it.name.endsWith(".xml") }.orEmpty()
            for (archivo in archivos) {
                val prefName = archivo.name.removeSuffix(".xml")
                val ownerId = prefName.removePrefix("antired_michi_chat_")
                if (!esMismoUsuario(ownerId)) continue
                runCatching {
                    context.applicationContext.getSharedPreferences(prefName, Context.MODE_PRIVATE)
                        .edit().clear().apply()
                    borrados++
                }
            }
            return borrados
        }
    }
}
