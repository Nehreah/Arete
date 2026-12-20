package com.renea.arete_social.feature.tamagotchi

import android.content.Context
import com.renea.arete_social.feature.tamagotchi.brain.*
import com.renea.arete_social.feature.tamagotchi.data.PetRepositoryLocal
import com.renea.arete_social.feature.tamagotchi.model.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class MichiEncounterPersistenceTest {
    private fun key() = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private fun sign(k: KeyPair, text: String) = Base64.getEncoder().encodeToString(Signature.getInstance("SHA256withECDSA").run {
        initSign(k.private); update(text.toByteArray(Charsets.UTF_8)); sign()
    })
    @Test fun commitOnceReopenClearAndRejectReplay() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val repo = PetRepositoryLocal(context)
        val now = System.currentTimeMillis()
        val local = MichiPeer(UUID.randomUUID().toString(), UUID.randomUUID().toString(), now - 90_000_000L)
        val peer = MichiPeer(UUID.randomUUID().toString(), UUID.randomUUID().toString(), now - 90_000_000L)
        val pet = PetEntity(local.owner, "Michi", petType = PetType.GATO, stage = PetStage.ADULTO, personajeId = local.character,
            birthMillis = local.birth, lastTickMillis = now)
        repo.actualizarPet(local.owner, pet)
        val sk = key(); val rk = key()
        val issued = System.currentTimeMillis()
        val m = MichiStructuredMessage(1, UUID.randomUUID().toString(), peer, local, MichiMessageKind.GREETING, issued, issued+60_000L)
        val r0 = MichiEncounterReceipt(m, issued, "", "")
        val r1 = r0.copy(senderSignature=sign(sk,r0.proposalData()))
        val r = r1.copy(recipientSignature=sign(rk,r1.acceptanceData()))
        fun auth() = MichiEncounterAuthorization(MichiMessageAuthorization(local,peer,true,true,true,false,System.currentTimeMillis(),true),
            m.id, Base64.getEncoder().encodeToString(sk.public.encoded), Base64.getEncoder().encodeToString(rk.public.encoded))
        val before = repo.obtenerMascotaActual(local.owner)
        assertFalse(repo.commitMichiEncounter(local,r){ null })
        assertFalse(repo.commitMichiEncounter(local.copy(birth=local.birth+1),r){ auth() })
        assertEquals(1,List(6){ async { repo.commitMichiEncounter(local,r){ auth() } } }.awaitAll().count { it })
        val reopened=PetRepositoryLocal(context)
        assertEquals(before,reopened.obtenerMascotaActual(local.owner))
        val prefs=context.getSharedPreferences("antired_tamagotchi_db", Context.MODE_PRIVATE)
        fun ledger()=Json.decodeFromString<MichiEncounterLedger>(checkNotNull(prefs.getString(MichiEncounterLedger.key(local),null)))
        assertEquals(listOf(r),ledger().receipts)
        assertFalse(reopened.commitMichiEncounter(local,r){ auth() })
        val history = reopened.michiChat(local.owner, local.character, local.birth,
            MichiChatCommand.Send("¿Qué encuentros con Michis recuerdas?"), null)
        assertEquals(MichiChatTopic.SOCIAL, history?.reply?.topic)
        assertTrue(history?.reply?.answer?.contains("1 encuentro") == true)
        assertTrue(history?.history?.turns?.isEmpty() == true)
        assertNotNull(reopened.michiChat(local.owner, local.character, local.birth, MichiChatCommand.ClearEncounters, null))
        val cleared = reopened.michiChat(local.owner, local.character, local.birth,
            MichiChatCommand.Send("¿Qué encuentros con Michis recuerdas?"), null)
        assertTrue(cleared?.reply?.answer?.contains("No tengo encuentros") == true)
        assertTrue(ledger().receipts.isEmpty())
        assertEquals(1,ledger().replay.size)
        assertFalse(PetRepositoryLocal(context).commitMichiEncounter(local,r){ auth() })
    }
}
