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

        vm.cerrarSesion(gestorOutboxLocal = outbox, limpiarCacheUsuarios = cacheUsuarios::limpiar)
        advanceUntilIdle()

        coVerify(exactly = 0) { outbox.purgarTodo() }
        assertEquals(SesionUiState.Inactivo, vm.estado.value)
    }

    @Test
    fun `eliminarCuenta solo solicita el borrado una vez y no adelanta exito`() = runTest(testDispatcher) {
        val vm = SesionViewModel()
        val sesion = vm.estado.value
        var solicitudes = 0
        repeat(2) {
            vm.eliminarCuenta(solicitarBorrado = { solicitudes++ }, onError = { error(it) })
        }
        advanceUntilIdle()

        assertEquals(1, solicitudes)
        assertEquals(sesion, vm.estado.value)
        assertEquals("usr-test-123", GestorSesionLocal.obtenerUltimoUsuario())
    }

    @Test
    fun `si Android rechaza el borrado se conserva la sesion y se puede reintentar`() = runTest(testDispatcher) {
        val vm = SesionViewModel()
        val sesion = vm.estado.value
        val errores = mutableListOf<String>()
        vm.eliminarCuenta(solicitarBorrado = { error("Android rechazó la solicitud") }, onError = { errores.add(it) })
        advanceUntilIdle()

        assertTrue(errores.single().contains("volver a intentarlo"))
        assertEquals(sesion, vm.estado.value)
        assertEquals("usr-test-123", GestorSesionLocal.obtenerUltimoUsuario())

        var reintento = false
        vm.eliminarCuenta(solicitarBorrado = { reintento = true }, onError = { error(it) })
        advanceUntilIdle()
        assertTrue(reintento)
    }
}
