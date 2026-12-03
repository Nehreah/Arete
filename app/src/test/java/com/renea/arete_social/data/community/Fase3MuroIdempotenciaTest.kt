package com.renea.arete_social.data.community

import android.content.Context
import com.renea.arete_social.feature.comunidades.PublicacionMuro
import com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades
import com.renea.arete_social.testutils.FakeSharedPreferences
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class Fase3MuroIdempotenciaTest {

    @Test
    fun `registrarLikeRemoto es idempotente por usuario remoto`() {
        val prefs = FakeSharedPreferences()
        val mockCtx = mockk<Context>(relaxed = true)
        every { mockCtx.applicationContext } returns mockCtx
        every { mockCtx.getSharedPreferences(any(), any()) } returns prefs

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
    }
}
