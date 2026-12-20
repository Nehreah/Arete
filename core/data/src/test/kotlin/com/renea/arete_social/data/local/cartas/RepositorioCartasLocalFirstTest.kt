package com.renea.arete_social.data.local.cartas

import android.content.Context
import android.content.SharedPreferences
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.NuevaCarta
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RepositorioCartasLocalFirstTest {
    @Test
    fun `enviar guarda una carta que se puede volver a leer y la pasa al transporte`() = runTest {
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns emptyFlow()
        coEvery { router.enviarADestino("ana", any()) } returns true
        val repo = RepositorioCartasLocalFirst(contextoConPreferencias(), router, scope = backgroundScope)

        val carta = repo.enviar("yo", "Yo", NuevaCarta("ana", "Ana", "Hola, Ana."))

        assertEquals(listOf(carta), repo.enviadas("yo"))
        coVerify(exactly = 1) {
            router.enviarADestino("ana", match { it.id == "carta-${carta.id}" })
        }
    }

    @Test
    fun `recibir persiste solo las cartas de la cuenta y conserva la lectura al reabrir`() = runTest {
        val entrantes = MutableSharedFlow<PaqueteMesh>()
        val routerDestino = mockk<MessageRouter>()
        every { routerDestino.todosLosPaquetesEntrantes() } returns entrantes
        val contextoDestino = contextoConPreferencias()
        val primeraSesion = TestScope(testScheduler).backgroundScope
        val destino = RepositorioCartasLocalFirst(
            contextoDestino, routerDestino, scope = primeraSesion, miIdProveedor = { "ana" }
        )

        val routerOrigen = mockk<MessageRouter>()
        every { routerOrigen.todosLosPaquetesEntrantes() } returns emptyFlow()
        coEvery { routerOrigen.enviarADestino(any(), any()) } coAnswers {
            entrantes.emit(secondArg())
            true
        }
        val origen = RepositorioCartasLocalFirst(contextoConPreferencias(), routerOrigen, scope = backgroundScope)
        runCurrent()

        val carta = origen.enviar("yo", "Yo", NuevaCarta("ana", "Ana", "¿Jugamos después? 🐱\n¡Nos vemos!"))
        origen.enviar("yo", "Yo", NuevaCarta("otra", "Otra", "Para otra cuenta."))
        runCurrent()
        assertEquals(listOf(carta.copy(leida = false)), destino.recibidas("ana"))
        assertTrue(destino.recibidas("otra").isEmpty())

        destino.marcarLeida(carta.id)
        primeraSesion.cancel()
        val reabierto = RepositorioCartasLocalFirst(
            contextoDestino, routerDestino, scope = backgroundScope, miIdProveedor = { "ana" }
        )
        assertEquals(listOf(carta.copy(leida = true)), reabierto.recibidas("ana"))
    }

    private fun contextoConPreferencias(): Context {
        val valores = mutableMapOf<String, String>()
        val editor = mockk<SharedPreferences.Editor>(relaxUnitFun = true)
        every { editor.putString(any(), any()) } answers {
            valores[firstArg()] = secondArg()
            editor
        }
        val prefs = mockk<SharedPreferences>()
        every { prefs.edit() } returns editor
        every { prefs.all } answers { valores.toMap() }
        every { prefs.getString(any(), null) } answers { valores[firstArg()] }
        val context = mockk<Context>()
        every { context.applicationContext } returns context
        every { context.getSharedPreferences(any(), Context.MODE_PRIVATE) } returns prefs
        return context
    }
}
