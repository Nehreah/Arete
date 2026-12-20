package com.renea.arete_social.feature.tamagotchi.logic

import com.renea.arete_social.feature.tamagotchi.model.*

/** Reducer puro. El repositorio guarda mascota y recibo juntos, bajo el mismo mutex. */
object HabitatCareTransactions {
    const val TTL_MS = 120_000L
    const val MAX_RECEIPTS = 256
    private val rooms = setOf("sanctuary", "lounge", "arcade", "laboratory", "studio")

    data class Decision(val pet: PetEntity, val ledger: HabitatCareLedger, val result: ResultadoCuidado, val write: Boolean)

    fun confirm(pet: PetEntity, ledger: HabitatCareLedger, ticket: HabitatCareTicket, now: Long): Decision {
        fun reject(result: ResultadoCuidado = ResultadoCuidado.NO_DISPONIBLE) = Decision(pet, ledger, result, false)
        if (ticket.characterId != pet.personajeId || ticket.birthMillis != pet.birthMillis ||
            pet.petType != PetType.GATO || ticket.room !in rooms || ticket.id.isBlank() || ticket.id.length > 64 ||
            now <= 0 || ticket.issuedAt <= 0 || ticket.issuedAt > now) return reject()
        val highWater = maxOf(now, ledger.highWaterMillis)
        // No reabrir tickets olvidados si se retrocede el reloj del dispositivo.
        if (ticket.issuedAt < highWater - TTL_MS) return reject()
        val prior = ledger.receipts.firstOrNull { it.ticket.id == ticket.id }
        if (prior != null) return if (prior.ticket == ticket) reject(prior.result) else reject()
        val recent = ledger.receipts.filter { it.ticket.issuedAt >= highWater - TTL_MS }
        // Nunca expulsar un recibo cuyo ticket todavía puede reclamarse.
        if (recent.size >= MAX_RECEIPTS) return reject()
        val attempt = when {
            pet.isCorrupted -> AccionResultado(pet, ResultadoCuidado.FUERA_DE_LINEA)
            pet.stage == PetStage.HUEVO -> AccionResultado(pet, ResultadoCuidado.HUEVO)
            else -> when (ticket.kind) {
                HabitatCareKind.FEED -> pet.alimentar(FoodType.RACION_SOLAR, now)
                HabitatCareKind.SOLAR -> pet.alimentar(FoodType.CHISPA_SOCIAL, now)
                HabitatCareKind.DRINK -> pet.beber(now)
                HabitatCareKind.PLAY -> pet.jugar(now)
                HabitatCareKind.CLEAN -> pet.banar(now)
                HabitatCareKind.HEAL -> pet.curar(now)
                HabitatCareKind.SLEEP -> pet.setHabitatSleep(true, ticket.room, now)
                // El tick pudo despertar antes de confirmar; no repetir el beneficio Turbo.
                HabitatCareKind.WAKE -> if (!pet.isSleeping) AccionResultado(pet, ResultadoCuidado.OK)
                    else pet.setHabitatSleep(false, ticket.room, now)
            }
        }
        return Decision(attempt.pet, HabitatCareLedger(highWater, recent + HabitatCareReceipt(ticket, attempt.resultado)), attempt.resultado, true)
    }
}
