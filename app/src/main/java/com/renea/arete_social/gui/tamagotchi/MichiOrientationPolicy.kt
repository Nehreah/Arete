package com.renea.arete_social.gui.tamagotchi

/** Superficie interna de PetScreen; no es una solicitud de ventana independiente. */
enum class MichiPetSurface { COMPANION, SECONDARY, GAME }

internal enum class MichiOrientationMode { APP_NORMAL, HABITAT_LANDSCAPE, GAME_PORTRAIT }

/** Política pura. Una página intermedia o precargada nunca posee la ventana. */
internal object MichiOrientationPolicy {
    fun resolve(
        requestedPet: Boolean,
        settledPet: Boolean,
        pagerMoving: Boolean,
        mainReady: Boolean,
        secondaryOpen: Boolean,
        eligible: Boolean,
        surface: MichiPetSurface
    ): MichiOrientationMode {
        if (!requestedPet || !settledPet || pagerMoving || !mainReady || secondaryOpen)
            return MichiOrientationMode.APP_NORMAL
        if (surface == MichiPetSurface.GAME) return MichiOrientationMode.GAME_PORTRAIT
        return if (eligible && surface == MichiPetSurface.COMPANION)
            MichiOrientationMode.HABITAT_LANDSCAPE else MichiOrientationMode.APP_NORMAL
    }

    /** Saltos que no deben componer páginas intermedias ni animar durante un giro. */
    fun jumpImmediately(from: Int, to: Int, petPage: Int): Boolean =
        kotlin.math.abs(to - from) > 1 || from == petPage || to == petPage
}
