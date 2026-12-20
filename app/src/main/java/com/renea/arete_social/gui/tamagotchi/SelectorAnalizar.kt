package com.renea.arete_social.gui.tamagotchi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Estado del selector «¿Cómo quieres analizar?» que se abre al pulsar ANALIZAR. Sin lógica de juego:
 *  - [elegirDesinfectar] llama a la versión automática (`vm.clean`) y nada más.
 *  - [elegirDesfragmentar] abre Ahorcado de Michi; no consume nada (eso lo decide el puente al terminar).
 *  - [cancelar] cierra el selector sin consumir recursos ni iniciar espera.
 * El selector se cierra ANTES de ejecutar la elección: un doble toque no repite la acción.
 */
class SelectorAnalizar(
    private val desinfectar: () -> Unit,
    private val desfragmentar: () -> Unit
) {
    var abierto by mutableStateOf(false)
        private set

    fun abrir() {
        abierto = true
    }

    fun cancelar() {
        abierto = false
    }

    fun elegirDesinfectar() {
        if (!abierto) return
        abierto = false
        desinfectar()
    }

    fun elegirDesfragmentar() {
        if (!abierto) return
        abierto = false
        desfragmentar()
    }
}
