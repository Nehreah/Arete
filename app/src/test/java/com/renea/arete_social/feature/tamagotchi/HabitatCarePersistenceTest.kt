package com.renea.arete_social.feature.tamagotchi

import com.renea.arete_social.feature.tamagotchi.data.PetRepositoryLocal
import com.renea.arete_social.feature.tamagotchi.logic.inicioDiaMillis
import com.renea.arete_social.feature.tamagotchi.model.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class HabitatCarePersistenceTest {
    @Test fun concurrentConfirmationAndRepositoryRecreationOnlyConsumeOneUnit() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val owner = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val pet = PetEntity(owner, "Michi", stage = PetStage.ADULTO, personajeId = UUID.randomUUID().toString(),
            birthMillis = now - 90_000_000L, lastTickMillis = now, lastDayResetMillis = inicioDiaMillis(now), hunger = 50, chispas = 4)
        val repository = PetRepositoryLocal(context)
        repository.actualizarPet(owner, pet)
        val ticket = HabitatCareTicket.create(pet, HabitatCareKind.SOLAR, "studio", now)
        val results = List(20) { async { repository.confirmHabitatCare(owner, ticket) } }.awaitAll()
        assertTrue(results.all { it.exito })
        assertEquals(3, repository.obtenerMascotaActual(owner)!!.chispas)
        val reopened = PetRepositoryLocal(context)
        assertEquals(ResultadoCuidado.OK, reopened.confirmHabitatCare(owner, ticket))
        assertEquals(3, reopened.obtenerMascotaActual(owner)!!.chispas)
        assertEquals(1, reopened.obtenerMascotaActual(owner)!!.vecesAlimentadoHoy)
    }
}
