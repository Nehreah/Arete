package com.renea.arete_social.data.local.cartas

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.model.NuevaCarta
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class RepositorioCartasLocalFirstTest {
    @Test
    fun `enviar guarda una carta que se puede volver a leer y la pasa al transporte`() = runTest {
        val valores = mutableMapOf<String, String>()
        val editor = mockk<SharedPreferences.Editor>(relaxUnitFun = true)
        every { editor.putString(any(), any()) } answers {
            valores[firstArg()] = secondArg()
            editor
        }
        val prefs = mockk<SharedPreferences>()
        every { prefs.edit() } returns editor
        every { prefs.getString(any(), null) } answers { valores[firstArg()] }
        val context = mockk<Context>()
        every { context.applicationContext } returns context
        every { context.getSharedPreferences(any(), Context.MODE_PRIVATE) } returns prefs
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns emptyFlow()
        coEvery { router.enviarADestino("ana", any()) } returns true
        val repo = RepositorioCartasLocalFirst(context, router, scope = backgroundScope)

        val carta = repo.enviar("yo", "Yo", NuevaCarta("ana", "Ana", "Hola, Ana."))

        assertEquals(listOf(carta), repo.enviadas("yo"))
        coVerify(exactly = 1) {
            router.enviarADestino("ana", match { it.id == "carta-${carta.id}" })
        }
    }
}
