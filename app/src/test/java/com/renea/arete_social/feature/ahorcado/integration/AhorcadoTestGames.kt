package com.renea.arete_social.feature.ahorcado.integration

import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport
import com.renea.arete_social.feature.ahorcado.content.Entrada
import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.aplicar
import com.renea.arete_social.feature.ahorcado.core.resultado
import com.renea.arete_social.feature.ahorcado.core.terminarPorTiempo

/** Partidas reales (núcleo del Ahorcado) para alimentar al puente con resultados verificables. */
object AhorcadoTestGames {
    val gato: Entrada = ContenidoTestSupport.entrada(id = "p1_001", texto = "gato")
    val pato: Entrada = ContenidoTestSupport.entrada(id = "p1_003", texto = "pato")
    val papa: Entrada = ContenidoTestSupport.entrada(id = "p1_002", texto = "papa")

    fun letras(s: String): List<Jugada> = s.map { Jugada.Letra(it) }

    fun terminada(
        entrada: Entrada,
        jugadas: List<Jugada>,
        reglas: Reglas = AhorcadoBalance.reglasLibre(),
        porTiempo: Boolean = false,
        estrellas: Int = 0
    ): ResultadoAhorcado.Terminada {
        var e = Estado.nuevo(entrada.texto)
        for (j in jugadas) e = aplicar(e, reglas, j)
        if (porTiempo) e = terminarPorTiempo(e)
        return ResultadoAhorcado.Terminada(entrada, reglas, jugadas, e.resultado(), estrellas)
    }

    /** GATO resuelto letra a letra: 4 turnos, 0 errores. */
    fun victoria(estrellas: Int = 0) = terminada(gato, letras("GATO"), estrellas = estrellas)

    /** Seis letras que no están en GATO: sin intentos. */
    fun perdida() = terminada(gato, letras("BCDEFH"))

    /** Una letra y se acaba el tiempo. */
    fun sinTiempo() = terminada(gato, letras("G"), porTiempo = true)

    /** Palabra completa a la primera: resuelta en 1 turno (menos del mínimo). */
    fun corta() = terminada(gato, listOf(Jugada.Completa("gato")))
}
