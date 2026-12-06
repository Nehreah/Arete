package com.renea.arete_social.feature.ahorcado.integration

import com.renea.arete_social.feature.tamagotchi.model.ResultadoCuidado
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Estado de la sesión del Ahorcado abierta desde JUGAR (la UI solo lo dibuja). */
sealed interface AhorcadoSesionUi {
    /** Menú previo a la partida. Aquí «cancelar» no consume nada ni crea ninguna sesión. */
    data object Inactiva : AhorcadoSesionUi

    data object Abriendo : AhorcadoSesionUi

    /**
     * Partida en curso. [sesionId] es null en práctica (sin recompensa y sin tocar a Michi).
     * [partida] cambia en cada partida nueva para reiniciar la pantalla de juego.
     */
    data class Jugando(val sesionId: String?, val partida: Int) : AhorcadoSesionUi

    /** Partida terminada y resultado pendiente de guardarse en Michi. */
    data class Cerrando(val sesionId: String, val partida: Int) : AhorcadoSesionUi

    /** Resultado final. [cierre] es null en práctica. */
    data class Terminada(val cierre: CierreAhorcado?, val partida: Int) : AhorcadoSesionUi

    data class NoDisponible(val motivo: ResultadoCuidado) : AhorcadoSesionUi

    /** No se pudo abrir (o cargar el contenido). Se informa y se puede volver: NO se ejecuta Automático. */
    data class ErrorCarga(val causa: Throwable) : AhorcadoSesionUi
}

/**
 * Máquina de estados de una partida del Ahorcado. Sin Android: se prueba en JVM.
 * Garantías (las comprueban los tests):
 *  - Abrir no consume nada; volver/cancelar antes de jugar tampoco.
 *  - Doble toque: una acción repetida mientras ya está en curso se ignora.
 *  - Un resultado se envía al puente una sola vez por partida, y un cierre fallido se puede reintentar.
 *  - Si el jugador se va mientras se abría la sesión, esa sesión se descarta (sin recompensa).
 *  - Retomar una partida guardada NO abre otra sesión: sigue con la que ya tenía (o en práctica).
 */
