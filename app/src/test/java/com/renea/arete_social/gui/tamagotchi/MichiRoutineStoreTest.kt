package com.renea.arete_social.gui.tamagotchi

import com.renea.arete_social.feature.tamagotchi.brain.*
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.ZoneId
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class MichiRoutineStoreTest {
    @Test fun survivesRecreationAndSeparatesPetIdentity() {
        val context = RuntimeEnvironment.getApplication()
        val pet = PetEntity(UUID.randomUUID().toString(), "Michi", personajeId = UUID.randomUUID().toString(), birthMillis = 1000L)
        val store = MichiRoutineStore(context, pet)
        val time = checkNotNull(MichiRoutineTime.at(1772442000000L, ZoneId.of("America/Bogota")))
        val state = MichiRoutineState(overrides = mapOf(MichiPeriod.MORNING to MichiRoutineGoal.PLAY))
            .record(MichiObject.FOUNTAIN, "receipt-test", time).checkpoint(time)
        store.write(state)
        assertEquals(state, MichiRoutineStore(context, pet).read())
        assertEquals(MichiRoutineState(), MichiRoutineStore(context, pet.copy(ownerId = UUID.randomUUID().toString())).read())
        assertEquals(MichiRoutineState(), MichiRoutineStore(context, pet.copy(personajeId = UUID.randomUUID().toString())).read())
        assertEquals(MichiRoutineState(), MichiRoutineStore(context, pet.copy(birthMillis = 1001L)).read())
        store.write(state.clearLearned())
        assertTrue(MichiRoutineStore(context, pet).read().samples.isEmpty())
        assertEquals(state.overrides, MichiRoutineStore(context, pet).read().overrides)
        assertEquals(state.receipts, MichiRoutineStore(context, pet).read().receipts)
    }
}
