package com.renea.arete_social.feature.ahorcado.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.renea.arete_social.feature.ahorcado.campaign.NivelSpec
import com.renea.arete_social.feature.ahorcado.content.Dificultad
import com.renea.arete_social.feature.ahorcado.content.Entrada
import com.renea.arete_social.feature.ahorcado.core.Cronometro
import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.Reloj
import com.renea.arete_social.feature.ahorcado.core.Resultado
import com.renea.arete_social.feature.ahorcado.core.aplicar
import com.renea.arete_social.feature.ahorcado.core.estrellas as estrellasDelNucleo
import com.renea.arete_social.feature.ahorcado.core.resultado
import com.renea.arete_social.feature.ahorcado.core.terminarPorTiempo
import com.renea.arete_social.feature.ahorcado.core.valida
import com.renea.arete_social.feature.ahorcado.data.PartidaGuardada

/** Fase de la pantalla de partida (UI). Las reglas viven en el núcleo (`core`). */
enum class FasePartida { Jugando, Pausada, Terminada }

/**
 * Orquesta UNA partida individual (libre o de un nivel de campaña): aplica jugadas con el núcleo, lleva el tiempo con un [Cronometro]
 * inyectable, se pausa y puede convertirse en [PartidaGuardada] (y volver a construirse con
 * [restaurar]). No dibuja nada ni sabe de Michi: quien la aloja decide qué hacer con el resultado.
 *
 * En campaña ([nivel] != null) las reglas son las del nivel y al terminar [estrellasGanadas] dice cuántas
 * estrellas se ganaron; el progreso y la recompensa los decide quien aloja la partida, no este controlador.
 *
 * El tiempo lo mueve quien aloja llamando a [tick] (varias veces por segundo). Pausa y segundo plano:
 * la pantalla llama [pausar]; reanudar es una acción explícita del jugador ([reanudar]).
 */
