package com.renea.arete_social.feature.ahorcado.integration

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope

/**
 * Guarda el [AhorcadoSessionCoordinator] de una mascota mientras dure su pantalla, de modo que una
 * rotación o recomposición no pierda la sesión abierta ni mande el mismo resultado dos veces.
 */
class AhorcadoSesionViewModel(bridge: AhorcadoPlayBridge) : ViewModel() {
    val coordinator = AhorcadoSessionCoordinator(bridge, viewModelScope)
}

class AhorcadoSesionViewModelFactory(private val bridge: AhorcadoPlayBridge) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        @Suppress("UNCHECKED_CAST")
        return AhorcadoSesionViewModel(bridge) as T
    }
}