class AhorcadoSessionCoordinator(
    private val bridge: AhorcadoPlayBridge,
    private val scope: CoroutineScope
) {
    private val _estado = MutableStateFlow<AhorcadoSesionUi>(AhorcadoSesionUi.Inactiva)
    val estado: StateFlow<AhorcadoSesionUi> = _estado.asStateFlow()

    private var partida = 0

    /** Sube cada vez que el jugador abandona/vuelve: invalida aperturas que estaban en vuelo. */
    private var generacion = 0

    /** Resultado pendiente de cerrarse (para reintentar si el guardado falló). */
    private var pendiente: Pair<String, ResultadoAhorcado.Terminada>? = null

    private fun puedeEmpezar(): Boolean = when (_estado.value) {
        AhorcadoSesionUi.Inactiva, is AhorcadoSesionUi.Terminada,
        is AhorcadoSesionUi.NoDisponible, is AhorcadoSesionUi.ErrorCarga -> true
        AhorcadoSesionUi.Abriendo, is AhorcadoSesionUi.Jugando, is AhorcadoSesionUi.Cerrando -> false
    }

    /** Empieza una partida que cuenta para Michi. Primero abre la sesión; si Michi no puede jugar, no empieza. */
    fun jugarConMichi() {
        if (!puedeEmpezar()) return
        val miGeneracion = ++generacion
        _estado.value = AhorcadoSesionUi.Abriendo
        scope.launch {
            val apertura = bridge.abrir()
            if (miGeneracion != generacion) {
                // El jugador se fue mientras se abría: la sesión queda descartada y no se muestra nada.
                if (apertura is AperturaAhorcado.Lista) bridge.cerrar(apertura.sesionId, ResultadoAhorcado.Abandonada)
                return@launch
            }
            _estado.value = when (apertura) {
                is AperturaAhorcado.Lista -> AhorcadoSesionUi.Jugando(apertura.sesionId, ++partida)
                is AperturaAhorcado.NoDisponible -> AhorcadoSesionUi.NoDisponible(apertura.motivo)
                is AperturaAhorcado.Error -> AhorcadoSesionUi.ErrorCarga(apertura.causa)
            }
        }
    }

    /** Partida de práctica: sin recompensa, sin coste y sin tocar a Michi. Funciona aunque ella no pueda jugar. */
    fun jugarPractica() {
        if (!puedeEmpezar()) return
        generacion++
        _estado.value = AhorcadoSesionUi.Jugando(sesionId = null, partida = ++partida)
    }

    /**
     * Retoma una partida guardada con su sesión original ([sesionId] null = práctica).
     * No abre ninguna sesión nueva: si la de Michi ya caducó, al cerrar simplemente no contará.
     */
    fun retomar(sesionId: String?) {
        if (!puedeEmpezar()) return
        generacion++
        _estado.value = AhorcadoSesionUi.Jugando(sesionId, ++partida)
    }

    /** Descarta una partida guardada que ya no se va a retomar: cierra su sesión (si tenía) sin recompensa. */
    fun descartarGuardada(sesionId: String?) {
        if (sesionId == null) return
        scope.launch { bridge.cerrar(sesionId, ResultadoAhorcado.Abandonada) }
    }

    /** La UI no pudo preparar el juego (p. ej. el contenido no cargó). Informa y deja volver. */
    fun errorDeCarga(causa: Throwable) {
        if (!puedeEmpezar()) return
        generacion++
        _estado.value = AhorcadoSesionUi.ErrorCarga(causa)
    }

    /** La partida llegó a su fin. Se envía al puente UNA vez; repeticiones del evento se ignoran. */
    fun partidaTerminada(resultado: ResultadoAhorcado.Terminada) {
        val actual = _estado.value as? AhorcadoSesionUi.Jugando ?: return
        val id = actual.sesionId
        if (id == null) {
            _estado.value = AhorcadoSesionUi.Terminada(cierre = null, partida = actual.partida)
            return
        }
        _estado.value = AhorcadoSesionUi.Cerrando(id, actual.partida)
        pendiente = id to resultado
        cerrar(id, resultado, actual.partida)
    }

    /** El guardado falló (Terminada con CierreAhorcado.Error): reintenta con el mismo resultado. */
    fun reintentarCierre() {
        val actual = _estado.value as? AhorcadoSesionUi.Terminada ?: return
        if (actual.cierre !is CierreAhorcado.Error) return
        val (id, resultado) = pendiente ?: return
        _estado.value = AhorcadoSesionUi.Cerrando(id, actual.partida)
        cerrar(id, resultado, actual.partida)
    }

    private fun cerrar(id: String, resultado: ResultadoAhorcado, numPartida: Int) {
        scope.launch {
            val cierre = bridge.cerrar(id, resultado)
            if (cierre !is CierreAhorcado.Error) pendiente = null
            // Solo se publica si seguimos esperando ESTE cierre (el jugador pudo haberse ido).
            val actual = _estado.value
            if (actual is AhorcadoSesionUi.Cerrando && actual.sesionId == id && actual.partida == numPartida) {
                _estado.value = AhorcadoSesionUi.Terminada(cierre, numPartida)
            }
        }
    }

    /** El jugador sale a mitad de partida: la sesión se cierra SIN recompensa ni coste. */
    fun abandonar() {
        generacion++
        val actual = _estado.value
        if (actual is AhorcadoSesionUi.Jugando) {
            _estado.value = AhorcadoSesionUi.Inactiva
            actual.sesionId?.let { id -> scope.launch { bridge.cerrar(id, ResultadoAhorcado.Abandonada) } }
        } else {
            volverAlMenu()
        }
    }

    /** Vuelve al menú (o cierra). No toca a Michi: lo ya cerrado no se reabre y lo no abierto no se abre. */
    fun volver() {
        if (_estado.value is AhorcadoSesionUi.Jugando) abandonar() else volverAlMenu()
    }

    private fun volverAlMenu() {
        generacion++ // invalida una apertura en vuelo (si llega, se descarta)
        // Cerrando: el resultado ya está en camino hacia el puente y se queda como está.
        if (_estado.value !is AhorcadoSesionUi.Cerrando) _estado.value = AhorcadoSesionUi.Inactiva
    }

    /**
     * «Jugar otra vez»: la partida actual (si la hay) se abandona sin recompensa y se empieza otra.
     * Con Michi se vuelve a comprobar si puede jugar; si no puede (p. ej. en espera tras recibir la
     * recompensa) se muestra el motivo y se ofrece la práctica.
     */
    fun reiniciar(conMichi: Boolean) {
        val actual = _estado.value
        if (actual is AhorcadoSesionUi.Cerrando || actual is AhorcadoSesionUi.Abriendo) return
        if (actual is AhorcadoSesionUi.Jugando) {
            generacion++
            _estado.value = AhorcadoSesionUi.Inactiva
            actual.sesionId?.let { id -> scope.launch { bridge.cerrar(id, ResultadoAhorcado.Abandonada) } }
        }
        if (conMichi) jugarConMichi() else jugarPractica()
    }
}
