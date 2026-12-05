package com.renea.arete_social.feature.tamagotchi.notification

import com.renea.arete_social.testutils.FakeSharedPreferences
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PetNotificationHelperTest {

    @Test
    fun `debeNotificar persiste cooldown y bloquea repeticiones hasta que expira`() {
        val prefs = FakeSharedPreferences()
        val cooldown = 15 * 60_000L
        var ahora = 1_000_000L

        assertTrue(PetNotificationHelper.debeNotificar(prefs, "amigo:u1", cooldown, ahora))
        // Inmediatamente después: bloqueado
        assertFalse(PetNotificationHelper.debeNotificar(prefs, "amigo:u1", cooldown, ahora + 5_000L))
        // Otro amigo distinto sí puede notificar
        assertTrue(PetNotificationHelper.debeNotificar(prefs, "amigo:u2", cooldown, ahora + 5_000L))

        // Antes de vencer el cooldown: sigue bloqueado
        assertFalse(PetNotificationHelper.debeNotificar(prefs, "amigo:u1", cooldown, ahora + cooldown - 1))

        // Al vencer el cooldown: vuelve a permitir
        ahora += cooldown
        assertTrue(PetNotificationHelper.debeNotificar(prefs, "amigo:u1", cooldown, ahora))
    }
}
