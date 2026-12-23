package com.renea.arete_social.gui.tamagotchi

import com.renea.arete_social.feature.tamagotchi.logic.canPlay
import com.renea.arete_social.feature.tamagotchi.model.PetBalance
import com.renea.arete_social.feature.tamagotchi.model.PetEntity

internal object MichiPropRejectionPolicy {
    private val interactiveProps = setOf(
        "bowl", "sun_food", "fountain", "scratch", "bed", "medical_station", "snake_tunnel", "terminal"
    )

    fun reasonFor(
        propId: String,
        pet: PetEntity,
        cooldownAlimentarSecs: Int,
        cooldownJugarSecs: Int,
        snakeOpen: Boolean,
        hangmanOpen: Boolean
    ): String? {
        if (propId !in interactiveProps) return null
        if (pet.isCorrupted) return "Fuera de línea"
        return when (propId) {
            "bowl" -> when {
                snakeOpen -> "Estoy jugando"
                pet.isSleeping -> "Estoy durmiendo"
                pet.hunger >= PetBalance.FULL_THRESHOLD -> "Ya estoy lleno"
                cooldownAlimentarSecs > 0 -> "Espera un poco"
                else -> "Ahora no"
            }
            "sun_food" -> when {
                pet.isSleeping -> "Estoy durmiendo"
                pet.chispas <= 0 -> "No quedan chispas"
                pet.hunger >= PetBalance.FULL_THRESHOLD -> "Ya estoy lleno"
                cooldownAlimentarSecs > 0 -> "Espera un poco"
                else -> "Ahora no"
            }
            "fountain" -> when {
                pet.isSleeping -> "Estoy durmiendo"
                pet.hydration >= PetBalance.HYDRATED_THRESHOLD -> "No tengo sed"
                else -> "Ahora no"
            }
            "scratch" -> when {
                pet.isSleeping -> "Estoy durmiendo"
                !pet.canPlay() -> "Estoy cansado"
                cooldownJugarSecs > 0 -> "Espera un poco"
                else -> "Ahora no"
            }
            "bed" -> when {
                pet.isSleeping -> "Ya estoy durmiendo"
                pet.energy >= PetBalance.NOT_SLEEPY_THRESHOLD -> "No tengo sueño"
                else -> "Ahora no"
            }
            "medical_station" -> when {
                pet.isSleeping -> "Estoy durmiendo"
                !pet.isSick -> "Estoy sano"
                pet.medicinas <= 0 -> "Sin medicinas"
                else -> "Ahora no"
            }
            "snake_tunnel" -> if (snakeOpen) "Ya estoy jugando" else "Ahora no"
            "terminal" -> if (hangmanOpen) "Ocupado" else "Ahora no"
            else -> null
        }
    }
}
