package com.renea.arete_social.feature.ahorcado.campaign

import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance

/**
 * Los 25 niveles (5 mundos × 5), en el orden en que se desbloquean. Cada nivel apunta a una entrada
 * por id: NO cambies un id sin una razón de peso, porque la campaña de quien ya jugó apuntaría a otro
 * texto. Los errores y el tiempo salen de [AhorcadoBalance]; las pruebas vigilan que la dificultad
 * crezca dentro de cada mundo y que ningún nivel sea imposible.
 *
 * Dentro de cada mundo los textos van de menos a más letras; el último es el jefe.
 */
object CatalogoCampana {
    private val ENTRADAS: List<List<String>> = listOf(
        // Mundo 1 · Gatito (P1): dedo, flor, arroz, mango, puerta
        listOf("p1_051", "p1_039", "p1_015", "p1_018", "p1_032"),
        // Mundo 2 · Callejero (P2): piñata, montaña, melodía, lagartija, relámpago
        listOf("p2_051", "p2_036", "p2_023", "p2_006", "p2_026"),
        // Mundo 3 · Refranero (F2): de «Sana, sana…» a «Árbol que nace torcido…»
        listOf("f2_021", "f2_059", "f2_034", "f2_010", "f2_030"),
        // Mundo 4 · Biblioteca (F3): de «Cultivo una rosa blanca» a la primera línea del Quijote
        listOf("f3_045", "f3_052", "f3_043", "f3_029", "f3_001"),
        // Mundo 5 · Cultura pop (C1, C1, C2, C2, C3): de lo más famoso a lo de fans, de menos a más letras.
        // Goku, Los Simpson, Sasuke Uchiha, El Señor de los Anillos, Neon Genesis Evangelion
        listOf("c1_007", "c1_022", "c2_007", "c2_021", "c3_001")
    )

    val niveles: List<NivelSpec> = ENTRADAS.flatMapIndexed { m, ids ->
        ids.mapIndexed { i, entradaId ->
            val mundo = m + 1
            val numero = i + 1
            NivelSpec(
                id = NivelSpec.idDe(mundo, numero),
                mundo = mundo,
                numero = numero,
                entradaId = entradaId,
                maxErrores = AhorcadoBalance.erroresCampana(mundo, numero),
                tiempoMs = AhorcadoBalance.tiempoCampanaMs(mundo, numero)
            )
        }
    }

    private val posicion: Map<String, Int> = niveles.withIndex().associate { (i, n) -> n.id to i }

    fun nivel(id: String?): NivelSpec? = id?.let { posicion[it] }?.let { niveles[it] }

    fun delMundo(mundo: Int): List<NivelSpec> = niveles.filter { it.mundo == mundo }

    /** El nivel que se desbloquea al superar [n] (el primero del mundo siguiente tras un jefe). */
    fun siguiente(n: NivelSpec): NivelSpec? {
        val i = posicion[n.id] ?: return null
        return niveles.getOrNull(i + 1)
    }

    /** El nivel que hay que superar antes que [n]; null para el primero de la campaña. */
    fun anterior(n: NivelSpec): NivelSpec? {
        val i = posicion[n.id] ?: return null
        return niveles.getOrNull(i - 1)
    }
}
