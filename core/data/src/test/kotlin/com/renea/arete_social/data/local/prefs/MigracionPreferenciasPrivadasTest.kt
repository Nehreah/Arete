package com.renea.arete_social.data.local.prefs

import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class MigracionPreferenciasPrivadasTest {
    @Test
    fun reintentaAlFallarElCommitYNoSobrescribeUnaCopiaYaMigrada() {
        val legado = mockk<SharedPreferences>()
        var notaLegada = "anterior"
        every { legado.all } answers { mapOf("nota" to notaLegada, "bajas_migradas" to true) }
        val memoriaDestino = mutableMapOf<String, Any>()
        var falla = true
        val destino = mockk<SharedPreferences>()
        every { destino.getBoolean(any(), any()) } answers {
            memoriaDestino[firstArg<String>()] as? Boolean ?: secondArg<Boolean>()
        }
        every { destino.edit() } answers {
            val escrituras = mutableMapOf<String, Any>()
            val retiradas = mutableSetOf<String>()
            val editor = mockk<SharedPreferences.Editor>()
            every { editor.putString(any(), any()) } answers {
                escrituras[firstArg<String>()] = secondArg<String>()
                editor
            }
            every { editor.putBoolean(any(), any()) } answers {
                escrituras[firstArg<String>()] = secondArg<Boolean>()
                editor
            }
            every { editor.remove(any()) } answers {
                retiradas.add(firstArg<String>())
                editor
            }
            every { editor.commit() } answers {
                memoriaDestino.keys.removeAll(retiradas)
                memoriaDestino.putAll(escrituras)
                !falla
            }
            editor
        }
        assertThrows(IOException::class.java) { MigracionPreferenciasPrivadas.migrar(legado, destino) }
        assertFalse(destino.getBoolean("__arete_migrada_a_keystore_v1", false))
        notaLegada = "actualizada"
        falla = false
        MigracionPreferenciasPrivadas.migrar(legado, destino)
        assertEquals("actualizada", memoriaDestino["nota"])
        assertEquals(true, memoriaDestino["bajas_migradas"])

        destino.edit().putString("nota", "edición cifrada").commit()
        MigracionPreferenciasPrivadas.migrar(legado, destino)
        assertEquals("edición cifrada", memoriaDestino["nota"])
    }
}
