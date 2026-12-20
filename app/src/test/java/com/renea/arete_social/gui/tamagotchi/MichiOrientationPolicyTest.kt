package com.renea.arete_social.gui.tamagotchi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MichiOrientationPolicyTest {
    private val normal = MichiOrientationMode.APP_NORMAL
    private val habitat = MichiOrientationMode.HABITAT_LANDSCAPE
    private val game = MichiOrientationMode.GAME_PORTRAIT
    private val companion = MichiPetSurface.COMPANION
    private val playing = MichiPetSurface.GAME
    private fun resolve(requested: Boolean = true, settled: Boolean = true, moving: Boolean = false,
                        ready: Boolean = true, overlay: Boolean = false, eligible: Boolean = true,
                        surface: MichiPetSurface = companion) =
        MichiOrientationPolicy.resolve(requested, settled, moving, ready, overlay, eligible, surface)

    @Test fun normalNavigationNeverAcquiresLandscape() {
        for (settled in listOf(true, false)) for (moving in listOf(true, false))
            for (surface in MichiPetSurface.values())
                assertEquals(normal, resolve(requested = false, settled = settled, moving = moving, surface = surface))
        assertTrue(MichiOrientationPolicy.jumpImmediately(2, 0, 1))
        assertTrue(MichiOrientationPolicy.jumpImmediately(0, 2, 1))
    }
    @Test fun landscapeRequiresConfirmedEligibleCompanion() {
        assertEquals(habitat, resolve())
        assertEquals(normal, resolve(settled = false))
        assertEquals(normal, resolve(moving = true))
        assertEquals(normal, resolve(ready = false))
        assertEquals(normal, resolve(overlay = true))
        assertEquals(normal, resolve(eligible = false))
        assertEquals(normal, resolve(surface = MichiPetSurface.SECONDARY))
    }
    @Test fun gameTakesPortraitWithoutChangingEligibility() {
        assertEquals(game, resolve(surface = playing))
        assertEquals(game, resolve(surface = playing, eligible = false))
        assertEquals(habitat, resolve(surface = companion))
        assertEquals(normal, resolve(requested = false, surface = playing))
    }
}
