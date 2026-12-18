package com.renea.arete_social.data.community

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.domain.model.PublicacionMuro
import com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades
import com.renea.arete_social.testutils.FakeSharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class Fase3MuroIdempotenciaTest {

    @Test
    fun `registrarLikeRemoto es idempotente por usuario remoto`() {
        val prefs = FakeSharedPreferences()
        val mockCtx = mockk<Context>(relaxed = true)
        every { mockCtx.applicationContext } returns mockCtx
        var discoDisponible = true
        var confirmaciones = 0
        val conDisco = object : SharedPreferences by prefs {
            override fun edit(): SharedPreferences.Editor {
                val editor = prefs.edit()
                return object : SharedPreferences.Editor by editor {
                    override fun commit(): Boolean {
                        confirmaciones++
                        editor.commit()
                        return discoDisponible
                    }
                }
            }
        }
        every { mockCtx.getSharedPreferences(any(), any()) } returns conDisco

        GestorMuroComunidades.inicializar(mockCtx)
        GestorMuroComunidades.limpiarTodo()

        val pub = PublicacionMuro(
            id = "pub-idemp-1",
            autorId = "autor-1",
            autor = "Autor",
            texto = "Hola comunidad",
            likes = 0
        )
        GestorMuroComunidades.guardarPublicacion("comm-1", pub)

        val primero = GestorMuroComunidades.registrarLikeRemoto("comm-1", "pub-idemp-1", "peer-a")
        assertNotNull(primero)
        assertEquals(1, primero!!.likes)

        val duplicado = GestorMuroComunidades.registrarLikeRemoto("comm-1", "pub-idemp-1", "peer-a")
        assertNull("Un segundo like del mismo usuario debe ignorarse", duplicado)

        val otroPeer = GestorMuroComunidades.registrarLikeRemoto("comm-1", "pub-idemp-1", "peer-b")
        assertNotNull(otroPeer)
        assertEquals(2, otroPeer!!.likes)

        discoDisponible = false
        assertThrows(java.io.IOException::class.java) {
            GestorMuroComunidades.registrarLikeRemoto("comm-1", "pub-idemp-1", "peer-c", confirmarEscritura = true)
        }
        val intentosPrevios = confirmaciones
        discoDisponible = true
        assertNull(GestorMuroComunidades.registrarLikeRemoto("comm-1", "pub-idemp-1", "peer-c", confirmarEscritura = true))
        assertTrue(confirmaciones > intentosPrevios)
        assertEquals(3, GestorMuroComunidades.obtenerPublicaciones("comm-1").single().likes)

        val pendiente = pub.copy(id = "pendiente", pendiente = true)
        assertTrue(GestorMuroComunidades.guardarPublicacion("comm-1", pendiente))
        assertFalse(GestorMuroComunidades.confirmarReplica("comm-1", pendiente.id) { false })
        discoDisponible = false
        assertThrows(java.io.IOException::class.java) {
            GestorMuroComunidades.confirmarReplica("comm-1", pendiente.id) { it.texto == pendiente.texto }
        }
        assertEquals(pendiente, GestorMuroComunidades.obtenerPublicaciones("comm-1").first())
        discoDisponible = true
        assertTrue(GestorMuroComunidades.confirmarReplica("comm-1", pendiente.id) { it.texto == pendiente.texto })
        assertEquals(
            pendiente.copy(pendiente = false, replicada = true),
            GestorMuroComunidades.obtenerPublicaciones("comm-1").first()
        )
        assertFalse(GestorMuroComunidades.confirmarReplica("comm-1", pendiente.id) { true })

        val editada = pendiente.copy(texto = "Texto actualizado", revision = 2L)
        assertTrue(GestorMuroComunidades.guardarPublicacion("comm-1", editada, confirmarEscritura = true))
        assertFalse(GestorMuroComunidades.guardarPublicacion("comm-1", pendiente.copy(revision = 1L)))
        assertFalse(GestorMuroComunidades.guardarPublicacion("comm-1", editada.copy(texto = "Misma revisión")))
        assertFalse(GestorMuroComunidades.guardarPublicacion("comm-1", editada.copy(revision = 3L, autorId = "otro")))
        assertFalse(GestorMuroComunidades.guardarPublicacion("comm-1", editada.copy(revision = 3L, oficial = true)))
        assertEquals(editada, GestorMuroComunidades.obtenerPublicaciones("comm-1").first())

        val retirada = editada.copy(autor = "", texto = "", revision = 3L, retirada = true)
        discoDisponible = false
        assertThrows(java.io.IOException::class.java) {
            GestorMuroComunidades.guardarPublicacion("comm-1", retirada)
        }
        assertEquals(editada, GestorMuroComunidades.obtenerPublicacionesParaReplica("comm-1").first())
        discoDisponible = true
        assertTrue(GestorMuroComunidades.guardarPublicacion("comm-1", retirada))
        assertEquals(listOf(pub.id), GestorMuroComunidades.obtenerPublicaciones("comm-1").map { it.id })
        assertEquals(retirada, GestorMuroComunidades.obtenerPublicacionesParaReplica("comm-1").first())
        assertFalse(GestorMuroComunidades.guardarPublicacion("comm-1", editada))
        assertFalse(GestorMuroComunidades.guardarPublicacion("comm-1", editada.copy(revision = 4L)))

        val retiradaSinCopia = retirada.copy(id = "todavia-no-recibida")
        assertTrue(GestorMuroComunidades.guardarPublicacion("comm-1", retiradaSinCopia))
        assertFalse(GestorMuroComunidades.guardarPublicacion("comm-1", pub.copy(id = retiradaSinCopia.id)))
        assertTrue(GestorMuroComunidades.guardarPublicacion(
            "comm-1", pub.copy(id = retiradaSinCopia.id, autorId = "autor-distinto")
        ))
    }
}
