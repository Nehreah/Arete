package com.renea.arete_social.feature.tamagotchi

import com.renea.arete_social.feature.tamagotchi.brain.*
import com.renea.arete_social.feature.tamagotchi.data.PetRepositoryLocal
import com.renea.arete_social.feature.tamagotchi.model.*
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
class MichiChatPersistenceTest {
    private fun pet() = PetEntity(UUID.randomUUID().toString(), "Michi", stage = PetStage.ADULTO,
        personajeId = UUID.randomUUID().toString(), birthMillis = System.currentTimeMillis() - 90_000_000L, hydration = 45)
    private suspend fun PetRepositoryLocal.chat(p: PetEntity, cmd: MichiChatCommand) =
        michiChat(p.ownerId, p.personajeId, p.birthMillis, cmd)

    @Test fun optInAndReopen() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val p = pet(); val repo = PetRepositoryLocal(ctx)
        repo.actualizarPet(p.ownerId, p)
        val first = repo.chat(p, MichiChatCommand.Send("sed"))!!
        assertFalse(first.history.save); assertTrue(first.history.turns.isEmpty()); assertTrue(first.reply!!.answer.contains("45%"))
        assertTrue(PetRepositoryLocal(ctx).chat(p, MichiChatCommand.Read)!!.history.turns.isEmpty())
        repo.chat(p, MichiChatCommand.Save(true))
        repo.chat(p, MichiChatCommand.Send("sed"))
        val reopened = PetRepositoryLocal(ctx)
        assertEquals(1, reopened.chat(p, MichiChatCommand.Read)!!.history.turns.size)
        reopened.chat(p, MichiChatCommand.Save(false))
        assertTrue(PetRepositoryLocal(ctx).chat(p, MichiChatCommand.Read)!!.history.turns.isEmpty())
    }
    @Test fun isolationAndClear() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication(); val p = pet(); val other = pet(); val repo = PetRepositoryLocal(ctx)
        repo.actualizarPet(p.ownerId, p); repo.actualizarPet(other.ownerId, other)
        repo.chat(p, MichiChatCommand.Save(true)); repo.chat(p, MichiChatCommand.Send("hola"))
        assertNull(repo.michiChat(p.ownerId, other.personajeId, p.birthMillis, MichiChatCommand.Read))
        assertTrue(repo.chat(other, MichiChatCommand.Read)!!.history.turns.isEmpty())
        repo.chat(p, MichiChatCommand.Clear)
        assertTrue(PetRepositoryLocal(ctx).chat(p, MichiChatCommand.Read)!!.history.turns.isEmpty())
        assertTrue(PetRepositoryLocal(ctx).chat(p, MichiChatCommand.Read)!!.history.save)
    }
    @Test fun queryScopeIsSessionOnly() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication(); val p = pet(); val repo = PetRepositoryLocal(ctx)
        repo.actualizarPet(p.ownerId, p)
        repo.chat(p, MichiChatCommand.Save(true))
        val first = repo.chat(p, MichiChatCommand.Send("partidas de Bug Eater hoy"))!!
        val scope = first.localQuery!!
        assertEquals(setOf(MichiMemoryKind.SNAKE), scope.kinds)
        val second = repo.chat(p, MichiChatCommand.Send("y ayer", scope.topic, localQuery = scope))!!
        assertEquals(MichiQueryPeriod.YESTERDAY, second.localQuery!!.period)
        assertEquals(scope.kinds, second.localQuery!!.kinds)
        val social = repo.chat(p, MichiChatCommand.Send("eventos", scope.topic, localQuery = scope))!!
        assertNull(social.localQuery)
        assertEquals(2, social.history.turns.size)
        val read = PetRepositoryLocal(ctx).chat(p, MichiChatCommand.Read)!!
        assertNull(read.localQuery)
        assertEquals(2, read.history.turns.size)
        assertNull(repo.chat(p, MichiChatCommand.Clear)!!.localQuery)
    }
    @Test fun publicContextNeverPersists() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication(); val p = pet(); val repo = PetRepositoryLocal(ctx)
        repo.actualizarPet(p.ownerId, p)
        repo.chat(p, MichiChatCommand.Save(true))
        val now = System.currentTimeMillis()
        val snapshot = MichiContextSnapshot(p.ownerId, now, listOf(MichiContextFact(MichiContextKind.FRIEND,
            "test", "Amistad ficticia", now, now + 15000, true, true)))
        val result = repo.chat(p, MichiChatCommand.Send("amigos", useContext = true, context = snapshot))!!
        assertTrue(result.reply!!.answer.contains("Amistad ficticia"))
        assertTrue(result.history.turns.isEmpty())
        assertTrue(PetRepositoryLocal(ctx).chat(p, MichiChatCommand.Read)!!.history.turns.isEmpty())
        val foreign = repo.chat(p, MichiChatCommand.Send("amigos", useContext = true, context = snapshot.copy(ownerId = "other")))!!
        assertFalse(foreign.reply!!.answer.contains("Amistad ficticia"))
    }
}
