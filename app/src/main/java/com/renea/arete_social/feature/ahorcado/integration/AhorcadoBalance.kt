package com.renea.arete_social.feature.ahorcado.integration

import com.renea.arete_social.feature.ahorcado.content.Bolsa
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.ReglasCoop
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras
import com.renea.arete_social.feature.tamagotchi.model.RecompensaJuego

/**
 * Constantes del Ahorcado en un solo sitio (decisión PROVISIONAL, a afinar con partidas reales).
 *
 *  - COSTE: igual que «Automático» y que Miau Snake. Una partida que cuenta ejecuta exactamente
 *    `jugar()`: misma energía, hambre, espera y límite diario. El Ahorcado no abre una economía paralela.
 *  - RECOMPENSA: la base es la de Automático. El extra de XP solo existe en campaña (estrellas);
 *    en modo libre no hay XP extra.
 *  - NO CUENTAN: partidas abandonadas, no resueltas, con resultado que no se puede verificar o
 *    resueltas con menos turnos del mínimo.
 */
object AhorcadoBalance {
    /** Errores permitidos en modo libre. */
    const val ERRORES_LIBRE = 6

    /** Tiempo total del modo libre. */
    const val TIEMPO_LIBRE_MS = 120_000L

    // ── Cooperativo local (Fase 6) ──

    /** Errores permitidos por participante en cooperativo. */
    const val COOP_ERRORES_POR_JUGADOR = 4

    /** Tiempo máximo de cada turno en cooperativo. */
    const val COOP_TIEMPO_TURNO_MS = 20_000L

    /** Tiempo total de partida cooperativa según nivel de frase (fácil F1, medio F2, difícil F3). */
    const val COOP_TIEMPO_FACIL_MS = 300_000L
    const val COOP_TIEMPO_MEDIO_MS = 360_000L
    const val COOP_TIEMPO_DIFICIL_MS = 480_000L

    /** Turnos mínimos para que resolver cuente como jugar (adivinar la palabra a la primera no cuenta). */
    const val MIN_TURNOS_RECOMPENSA = 3

    /** Tope de estrellas (y por tanto de XP extra en campaña). */
    const val MAX_ESTRELLAS = 3

    // ── Campaña (Fase 4). Valores del plan v2, PROVISIONALES hasta probarlos con partidas reales ──

    /** Mundos de la campaña y niveles de cada uno (el último nivel de cada mundo es el jefe). */
    const val MUNDOS_CAMPANA = 5
    const val NIVELES_POR_MUNDO = 5

    /** Errores permitidos en los niveles 1 a 4 de cada mundo (posición 0 = mundo 1). */
    private val ERRORES_NIVEL = listOf(6, 6, 5, 4, 4)

    /** Errores permitidos en el jefe (nivel 5) de cada mundo. */
    private val ERRORES_JEFE = listOf(5, 5, 4, 3, 3)

    /** Tiempo del nivel 1 de cada mundo, en segundos. Cada nivel siguiente resta [BAJADA_TIEMPO_S]. */
    private val TIEMPO_BASE_S = listOf(120, 100, 150, 180, 140)

    /** Segundos que se restan por nivel dentro de un mundo (el tiempo baja un poco). */
    const val BAJADA_TIEMPO_S = 5

    /**
     * Velocidad que se le exige a un nivel para no ser imposible: tiempo máximo por letra distinta
     * (se asume resolver letra a letra). Las pruebas del catálogo comprueban que cada nivel cabe.
     */
    const val MS_POR_JUGADA_RAZONABLE = 4_000L

    private fun comprobarNivel(mundo: Int, numero: Int) =
        require(mundo in 1..MUNDOS_CAMPANA && numero in 1..NIVELES_POR_MUNDO) { "nivel fuera de la campaña: $mundo-$numero" }

    fun erroresCampana(mundo: Int, numero: Int): Int {
        comprobarNivel(mundo, numero)
        return if (numero == NIVELES_POR_MUNDO) ERRORES_JEFE[mundo - 1] else ERRORES_NIVEL[mundo - 1]
    }

    fun tiempoCampanaMs(mundo: Int, numero: Int): Long {
        comprobarNivel(mundo, numero)
        return (TIEMPO_BASE_S[mundo - 1] - BAJADA_TIEMPO_S * (numero - 1)) * 1_000L
    }

    fun reglasLibre(): Reglas = Reglas(maxErrores = ERRORES_LIBRE, tiempoTotalMs = TIEMPO_LIBRE_MS)

    fun reglasCoop(bolsa: Bolsa): ReglasCoop {
        val totalMs = when (bolsa) {
            Bolsa.F1 -> COOP_TIEMPO_FACIL_MS
            Bolsa.F2 -> COOP_TIEMPO_MEDIO_MS
            Bolsa.F3 -> COOP_TIEMPO_DIFICIL_MS
            else -> throw IllegalArgumentException("bolsa no permitida en cooperativo: $bolsa")
        }
        return ReglasCoop(
            erroresPorJugador = COOP_ERRORES_POR_JUGADOR,
            tiempoTurnoMs = COOP_TIEMPO_TURNO_MS,
            tiempoTotalMs = totalMs
        )
    }

    /**
     * Turnos mínimos para un texto concreto: [MIN_TURNOS_RECOMPENSA], salvo que el texto tenga
     * menos letras distintas (p. ej. «papa» solo tiene P y A): nunca se exige más de lo que
     * una partida honrada puede jugar letra a letra.
     */
    fun minimoTurnos(texto: String): Int {
        val distintas = soloLetras(normalizarTexto(texto)).toSet().size
        return MIN_TURNOS_RECOMPENSA.coerceAtMost(distintas).coerceAtLeast(1)
    }
}

/** Política pura: de un resultado verificado a lo que se le pide a Michi. Sin Android ni E/S. */
object AhorcadoRewardPolicy {
    /**
     * @param estrellas 0 en modo libre (sin XP extra); en campaña, las del nivel.
     * @param minimoTurnos por defecto el de [AhorcadoBalance]; el puente pasa el del texto jugado.
     */
    fun decidir(
        resuelto: Boolean,
        turnos: Int,
        estrellas: Int,
        minimoTurnos: Int = AhorcadoBalance.MIN_TURNOS_RECOMPENSA
    ): RecompensaJuego = when {
        !resuelto || turnos < minimoTurnos -> RecompensaJuego.Ninguna
        else -> RecompensaJuego(
            aplicarJugar = true,
            xpExtra = estrellas.coerceIn(0, AhorcadoBalance.MAX_ESTRELLAS)
        )
    }
}
