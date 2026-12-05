package com.renea.arete_social.gui.mapa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.ZoneId
import kotlin.random.Random

class TemporadaDiciembreTest {

    @Test
    fun `solo diciembre activa la capa decorativa`() {
        for (mes in Month.entries) {
            val fecha = LocalDate.of(2026, mes, 15)
            if (mes == Month.DECEMBER) {
                assertTrue("Diciembre debe estar activo", ResolutorTemporadaDiciembre.estaActiva(fecha))
            } else {
                assertFalse("$mes debe estar desactivado", ResolutorTemporadaDiciembre.estaActiva(fecha))
            }
        }
    }

    @Test
    fun `limites de inicio y fin de diciembre con Clock`() {
        val zone = ZoneId.of("UTC")
        val finNoviembre = Clock.fixed(LocalDateTime.of(2026, 11, 30, 23, 59, 59).atZone(zone).toInstant(), zone)
        val inicioDiciembre = Clock.fixed(LocalDateTime.of(2026, 12, 1, 0, 0, 0).atZone(zone).toInstant(), zone)
        val finDiciembre = Clock.fixed(LocalDateTime.of(2026, 12, 31, 23, 59, 59).atZone(zone).toInstant(), zone)
        val inicioEnero = Clock.fixed(LocalDateTime.of(2027, 1, 1, 0, 0, 0).atZone(zone).toInstant(), zone)

        assertFalse(ResolutorTemporadaDiciembre.estaActiva(finNoviembre))
        assertTrue(ResolutorTemporadaDiciembre.estaActiva(inicioDiciembre))
        assertTrue(ResolutorTemporadaDiciembre.estaActiva(finDiciembre))
        assertFalse(ResolutorTemporadaDiciembre.estaActiva(inicioEnero))
    }

    @Test
    fun `duracionHastaProximoCambio calcula limites exactos`() {
        assertEquals(
            Duration.ofSeconds(1),
            ResolutorTemporadaDiciembre.duracionHastaProximoCambio(LocalDateTime.of(2026, 11, 30, 23, 59, 59))
        )
        assertEquals(
            Duration.ofSeconds(1),
            ResolutorTemporadaDiciembre.duracionHastaProximoCambio(LocalDateTime.of(2026, 12, 31, 23, 59, 59))
        )
        assertEquals(
            Duration.ofDays(31),
            ResolutorTemporadaDiciembre.duracionHastaProximoCambio(LocalDateTime.of(2026, 12, 1, 0, 0, 0))
        )
        assertEquals(
            Duration.ofDays(334),
            ResolutorTemporadaDiciembre.duracionHastaProximoCambio(LocalDateTime.of(2026, 1, 1, 0, 0, 0))
        )
    }

    @Test
    fun `simulacion lanza cohetes ocasionales, estalla en chispas y luego se limpia`() {
        val sim = SimulacionDecoracionDiciembre(Random(42))
        assertEquals(SimulacionDecoracionDiciembre.CANTIDAD_PARTICULAS, sim.copos.size)
        assertTrue(sim.cohetes.isEmpty())
        assertTrue(sim.chispas.isEmpty())

        // dt <= 0 no altera la simulación
        sim.avanzar(0f)
        sim.avanzar(-1f)
        assertEquals(0f, sim.tiempoAcumulado)

        // Avanzar hasta superar el retraso inicial (en pasos cortos <= 0.1s)
        repeat(20) { sim.avanzar(0.1f) }
        assertTrue("Debe lanzarse al menos un cohete tras el retraso inicial", sim.cohetes.isNotEmpty() || sim.chispas.isNotEmpty())

        // Avanzar 1 segundo adicional para asegurar estallido en chispas
        repeat(10) { sim.avanzar(0.1f) }
        assertTrue("El cohete debe estallar generando chispas", sim.chispas.isNotEmpty())

        // Avanzar suficiente para extinguir chispas actuales (siempre puede haber segunda salva cercana, avanzamos hasta ver calma o verificar ciclo)
        var vioChispasExtinguidas = false
        repeat(80) {
            sim.avanzar(0.1f)
            if (sim.chispas.isEmpty() && sim.cohetes.isEmpty()) {
                vioChispasExtinguidas = true
            }
        }
        assertTrue("Las chispas deben extinguirse tras completar su vida útil", vioChispasExtinguidas)
    }

    @Test
    fun `copos reciclan su posicion vertical al salir por abajo`() {
        val sim = SimulacionDecoracionDiciembre(Random(7))
        // Avanzar 120 segundos para garantizar múltiples ciclos completos de caída
        repeat(1200) { sim.avanzar(0.1f) }
        assertTrue(sim.copos.all { it.y in -0.04f..1.04f })
    }
}
