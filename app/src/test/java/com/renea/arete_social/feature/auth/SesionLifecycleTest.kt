package com.renea.arete_social.feature.auth

import com.renea.arete_social.data.local.outbox.GestorOutboxLocal
import com.renea.arete_social.data.local.perfil.CacheUsuariosLocal
import com.renea.arete_social.testutils.FakeSharedPreferences
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SesionLifecycleTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        GestorSesionLocal.inicializarConPrefs(FakeSharedPreferences())
        GestorSesionLocal.guardarUltimoUsuario("usr-test-123")
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        GestorSesionLocal.inicializarConPrefs(null)
    }

    @Test
    fun `cerrarSesion preserva outbox local y pasa a Inactivo`() = runTest(testDispatcher) {
        val outbox = mockk<GestorOutboxLocal>(relaxed = true)
        val cacheUsuarios = CacheUsuariosLocal(FakeSharedPreferences())
        val vm = SesionViewModel()

        vm.cerrarSesion(gestorOutboxLocal = outbox, cacheUsuariosLocal = cacheUsuarios)
        advanceUntilIdle()

        coVerify(exactly = 0) { outbox.purgarTodo() }
        assertEquals(SesionUiState.Inactivo, vm.estado.value)
    }

    @Test
    fun `eliminarCuenta purga outbox, ejecuta limpieza completa y notifica completado`() = runTest(testDispatcher) {
        val outbox = mockk<GestorOutboxLocal>(relaxed = true)
        val cacheUsuarios = CacheUsuariosLocal(FakeSharedPreferences())
        val vm = SesionViewModel()
        var limpiaApp = false
        var completado = false

        vm.eliminarCuenta(
            contexto = null,
            gestorOutboxLocal = outbox,
            cacheUsuariosLocal = cacheUsuarios,
            onLimpiarDatosApp = { limpiaApp = true },
            onCompletado = { completado = true }
        )
        advanceUntilIdle()

        assertTrue(limpiaApp)
        assertTrue(completado)
        coVerify(exactly = 1) { outbox.purgarTodo() }
        assertEquals(SesionUiState.Inactivo, vm.estado.value)
    }
}
