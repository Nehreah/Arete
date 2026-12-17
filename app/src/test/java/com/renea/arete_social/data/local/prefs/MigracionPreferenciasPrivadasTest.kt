package com.renea.arete_social.data.local.prefs

import android.content.SharedPreferences
import com.renea.arete_social.testutils.FakeSharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class MigracionPreferenciasPrivadasTest {
    @Test
    fun reintentaAlFallarElCommitYNoSobrescribeUnaCopiaYaMigrada() {
        val legado = FakeSharedPreferences()
        legado.edit().putString("nota", "anterior").putBoolean("bajas_migradas", true).commit()
        val memoriaDestino = FakeSharedPreferences()
        var falla = true
        val destino = object : SharedPreferences by memoriaDestino {
            override fun edit(): SharedPreferences.Editor {
                val original = memoriaDestino.edit()
                return object : SharedPreferences.Editor by original {
                    override fun commit(): Boolean {
                        original.commit()
                        return !falla
                    }
                }
            }
        }
        assertThrows(IOException::class.java) { MigracionPreferenciasPrivadas.migrar(legado, destino) }
        assertFalse(memoriaDestino.getBoolean("__arete_migrada_a_keystore_v1", false))
        legado.edit().putString("nota", "actualizada").commit()
        falla = false
        MigracionPreferenciasPrivadas.migrar(legado, destino)
        assertEquals("actualizada", destino.getString("nota", null))
        assertEquals(true, destino.getBoolean("bajas_migradas", false))

        destino.edit().putString("nota", "edición cifrada").commit()
        MigracionPreferenciasPrivadas.migrar(legado, destino)
        assertEquals("edición cifrada", destino.getString("nota", null))
    }
}
