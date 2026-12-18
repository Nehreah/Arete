package com.renea.arete_social.feature.auth

import com.renea.arete_social.domain.model.PublicacionPerfil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Mantiene al día la copia de Bitácora que el perfil comparte con otros dispositivos. */
internal class SincronizacionPerfilBitacora(
    private val scope: CoroutineScope,
    private val cuentaActual: () -> String?,
    private val publicacionesVigentes: Flow<List<PublicacionPerfil>>,
    private val leerPublicaciones: (String) -> List<PublicacionPerfil>?,
    private val depurarVencidas: (String) -> Boolean,
    private val actualizarCopia: (String, List<PublicacionPerfil>) -> Boolean,
    private val anunciarPerfil: () -> Unit
) {
    private var cuentaObservada: String? = null
    private var observacion: Job? = null

    fun iniciar(cuenta: String) {
        if (cuentaObservada == cuenta && observacion?.isActive == true) return
        detener()
        val iniciales = leerPublicaciones(cuenta) ?: return
        cuentaObservada = cuenta
        actualizarCopia(cuenta, iniciales)
        observacion = scope.launch {
            publicacionesVigentes.collect {
                if (cuentaActual() != cuenta || !depurarVencidas(cuenta)) return@collect
                val actuales = leerPublicaciones(cuenta) ?: return@collect
                if (actualizarCopia(cuenta, actuales)) anunciarPerfil()
            }
        }
    }

    fun detener() {
        observacion?.cancel()
        observacion = null
        cuentaObservada = null
    }
}
