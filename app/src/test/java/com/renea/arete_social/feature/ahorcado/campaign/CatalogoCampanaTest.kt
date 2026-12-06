package com.renea.arete_social.feature.ahorcado.campaign

import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.contenidoReal
import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Fin
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.aplicar
import com.renea.arete_social.feature.ahorcado.core.estrellas
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El catálogo real de 20 niveles: estructura, contenido, balance y que ninguno sea imposible. */
class CatalogoCampanaTest {
    private val contenido by lazy { contenidoReal() }
    private val niveles = CatalogoCampana.niveles

    private fun textoDe(n: NivelSpec) = checkNotNull(contenido.entrada(n.entradaId)) { "sin entrada ${n.entradaId}" }.texto

    private fun letrasDe(n: NivelSpec) = soloLetras(normalizarTexto(textoDe(n)))

    @Test fun `hay 25 niveles repartidos en 5 mundos de 5`() {
        assertEquals(25, niveles.size)
        for (m in 1..5) assertEquals("mundo $m", 5, CatalogoCampana.delMundo(m).size)
        assertEquals(List(5) { it + 1 }, CatalogoCampana.delMundo(3).map { it.numero })
    }

    @Test fun `los ids son m1n1 a m5n5 en orden y sin repetir`() {
        val esperados = (1..5).flatMap { m -> (1..5).map { n -> "m${m}n$n" } }
        assertEquals(esperados, niveles.map { it.id })
        assertTrue(niveles.all { NivelSpec.ID_VALIDO.matches(it.id) })
    }

    @Test fun `solo el quinto nivel de cada mundo es jefe`() {
        assertEquals(listOf(5, 10, 15, 20, 25), niveles.withIndex().filter { it.value.esJefe }.map { it.index + 1 })
    }

    @Test fun `cada nivel apunta a una entrada real de la bolsa de su mundo`() {
        for (n in niveles) {
            val e = contenido.entrada(n.entradaId)
            assertNotNull("${n.id} apunta a ${n.entradaId}, que no existe", e)
            assertTrue("${n.id}: ${e!!.bolsa} no es de ${Mundo.de(n.mundo).bolsas}", e.bolsa in Mundo.de(n.mundo).bolsas)
        }
    }

    @Test fun `los mundos usan las bolsas del plan`() {
        assertEquals(
            listOf("P1", "P2", "F2", "F3", "C1,C2,C3"),
            Mundo.entries.map { m -> m.bolsas.joinToString(",") { it.name } }
        )
        assertEquals(listOf("Gatito", "Callejero", "Refranero", "Biblioteca", "Cultura pop"), Mundo.entries.map { it.titulo })
    }

    @Test fun `el mundo de cultura pop sube de lo mas conocido a lo de fans`() {
        val bolsas = CatalogoCampana.delMundo(5).map { contenido.entrada(it.entradaId)!!.bolsa }
        assertEquals(listOf("C1", "C1", "C2", "C2", "C3"), bolsas.map { it.name })
        assertEquals(bolsas.sortedBy { it.ordinal }, bolsas) // la fama nunca vuelve a subir
        assertEquals(listOf("Goku", "Los Simpson", "Sasuke Uchiha", "El Señor de los Anillos", "Neon Genesis Evangelion"), CatalogoCampana.delMundo(5).map { textoDe(it) })
    }

    @Test fun `ninguna entrada ni texto se repite entre niveles`() {
        assertEquals(25, niveles.map { it.entradaId }.toSet().size)
        assertEquals(25, niveles.map { letrasDe(it) }.toSet().size)
    }

    @Test fun `errores y tiempo base siguen la tabla del plan`() {
        val errores = mapOf(1 to (6 to 5), 2 to (6 to 5), 3 to (5 to 4), 4 to (4 to 3), 5 to (4 to 3))
        val tiempoBaseS = mapOf(1 to 120, 2 to 100, 3 to 150, 4 to 180, 5 to 140)
        for (m in 1..5) {
            val del = CatalogoCampana.delMundo(m)
            val (normal, jefe) = errores.getValue(m)
            assertEquals("errores niveles 1 a 4 del mundo $m", List(4) { normal }, del.take(4).map { it.maxErrores })
            assertEquals("errores del jefe del mundo $m", jefe, del.last().maxErrores)
            assertEquals("tiempo del primer nivel del mundo $m", tiempoBaseS.getValue(m) * 1_000L, del.first().tiempoMs)
        }
    }

    @Test fun `dentro de cada mundo el tiempo baja de nivel en nivel`() {
        for (m in 1..5) {
            val tiempos = CatalogoCampana.delMundo(m).map { it.tiempoMs }
            assertEquals("mundo $m", tiempos.sortedDescending(), tiempos)
            assertEquals("mundo $m", tiempos.size, tiempos.toSet().size) // baja de verdad en cada paso
            assertTrue("mundo $m", tiempos.zipWithNext().all { (a, b) -> a - b == AhorcadoBalance.BAJADA_TIEMPO_S * 1_000L })
        }
    }

    @Test fun `dentro de cada mundo los errores no suben y el jefe es el mas exigente`() {
        for (m in 1..5) {
            val del = CatalogoCampana.delMundo(m)
            val errores = del.map { it.maxErrores }
            assertEquals("mundo $m", errores.sortedDescending(), errores)
            assertTrue("mundo $m", del.last().maxErrores < del[3].maxErrores)
        }
    }

