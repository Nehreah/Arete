package com.renea.arete_social.gui.tamagotchi

import com.renea.arete_social.feature.tamagotchi.model.PetBalance
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.feature.tamagotchi.model.PetStage
import com.renea.arete_social.feature.tamagotchi.model.PetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitatVisualPlanFeaturesTest {

    private fun testPet(
        hunger: Int = 50,
        hydration: Int = 50,
        energy: Int = 50,
        hygiene: Int = 50,
        chispas: Int = 2,
        medicinas: Int = 1,
        isSick: Boolean = false,
        isSleeping: Boolean = false
    ) = PetEntity(
        ownerId = "owner_1",
        personajeId = "char_1",
        name = "Michi",
        petType = PetType.GATO,
        stage = PetStage.ADULTO,
        hunger = hunger,
        hydration = hydration,
        energy = energy,
        hygiene = hygiene,
        chispas = chispas,
        medicinas = medicinas,
        isSick = isSick,
        isSleeping = isSleeping,
        birthMillis = 123456L
    )

    @Test
    fun colorPolicy_assignsRandomFromEightAndPreservesStored() {
        assertEquals(8, MichiFurPalette.entries.size)
        val assigned = MichiColorPolicy.resolveInitial(null, 3)
        assertEquals(MichiFurPalette.COBALT, assigned)
        val preserved = MichiColorPolicy.resolveInitial(MichiFurPalette.EMERALD.id, 0)
        assertEquals(MichiFurPalette.EMERALD, preserved)
    }

    @Test
    fun propRejection_returnsContextualNaturalReasonsAndIgnoresDecorative() {
        assertEquals(
            "Ya estoy lleno",
            MichiPropRejectionPolicy.reasonFor("bowl", testPet(hunger = PetBalance.FULL_THRESHOLD), 0, 0, false, false)
        )
        assertEquals(
            "No quedan chispas",
            MichiPropRejectionPolicy.reasonFor("sun_food", testPet(chispas = 0), 0, 0, false, false)
        )
        assertEquals(
            "No tengo sed",
            MichiPropRejectionPolicy.reasonFor("fountain", testPet(hydration = PetBalance.HYDRATED_THRESHOLD), 0, 0, false, false)
        )
        assertEquals(
            "Estoy cansado",
            MichiPropRejectionPolicy.reasonFor("scratch", testPet(energy = 0), 0, 0, false, false)
        )
        assertEquals(
            "No tengo sueño",
            MichiPropRejectionPolicy.reasonFor("bed", testPet(energy = PetBalance.NOT_SLEEPY_THRESHOLD), 0, 0, false, false)
        )
        assertEquals(
            "Estoy sano",
            MichiPropRejectionPolicy.reasonFor("medical_station", testPet(isSick = false), 0, 0, false, false)
        )
        assertEquals(
            "Sin medicinas",
            MichiPropRejectionPolicy.reasonFor("medical_station", testPet(isSick = true, medicinas = 0), 0, 0, false, false)
        )
        assertNull(
            MichiPropRejectionPolicy.reasonFor("plant", testPet(), 0, 0, false, false)
        )
    }

    @Test
    fun layoutValidator_enforcesCapRequiredStationsCollisionsAndPaths() {
        val w = 12
        val h = 8
        val base = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (y == 0 || x == 0 || x == w - 1 || y == h - 1) 1 else 0
        }
        val arch = IntArray(w * h)
        val entry = HabitatCell(8, 1)
        val required = setOf("bowl", "fountain")

        val validLayout = listOf(
            HabitatPropSpec("bowl", 2, 3),
            HabitatPropSpec("fountain", 5, 3)
        )
        assertTrue(
            HabitatLayoutValidator.validate(
                w, h, base, arch, entry, required, validLayout, { 1 }, { false }
            ).valid
        )

        val missingStation = listOf(HabitatPropSpec("bowl", 2, 3))
        assertFalse(
            HabitatLayoutValidator.validate(
                w, h, base, arch, entry, required, missingStation, { 1 }, { false }
            ).valid
        )

        val blockingDoor = listOf(
            HabitatPropSpec("bowl", 8, 1),
            HabitatPropSpec("fountain", 5, 3)
        )
        assertFalse(
            HabitatLayoutValidator.validate(
                w, h, base, arch, entry, required, blockingDoor, { 1 }, { false }
            ).valid
        )

        val tooMany = List(HabitatLayoutPolicy.MAX_PROPS_PER_ROOM + 1) { i ->
            HabitatPropSpec(if (i == 0) "bowl" else if (i == 1) "fountain" else "lamp", 2 + (i % 6), 2 + (i / 6))
        }
        assertFalse(
            HabitatLayoutValidator.validate(
                w, h, base, arch, entry, required, tooMany, { 1 }, { false }
            ).valid
        )
    }

    @Test
    fun elevatorCatalog_listsAllFiveRooms() {
        assertEquals(
            listOf("sanctuary", "lounge", "arcade", "laboratory", "studio"),
            HabitatRoomCatalog.rooms.map { it.id }
        )
    }
}
