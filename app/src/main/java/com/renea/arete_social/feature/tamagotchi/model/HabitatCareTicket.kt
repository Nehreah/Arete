package com.renea.arete_social.feature.tamagotchi.model

import kotlinx.serialization.Serializable
import java.util.UUID

/** Identidad local de una intención; se crea una vez, antes de la animación. */
@Serializable
enum class HabitatCareKind(val prop: String) {
    FEED("bowl"), SOLAR("sun_food"), DRINK("fountain"), PLAY("scratch"),
    CLEAN("terminal"), HEAL("medical_station"), SLEEP("bed"), WAKE("bed");

    companion object {
        fun timed(prop: String): HabitatCareKind? = entries.firstOrNull {
            it.prop == prop && it != SLEEP && it != WAKE
        }
    }
}

@Serializable
data class HabitatCareTicket(
    val id: String,
    val issuedAt: Long,
    val characterId: String,
    val birthMillis: Long,
    val kind: HabitatCareKind,
    val room: String
) {
    companion object {
        fun create(pet: PetEntity, kind: HabitatCareKind, room: String, now: Long = System.currentTimeMillis()) =
            HabitatCareTicket(UUID.randomUUID().toString(), now, pet.personajeId, pet.birthMillis, kind, room)
    }
}

@Serializable
data class HabitatCareReceipt(val ticket: HabitatCareTicket, val result: ResultadoCuidado)

/** Registro local separado del JSON de mascota y de los protocolos de red. */
@Serializable
data class HabitatCareLedger(val highWaterMillis: Long = 0, val receipts: List<HabitatCareReceipt> = emptyList())
