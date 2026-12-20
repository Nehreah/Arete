package com.renea.arete_social.data.local.perfil

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.domain.model.PerfilIntereses
import com.renea.arete_social.domain.repository.InteresesDePerfil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Gestor persistente en SharedPreferences para almacenar y recuperar los gustos e intereses del usuario.
 * Sincroniza en tiempo real los intereses y emite cambios a través de [intereses].
 */
object GestorInteresesUsuario : InteresesDePerfil {

    private const val PREFS_NAME = "antired_intereses_prefs"
    private const val KEY_INTERESES = "perfil_intereses_data"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var prefs: SharedPreferences? = null
    @Volatile private var usuarioActual: String? = null

    private val _intereses = MutableStateFlow(PerfilIntereses())
    override val intereses: StateFlow<PerfilIntereses> = _intereses.asStateFlow()

    fun inicializar(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            cargar()
        }
    }

    internal fun establecerUsuario(usuarioId: String?) {
        val limpio = usuarioId?.trim()?.takeIf { it.isNotEmpty() }
        if (usuarioActual == limpio) return
        usuarioActual = limpio
        cargar()
    }

    internal fun limpiarSesion() {
        usuarioActual = null
        _intereses.value = PerfilIntereses()
    }

    private fun claveActiva(): String =
        usuarioActual?.let { "${KEY_INTERESES}_$it" } ?: KEY_INTERESES

    private fun cargar() {
        val raw = prefs?.getString(claveActiva(), null)
        if (!raw.isNullOrBlank()) {
            val guardado = runCatching { json.decodeFromString<PerfilIntereses>(raw) }.getOrNull()
            _intereses.value = guardado ?: PerfilIntereses()
        } else {
            _intereses.value = PerfilIntereses()
        }
    }

    override fun alternarCategoria(categoriaId: String) {
        val actuales = _intereses.value.categoriasSeleccionadas.toMutableSet()
        if (actuales.contains(categoriaId)) {
            actuales.remove(categoriaId)
        } else {
            actuales.add(categoriaId)
        }
        actualizar(_intereses.value.copy(categoriasSeleccionadas = actuales))
    }

    override fun alternarSubcategoria(subcategoriaId: String) {
        val actuales = _intereses.value.subcategoriasSeleccionadas.toMutableSet()
        if (actuales.contains(subcategoriaId)) {
            actuales.remove(subcategoriaId)
        } else {
            actuales.add(subcategoriaId)
        }
        actualizar(_intereses.value.copy(subcategoriasSeleccionadas = actuales))
    }

    override fun agregarGustoPersonalizado(gusto: String) {
        if (gusto.isBlank()) return
        val lista = _intereses.value.gustosPersonalizados.toMutableList()
        if (!lista.contains(gusto.trim())) {
            lista.add(gusto.trim())
            actualizar(_intereses.value.copy(gustosPersonalizados = lista))
        }
    }

    override fun eliminarGustoPersonalizado(gusto: String) {
        val lista = _intereses.value.gustosPersonalizados.toMutableList()
        if (lista.remove(gusto.trim())) {
            actualizar(_intereses.value.copy(gustosPersonalizados = lista))
        }
    }

    private fun actualizar(nuevoPerfil: PerfilIntereses) {
        _intereses.value = nuevoPerfil
        runCatching {
            val raw = json.encodeToString(nuevoPerfil)
            prefs?.edit()?.putString(claveActiva(), raw)?.apply()
        }
    }
}
