package com.renea.arete_social.feature.tamagotchi

import com.renea.arete_social.feature.tamagotchi.brain.*
import com.renea.arete_social.feature.tamagotchi.data.PetRepositoryLocal
import com.renea.arete_social.feature.tamagotchi.logic.inicioDiaMillis
import com.renea.arete_social.feature.tamagotchi.model.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class MichiMemoryPersistenceTest {
    private fun newPet(): PetEntity {
        val now = System.currentTimeMillis()
        return PetEntity(UUID.randomUUID().toString(), "Michi", stage = PetStage.ADULTO,
            personajeId = UUID.randomUUID().toString(), birthMillis = now - 90_000_000L,
            lastTickMillis = now, lastDayResetMillis = inicioDiaMillis(now), hunger = 40, chispas = 4)
    }
    private suspend fun PetRepositoryLocal.memory(p: PetEntity, edit: MichiMemoryEdit? = null) =
        michiMemory(p.ownerId, p.personajeId, p.birthMillis, edit)

    @Test fun committedCarePersistsOnceAndDeletedReceiptDoesNotReappear() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val pet = newPet()
        val repo = PetRepositoryLocal(context)
        repo.actualizarPet(pet.ownerId, pet)
        val ticket = HabitatCareTicket.create(pet, HabitatCareKind.SOLAR, "studio")
        assertTrue(List(10) { async { repo.confirmHabitatCare(pet.ownerId, ticket).exito } }.awaitAll().all { it })
        val reopened = PetRepositoryLocal(context)
        val episode = reopened.memory(pet)!!.episodes.single()
        assertEquals(MichiMemoryKind.SOLAR, episode.kind)
        assertEquals("studio", episode.room)
        assertEquals(ticket.id, episode.sourceId)
        assertEquals(3, reopened.obtenerMascotaActual(pet.ownerId)!!.chispas)
        assertTrue(reopened.memory(pet, MichiMemoryEdit.Delete(episode.id))!!.episodes.isEmpty())
        assertTrue(reopened.confirmHabitatCare(pet.ownerId, ticket).exito)
        assertTrue(PetRepositoryLocal(context).memory(pet)!!.episodes.isEmpty())
    }
    @Test fun onlyRewardedGameAndExplicitFactPersist() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val pet = newPet()
        val repo = PetRepositoryLocal(context)
        repo.actualizarPet(pet.ownerId, pet)
        assertEquals(AperturaSesionJuego.Abierta, repo.abrirSesionJuego(pet.ownerId, "abandoned", TipoActividadJuego.ALIMENTAR))
        assertEquals(CierreSesionJuego.Descartado, repo.cerrarSesionJuego(pet.ownerId, "abandoned", RecompensaJuego.Ninguna))
        assertTrue(repo.memory(pet)!!.episodes.isEmpty())
        assertEquals(AperturaSesionJuego.Abierta, repo.abrirSesionJuego(pet.ownerId, "completed", TipoActividadJuego.ALIMENTAR))
        assertTrue(repo.cerrarSesionJuego(pet.ownerId, "completed", RecompensaJuego(true, 2)) is CierreSesionJuego.Aplicado)
        assertEquals(CierreSesionJuego.YaCerrada, repo.cerrarSesionJuego(pet.ownerId, "completed", RecompensaJuego(true, 2)))
        repo.memory(pet, MichiMemoryEdit.Favorite(MichiFavorite.SNAKE))
        val state = PetRepositoryLocal(context).memory(pet)!!
        assertEquals(MichiMemoryKind.SNAKE, state.episodes.single().kind)
        assertEquals(MichiFavorite.SNAKE, state.favorite)
    }
    @Test fun disabledLearningAndIdentityIsolation() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val pet = newPet()
        val other = newPet()
        val repo = PetRepositoryLocal(context)
        repo.actualizarPet(pet.ownerId, pet)
        repo.actualizarPet(other.ownerId, other)
        repo.memory(pet, MichiMemoryEdit.Learning(false))
        assertTrue(repo.confirmHabitatCare(pet.ownerId, HabitatCareTicket.create(pet, HabitatCareKind.SOLAR, "studio")).exito)
        repo.memory(pet, MichiMemoryEdit.Favorite(MichiFavorite.REST))
        val reopened = PetRepositoryLocal(context)
        assertTrue(reopened.memory(pet)!!.episodes.isEmpty())
        assertFalse(reopened.memory(pet)!!.learning)
        assertNull(reopened.memory(other)!!.favorite)
        assertNull(reopened.michiMemory(pet.ownerId, other.personajeId, pet.birthMillis))
        assertNull(reopened.michiMemory(pet.ownerId, pet.personajeId, pet.birthMillis+1))
        assertNull(reopened.memory(pet, MichiMemoryEdit.Clear)!!.favorite)
        assertFalse(reopened.memory(pet)!!.learning)
    }
}
