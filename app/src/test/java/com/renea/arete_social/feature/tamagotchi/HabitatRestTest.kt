package com.renea.arete_social.feature.tamagotchi

import com.renea.arete_social.feature.tamagotchi.logic.applyTick
import com.renea.arete_social.feature.tamagotchi.logic.setHabitatSleep
import com.renea.arete_social.feature.tamagotchi.model.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class HabitatRestTest {
    private val now = 1_800_000_000_000L
    private fun cat() = PetEntity("a", "Michi", stage = PetStage.ADULTO, energy = 45,
        birthMillis = now - 60L * 86_400_000L, lastTickMillis = now)

    @Test fun sleepAndWakeAreExplicitAndKeepOriginalTurboRules() {
        for (room in listOf("sanctuary", "lounge", "arcade", "laboratory", "studio")) {
            val asleep = cat().setHabitatSleep(true, room, now)
            assertTrue(asleep.resultado.exito)
            assertTrue(asleep.pet.isSleeping)
            assertEquals(room, asleep.pet.habitatRestRoom)
            assertFalse(asleep.pet.setHabitatSleep(true, room, now + 100).resultado.exito)
            val awake = asleep.pet.setHabitatSleep(false, room, now + PetBalance.SLEEP_MILLIS_FOR_TURBO)
            assertTrue(awake.resultado.exito)
            assertFalse(awake.pet.isSleeping)
            assertTrue(awake.pet.modoTurbo)
            assertFalse(awake.pet.setHabitatSleep(false, room, now + 100).resultado.exito)
        }
    }
    @Test fun automaticWakeCannotBeReversedByStaleTap() {
        val asleep = cat().setHabitatSleep(true, "arcade", now).pet.copy(energy = 99)
        val awake = asleep.applyTick(now + 3_600_000L)
        assertFalse(awake.isSleeping)
        assertFalse(awake.setHabitatSleep(false, "arcade", now + 3_600_000L).resultado.exito)
    }
    @Test fun oldJsonDefaultsToLoungeAndNewRoomRoundTrips() {
        val old = Json.decodeFromString<PetEntity>("""{"ownerId":"a","name":"Michi","isSleeping":true,"schemaVersion":8}""")
        assertEquals("lounge", old.habitatRestRoom)
        val asleep = cat().setHabitatSleep(true, "studio", now).pet
        val decoded = Json.decodeFromString<PetEntity>(Json.encodeToString(asleep))
        assertEquals(asleep, decoded)
    }
}