    @Test fun `entre mundos la dificultad no baja de golpe en errores`() {
        val jefes = niveles.filter { it.esJefe }.map { it.maxErrores }
        assertEquals(jefes.sortedDescending(), jefes)
    }

    @Test fun `dentro de cada mundo el texto no se acorta y el jefe es de los mas largos`() {
        for (m in 1..5) {
            val largos = CatalogoCampana.delMundo(m).map { letrasDe(it).length }
            assertEquals("mundo $m", largos.sortedBy { it }, largos)
            assertEquals("mundo $m", largos.max(), largos.last())
        }
    }

    @Test fun `ningun nivel es imposible porque cabe en su tiempo a una velocidad razonable`() {
        for (n in niveles) {
            val distintas = letrasDe(n).toSet().size
            val necesario = distintas * AhorcadoBalance.MS_POR_JUGADA_RAZONABLE
            assertTrue("${n.id}: $distintas letras distintas necesitan $necesario ms y hay ${n.tiempoMs}", necesario <= n.tiempoMs)
        }
    }

    @Test fun `el nivel mas corto del catalogo sigue dando tiempo de pensar`() {
        assertTrue(niveles.minOf { it.tiempoMs } >= 60_000L)
    }

    @Test fun `todo nivel se resuelve sin errores y da 3 estrellas si se juega perfecto`() {
        for (n in niveles) {
            var e = Estado.nuevo(textoDe(n))
            for (c in letrasDe(n).toSet()) e = aplicar(e, n.reglas(), Jugada.Letra(c))
            assertEquals(n.id, Fin.RESUELTO, e.fin)
            assertEquals(n.id, 0, e.errores)
            assertEquals(n.id, 3, estrellas(e, n.maxErrores, restanteMs = n.tiempoMs, totalMs = n.tiempoMs))
        }
    }

    @Test fun `todo nivel tiene letras de sobra para contar como jugar con Michi`() {
        // El esfuerzo mínimo de la recompensa es de MIN_TURNOS letras: ningún texto puede tener menos letras distintas.
        for (n in niveles) {
            assertTrue(n.id, letrasDe(n).toSet().size >= AhorcadoBalance.MIN_TURNOS_RECOMPENSA)
            assertEquals(n.id, AhorcadoBalance.MIN_TURNOS_RECOMPENSA, AhorcadoBalance.minimoTurnos(textoDe(n)))
        }
    }

    @Test fun `las reglas del nivel son las que entiende el nucleo`() {
        for (n in niveles) {
            assertEquals(n.maxErrores, n.reglas().maxErrores)
            assertEquals(n.tiempoMs, n.reglas().tiempoTotalMs)
        }
    }

    @Test fun `siguiente y anterior recorren el catalogo y cruzan de mundo tras el jefe`() {
        assertNull(CatalogoCampana.anterior(niveles.first()))
        assertNull(CatalogoCampana.siguiente(niveles.last()))
        for (i in 0 until niveles.size - 1) {
            assertEquals(niveles[i + 1], CatalogoCampana.siguiente(niveles[i]))
            assertEquals(niveles[i], CatalogoCampana.anterior(niveles[i + 1]))
        }
        val jefe1 = CatalogoCampana.nivel("m1n5")!!
        assertEquals("m2n1", CatalogoCampana.siguiente(jefe1)!!.id)
    }

    @Test fun `buscar un nivel por id`() {
        assertEquals("m3n2", CatalogoCampana.nivel("m3n2")!!.id)
        assertEquals("m5n1", CatalogoCampana.nivel("m5n1")!!.id)
        assertNull(CatalogoCampana.nivel("m6n1"))
        assertNull(CatalogoCampana.nivel(null))
        assertNull(CatalogoCampana.nivel(""))
    }

    @Test fun `NivelSpec rechaza datos imposibles`() {
        fun falla(f: () -> Unit) = runCatching(f).isFailure
        assertTrue(falla { NivelSpec("m1n1", 0, 1, "p1_001", 6, 1_000) })
        assertTrue(falla { NivelSpec("m1n6", 1, 6, "p1_001", 6, 1_000) })
        assertTrue(falla { NivelSpec("m2n1", 1, 1, "p1_001", 6, 1_000) }) // id que no corresponde
        assertTrue(falla { NivelSpec("m1n1", 1, 1, "p1_001", 0, 1_000) })
        assertTrue(falla { NivelSpec("m1n1", 1, 1, "p1_001", 6, 0) })
    }

    @Test fun `el balance rechaza niveles fuera de la campana`() {
        assertTrue(runCatching { AhorcadoBalance.erroresCampana(6, 1) }.isFailure)
        assertTrue(runCatching { AhorcadoBalance.tiempoCampanaMs(1, 6) }.isFailure)
    }

    @Test fun `las etiquetas dicen mundo y nivel o jefe`() {
        assertEquals("Mundo 2 · Callejero · Nivel 3", CatalogoCampana.nivel("m2n3")!!.etiqueta())
        assertEquals("Mundo 4 · Biblioteca · Jefe", CatalogoCampana.nivel("m4n5")!!.etiqueta())
    }
}
