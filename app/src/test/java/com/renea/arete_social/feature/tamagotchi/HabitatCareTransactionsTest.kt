package com.renea.arete_social.feature.tamagotchi

import com.renea.arete_social.feature.tamagotchi.logic.HabitatCareTransactions
import com.renea.arete_social.feature.tamagotchi.logic.inicioDiaMillis
import com.renea.arete_social.feature.tamagotchi.model.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class HabitatCareTransactionsTest {
    private val now = 1_800_000_000_000L
    private val pet = PetEntity("owner", "Michi", stage = PetStage.ADULTO, personajeId = "cat",
        birthMillis = now - 90_000_000L, lastTickMillis = now, lastDayResetMillis = inicioDiaMillis(now),
        hunger = 50, chispas = 3, medicinas = 3, health = 45, isSick = true)

    @Test fun persistedReceiptPreventsRepeatedConsumption() {
        for (kind in listOf(HabitatCareKind.SOLAR, HabitatCareKind.HEAL)) {
            val ticket = HabitatCareTicket.create(pet, kind, "studio", now)
            val first = HabitatCareTransactions.confirm(pet, HabitatCareLedger(), ticket, now)
            assertTrue(first.write)
            assertEquals(ResultadoCuidado.OK, first.result)
            val restored = Json.decodeFromString<HabitatCareLedger>(Json.encodeToString(HabitatCareLedger.serializer(), first.ledger))
            assertEquals(first.ledger, restored)
            val retry = HabitatCareTransactions.confirm(first.pet, restored, ticket, now + 1)
            assertFalse(retry.write)
            assertEquals(first.pet, retry.pet)
            assertEquals(ResultadoCuidado.OK, retry.result)
            if (kind == HabitatCareKind.SOLAR) assertEquals(pet.chispas - 1, first.pet.chispas)
            else assertEquals(pet.medicinas - 1, first.pet.medicinas)
        }
    }
    @Test fun noReceiptForExpiredOrWrongIdentity() {
        val ticket = HabitatCareTicket.create(pet, HabitatCareKind.SOLAR, "studio", now)
        assertFalse(HabitatCareTransactions.confirm(pet.copy(personajeId = "another"), HabitatCareLedger(), ticket, now).write)
        assertFalse(HabitatCareTransactions.confirm(pet, HabitatCareLedger(), ticket, now + HabitatCareTransactions.TTL_MS + 1).write)
    }
}
