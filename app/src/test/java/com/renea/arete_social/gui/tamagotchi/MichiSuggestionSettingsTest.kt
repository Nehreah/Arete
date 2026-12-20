package com.renea.arete_social.gui.tamagotchi

import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class MichiSuggestionSettingsTest {
    @Test fun optInIsPrivateAndSurvivesRecreation() {
        val context = RuntimeEnvironment.getApplication()
        val pet = PetEntity(UUID.randomUUID().toString(), "Michi", personajeId = UUID.randomUUID().toString(), birthMillis = 1000L)
        val store = MichiPersonalityStore(context, pet)
        assertFalse(store.read().suggestions)
        val enabled = store.read().copy(suggestions = true, learning = false)
        store.write(enabled)
        assertEquals(enabled, MichiPersonalityStore(context, pet).read())
        assertFalse(MichiPersonalityStore(context, pet.copy(ownerId = UUID.randomUUID().toString())).read().suggestions)
        assertFalse(MichiPersonalityStore(context, pet.copy(personajeId = UUID.randomUUID().toString())).read().suggestions)
        assertFalse(MichiPersonalityStore(context, pet.copy(birthMillis = 1001L)).read().suggestions)
        store.write(enabled.copy(suggestions = false))
        assertFalse(MichiPersonalityStore(context, pet).read().suggestions)
    }
}
