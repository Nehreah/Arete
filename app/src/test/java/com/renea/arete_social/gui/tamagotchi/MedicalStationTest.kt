package com.renea.arete_social.gui.tamagotchi

import com.renea.arete_social.feature.tamagotchi.model.*
import com.renea.arete_social.feature.tamagotchi.logic.*
import org.junit.Assert.*
import org.junit.Test

class MedicalStationTest {
    private val now = 1800000000000L
    private val cat = PetEntity("a", "Michi", stage = PetStage.ADULTO, health = 30,
        isSick = true, medicinas = 1, happiness = 80, birthMillis = now - 60L * 86400000, lastTickMillis = now)

    @Test fun medicineIsConsumedOnlyByValidCare() {
        val result = cat.curar(now)
        assertTrue(result.resultado.exito)
        assertEquals(80, result.pet.health)
        assertEquals(0, result.pet.medicinas)
        assertFalse(result.pet.isSick)
        assertEquals(65, result.pet.happiness)
        assertFalse(result.pet.curar(now).resultado.exito)
        assertEquals(ResultadoCuidado.SIN_MEDICINA, cat.copy(medicinas = 0).curar(now).resultado)
        assertEquals(ResultadoCuidado.NO_ESTA_ENFERMA, cat.copy(isSick = false).curar(now).resultado)
        assertEquals(ResultadoCuidado.DORMIDA, cat.copy(isSleeping = true).curar(now).resultado)
        assertEquals(ResultadoCuidado.FUERA_DE_LINEA, cat.copy(isCorrupted = true).curar(now).resultado)
        assertEquals(ResultadoCuidado.HUEVO, cat.copy(stage = PetStage.HUEVO).curar(now).resultado)
    }

    @Test fun scanTimeline() {
        val timeline = HabitatInteractionTimeline.forProp("medical_station")!!
        assertEquals(6400L, timeline.durationMs)
        assertEquals(9, timeline.frames.count { it == 3 })
        assertEquals(listOf(0, 1), timeline.frames.take(2))
        assertEquals(listOf(6, 7), timeline.frames.takeLast(2))
        for (frame in 0..7) {
            assertEquals(frame in 2..5, MedicalScan.active(frame))
            assertTrue(MedicalScan.platformWeight(frame) in 0f..1f)
        }
        assertEquals(0f, MedicalScan.platformWeight(0), 0f)
        assertEquals(0f, MedicalScan.platformWeight(7), 0f)
        assertEquals(0f, MedicalScan.beamPosition(-1f), 0f)
        assertEquals(1f, MedicalScan.beamPosition(2f), 0f)
    }
}