class AhorcadoPlayController private constructor(
    val entrada: Entrada,
    val dificultad: Dificultad,
    val semilla: Long,
    val reglas: Reglas,
    /** Sesión de Michi a la que pertenece, o null si es práctica. */
    val sesionId: String?,
    /** Nivel de campaña que se está jugando, o null en partida libre. */
    val nivel: NivelSpec?,
    reloj: Reloj,
    jugadasIniciales: List<Jugada>,
    estadoInicial: Estado,
    faseInicial: FasePartida,
    transcurridoInicialMs: Long
) {
    private val cronometro = Cronometro(reloj, reglas.tiempoTotalMs).also { it.restaurar(transcurridoInicialMs) }
    private val historial = ArrayList<Jugada>(jugadasIniciales)

    var estado: Estado by mutableStateOf(estadoInicial)
        private set

    var fase: FasePartida by mutableStateOf(faseInicial)
        private set

    /** Tiempo que queda. Solo cambia en [tick], [pausar] y al terminar (no por frame). */
    var restanteMs: Long by mutableLongStateOf(cronometro.restanteMs())
        private set

    /** Aviso de la última jugada o del fin (para la región «en vivo» del lector de pantalla). */
    var aviso: String by mutableStateOf("")
        private set

    /**
     * Se llama tras cada jugada aceptada, al pausar y al terminar: quien aloja guarda la partida.
     * Es una propiedad (no un parámetro) para poder enlazarla cuando la pantalla ya existe.
     */
    var onCambio: (AhorcadoPlayController) -> Unit = {}

    val jugadas: List<Jugada> get() = historial.toList()
    val resultado: Resultado get() = estado.resultado()
    val terminada: Boolean get() = fase == FasePartida.Terminada

    /** Letra pulsada en el teclado. false si no se aceptó (repetida, en pausa o terminada): no gasta turno. */
    fun letra(c: Char): Boolean = intentar(Jugada.Letra(c))

    /** Intento de palabra completa (acierte o falle gasta turno). false si no se aceptó. */
    fun completa(texto: String): Boolean = intentar(Jugada.Completa(texto))

    private fun intentar(j: Jugada): Boolean {
        if (fase != FasePartida.Jugando) return false
        tick() // el tiempo pudo vencer entre dos ticks: nada se juega fuera de tiempo
        if (fase != FasePartida.Jugando || !valida(estado, j)) return false
        val antes = estado
        val despues = aplicar(antes, reglas, j)
        historial += j
        estado = despues
        aviso = avisoJugada(antes, despues, j, reglas.maxErrores)
        if (despues.fin != null) terminar() else restanteMs = cronometro.restanteMs()
        onCambio(this)
        return true
    }

    /** Un latido del reloj. Si el tiempo total venció, la partida termina como no resuelta. */
    fun tick() {
        if (fase != FasePartida.Jugando) return
        restanteMs = cronometro.restanteMs()
        if (cronometro.vencido()) {
            estado = terminarPorTiempo(estado)
            aviso = "Se acabó el tiempo."
            terminar()
            onCambio(this)
        }
    }

    /** Pausa (botón, atrás o segundo plano). No reanuda sola. Si ya venció el tiempo, termina. */
    fun pausar() {
        if (fase != FasePartida.Jugando) return
        tick()
        if (fase != FasePartida.Jugando) return
        cronometro.pausar()
        fase = FasePartida.Pausada
        restanteMs = cronometro.restanteMs()
        onCambio(this)
    }

    fun reanudar() {
        if (fase != FasePartida.Pausada) return
        cronometro.iniciar()
        fase = FasePartida.Jugando
    }

    private fun terminar() {
        cronometro.pausar()
        restanteMs = cronometro.restanteMs()
        fase = FasePartida.Terminada
    }

    /**
     * Estrellas de la partida terminada: 1 a 3 si es un nivel de campaña y se completó; 0 en partida
     * libre (sin XP extra), mientras se juega o si no se resolvió. Usa el tiempo que quedó al terminar.
     */
    fun estrellasGanadas(): Int {
        if (nivel == null || fase != FasePartida.Terminada) return 0
        return estrellasDelNucleo(estado, reglas.maxErrores, restanteMs, reglas.tiempoTotalMs)
    }

    /** Tiempo ya consumido (recortado al total). */
    fun transcurridoMs(): Long = cronometro.transcurridoMs().coerceAtMost(reglas.tiempoTotalMs)

    /** Lo mínimo para reconstruir esta partida más tarde. */
    fun aGuardada(): PartidaGuardada = PartidaGuardada(
        semilla = semilla,
        entradaId = entrada.id,
        dificultad = dificultad,
        maxErrores = reglas.maxErrores,
        tiempoTotalMs = reglas.tiempoTotalMs,
        sesionId = sesionId,
        transcurridoMs = transcurridoMs(),
        jugadas = jugadas,
        nivelId = nivel?.id
    )

    companion object {
        /**
         * Partida nueva: el reloj corre desde ya. En campaña se pasa el [nivel] (con sus reglas y su
         * entrada); la [dificultad] solo importa en partida libre.
         */
        fun nueva(
            entrada: Entrada,
            dificultad: Dificultad,
            semilla: Long,
            reglas: Reglas,
            sesionId: String?,
            reloj: Reloj,
            nivel: NivelSpec? = null
        ): AhorcadoPlayController {
            val c = AhorcadoPlayController(
                entrada, dificultad, semilla, reglas, sesionId, nivel, reloj,
                jugadasIniciales = emptyList(),
                estadoInicial = Estado.nuevo(entrada.texto),
                faseInicial = FasePartida.Jugando,
                transcurridoInicialMs = 0L
            )
            c.cronometro.iniciar()
            return c
        }

        /**
         * Reconstruye una partida guardada re-aplicando sus jugadas con `aplicar()`. Devuelve null si
         * no corresponde a [entrada], si alguna jugada no es válida (repetida, posterior al final,
         * TiempoAgotado) o si las reglas guardadas son imposibles: una partida dañada se descarta.
         * Queda en pausa (el jugador decide cuándo seguir), salvo que ya hubiera terminado.
         *
         * Campaña: la guardada y [nivel] deben coincidir (mismo nivel, misma entrada y las mismas reglas
         * que hoy tiene el catálogo); si el nivel se reajustó en una actualización, se descarta en vez de
         * mezclar reglas viejas con estrellas nuevas. Una guardada libre no se restaura como campaña ni al revés.
         */
        fun restaurar(g: PartidaGuardada, entrada: Entrada, reloj: Reloj, nivel: NivelSpec? = null): AhorcadoPlayController? {
            if (g.entradaId != entrada.id) return null
            if (g.nivelId != nivel?.id) return null
            if (nivel != null &&
                (nivel.entradaId != entrada.id || g.maxErrores != nivel.maxErrores || g.tiempoTotalMs != nivel.tiempoMs)
            ) return null
            val reglas = runCatching { Reglas(maxErrores = g.maxErrores, tiempoTotalMs = g.tiempoTotalMs) }
                .getOrNull() ?: return null
            var e = Estado.nuevo(entrada.texto)
            for (j in g.jugadas) {
                if (j is Jugada.TiempoAgotado || !valida(e, j)) return null
                e = aplicar(e, reglas, j)
            }
            val transcurrido = g.transcurridoMs.coerceIn(0L, reglas.tiempoTotalMs)
            var fase = if (e.fin != null) FasePartida.Terminada else FasePartida.Pausada
            if (e.fin == null && transcurrido >= reglas.tiempoTotalMs) {
                e = terminarPorTiempo(e)
                fase = FasePartida.Terminada
            }
            return AhorcadoPlayController(
                entrada, g.dificultad, g.semilla, reglas, g.sesionId, nivel, reloj,
                jugadasIniciales = g.jugadas,
                estadoInicial = e,
                faseInicial = fase,
                transcurridoInicialMs = transcurrido
            )
        }
    }
}
