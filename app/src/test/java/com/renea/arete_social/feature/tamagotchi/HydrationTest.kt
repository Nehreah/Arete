package com.renea.arete_social.feature.tamagotchi

import com.renea.arete_social.feature.tamagotchi.logic.applyTick
import com.renea.arete_social.feature.tamagotchi.logic.beber
import com.renea.arete_social.feature.tamagotchi.model.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class HydrationTest {
    private val now = 1_800_000_000_000L
    private fun cat() = PetEntity("a", "Michi", stage = PetStage.ADULTO,
        birthMillis = now - 2 * 86_400_000L, lastTickMillis = now,
        hydration = 40, hygiene = 73, experiencia = 12, chispas = 3, medicinas = 1)

    @Test fun drinkingIsIndependentAndBounded() {
        val p = cat()
        val result = p.beber(now)
        assertEquals(ResultadoCuidado.OK, result.resultado)
        assertEquals(85, result.pet.hydration)
        assertEquals(p.hygiene, result.pet.hygiene)
        assertEquals(p.experiencia, result.pet.experiencia)
        assertEquals(p.chispas, result.pet.chispas)
        assertEquals(p.medicinas, result.pet.medicinas)
        assertEquals(100, result.pet.beber(now).pet.hydration)
        assertEquals(ResultadoCuidado.NO_TIENE_SED, p.copy(hydration = 90).beber(now).resultado)
    }

    @Test fun unavailablePetsCannotDrink() {
        val p = cat()
        assertEquals(ResultadoCuidado.HUEVO, p.copy(stage = PetStage.HUEVO).beber(now).resultado)
        assertEquals(ResultadoCuidado.DORMIDA, p.copy(isSleeping = true).beber(now).resultado)
        assertEquals(ResultadoCuidado.FUERA_DE_LINEA, p.copy(isCorrupted = true).beber(now).resultado)
        assertEquals(ResultadoCuidado.NO_DISPONIBLE, p.copy(petType = PetType.PERRO).beber(now).resultado)
    }

    @Test fun gradualDecayDoesNotAffectOtherSpecies() {
        val p = cat()
        assertEquals(38, p.applyTick(now + 3_600_000).hydration)
        assertEquals(40, p.copy(petType = PetType.PERRO).applyTick(now + 3_600_000).hydration)
        assertEquals(40, p.copy(isSleeping = true, energy = 50).applyTick(now + 3_600_000).hydration)
        assertEquals(0, p.copy(hydration = 1).applyTick(now + 3_600_000).hydration)
        assertEquals(0f, p.copy(resto = PetResto(hydration = -.8f)).beber(now).pet.resto.hydration, 0f)
    }

    @Test fun oldJsonDefaultsAndNewJsonRoundTrip() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val legacy = json.decodeFromString<PetEntity>("""{"ownerId":"a","name":"Michi","hygiene":73,"schemaVersion":7}""")
        assertEquals(100, legacy.hydration)
        assertEquals(73, legacy.hygiene)
        assertEquals(7, legacy.schemaVersion)
        val p = cat().copy(resto = PetResto(hydration = -.6f))
        assertEquals(p, json.decodeFromString<PetEntity>(json.encodeToString(PetEntity.serializer(), p)))
    }
}
