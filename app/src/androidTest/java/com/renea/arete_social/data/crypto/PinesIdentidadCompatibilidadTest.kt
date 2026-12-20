package com.renea.arete_social.data.crypto

import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@Suppress("DEPRECATION")
@RunWith(AndroidJUnit4::class)
class PinesIdentidadCompatibilidadTest {
    @Test
    fun abreLosPinesEscritosConElFormatoAnterior() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val masterKey = MasterKey.Builder(contexto).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        val anterior = EncryptedSharedPreferences.create(
            contexto,
            "antired_pines_cifrado",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        val usuario = UUID.randomUUID().toString()
        val pin = "012345abcdef"
        try {
            assertTrue(anterior.edit().putString("pin_$usuario", pin)
                .putString("estado_$usuario", "VERIFICADO").commit())

            val pines = PinesIdentidad(contexto)
            assertEquals(pin, pines.obtener(usuario))
            assertEquals("VERIFICADO", pines.obtenerEstado(usuario).name)
        } finally {
            anterior.edit().remove("pin_$usuario").remove("estado_$usuario").commit()
        }
    }
}
