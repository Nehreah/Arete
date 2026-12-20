package com.renea.arete_social.feature.ahorcado.campaign

import com.renea.arete_social.feature.ahorcado.content.Bolsa
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance

/**
 * Los mundos de la campaña. Cada uno juega con sus bolsas de contenido. El mundo de cultura pop mezcla
 * las tres bolsas de cultura general, de las más conocidas a las más de nicho, nivel a nivel.
 */
enum class Mundo(val numero: Int, val titulo: String, val bolsas: List<Bolsa>) {
    GATITO(1, "Gatito", listOf(Bolsa.P1)),
    CALLEJERO(2, "Callejero", listOf(Bolsa.P2)),
    REFRANERO(3, "Refranero", listOf(Bolsa.F2)),
    BIBLIOTECA(4, "Biblioteca", listOf(Bolsa.F3)),
    CULTURA_POP(5, "Cultura pop", listOf(Bolsa.C1, Bolsa.C2, Bolsa.C3));

    companion object {
        fun de(numero: Int): Mundo = entries.first { it.numero == numero }
    }
}

/**
 * Un nivel de la campaña. Apunta a UNA entrada concreta por su id (no se elige al azar), así el
 * progreso es estable entre versiones. El [id] del nivel (`m2n3` = mundo 2, nivel 3) es lo que se
 * guarda en el progreso y en la partida a medias.
 */
data class NivelSpec(
    val id: String,
    val mundo: Int,
    val numero: Int,
    val entradaId: String,
    val maxErrores: Int,
    val tiempoMs: Long
) {
    init {
        require(mundo in 1..AhorcadoBalance.MUNDOS_CAMPANA) { "mundo fuera de rango: $mundo" }
        require(numero in 1..AhorcadoBalance.NIVELES_POR_MUNDO) { "número de nivel fuera de rango: $numero" }
        require(id == idDe(mundo, numero)) { "el id $id no corresponde al nivel $mundo-$numero" }
        require(maxErrores > 0) { "maxErrores debe ser positivo" }
        require(tiempoMs > 0) { "tiempoMs debe ser positivo" }
    }

    /** El último nivel de cada mundo. */
    val esJefe: Boolean get() = numero == AhorcadoBalance.NIVELES_POR_MUNDO

    val infoMundo: Mundo get() = Mundo.de(mundo)

    /** Reglas de la partida de este nivel (el núcleo no sabe nada de campaña). */
    fun reglas(): Reglas = Reglas(maxErrores = maxErrores, tiempoTotalMs = tiempoMs)

    companion object {
        /** Formato del id; el progreso y la partida guardada lo validan antes de fiarse de él. */
        val ID_VALIDO = Regex("m[1-${AhorcadoBalance.MUNDOS_CAMPANA}]n[1-${AhorcadoBalance.NIVELES_POR_MUNDO}]")

        fun idDe(mundo: Int, numero: Int): String = "m${mundo}n$numero"
    }
}
