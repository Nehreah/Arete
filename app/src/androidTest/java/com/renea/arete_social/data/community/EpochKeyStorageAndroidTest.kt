package com.renea.arete_social.data.community

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.data.identity.SignatureManager
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.domain.util.hexToByteArray
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EpochKeyStorageAndroidTest {
    @Test
    fun androidKeystoreGeneraElIvYPuedeLeerloConOtraInstancia() {
        val alias = "arete_test_epoch_${UUID.randomUUID()}"
        val protector = EpochKeyStorageProtector(alias = alias)
        try {
            val clave = ByteArray(32) { it.toByte() }
            val primero = protector.encryptKe(clave)
            val segundo = protector.encryptKe(clave)

            assertNotEquals(primero.split(':')[2], segundo.split(':')[2])
            val reabierto = EpochKeyStorageProtector(alias = alias)
            assertArrayEquals(clave, reabierto.decryptKe(primero))
            assertArrayEquals(clave, reabierto.decryptKe(segundo))
        } finally {
            protector.deleteMasterKey()
        }
    }

    @Test
    fun creaComunidadesAbiertaYPrivadaYPuedeRecuperarSusClaves() = runBlocking<Unit> {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val protector = EpochKeyStorageProtector(alias = "arete_test_epoch_${UUID.randomUUID()}")
        val identidad = IdentityManager().apply {
            loadFromPhrase(listOf(
                "abandon", "ability", "able", "about", "above", "absent",
                "absorb", "abstract", "absurd", "abuse", "access", "accident"
            ))
        }
        try {
            val base = Room.inMemoryDatabaseBuilder(contexto, AppLocalDatabase::class.java).build()
            try {
                val claves = EpochKeyManager()
                val repositorio = CommunityRepositoryLocal(base, SignatureManager(), claves, protector)
                for (tipo in listOf("ABIERTA", "PRIVADA")) {
                    val (id, genesis) = repositorio.createCommunity(
                        tipo, "Comunidad de prueba", identidad.ikPublicBytes,
                        UUID.randomUUID(), 1, identidad.ikPrivateKey, tipo, categoria = "Arte"
                    )
                    assertEquals(tipo, base.communityDao().getCommunity(id)?.tipo)
                    assertEquals("Arte", base.communityDao().getCommunity(id)?.categoria)
                    assertEquals("OWNER", base.communityDao().getActiveMembers(id).single().role)
                    assertEquals(genesis.calculateOpIdHex(), base.ledgerDao().getOperationsForCommunity(id).single().opIdHex)
                    assertTrue(protector.isEncrypted(base.ledgerDao().getAllEpochKeys(id).single().keHex))

                    val esperada = requireNotNull(claves.getEpochKey(id.hexToByteArray(), genesis.epochId)).clone()
                    repositorio.clearSessionCache()
                    repositorio.getLedger(id)
                    assertArrayEquals(esperada, claves.getEpochKey(id.hexToByteArray(), genesis.epochId))
                }
            } finally {
                base.close()
            }
        } finally {
            protector.deleteMasterKey()
        }
    }
}
