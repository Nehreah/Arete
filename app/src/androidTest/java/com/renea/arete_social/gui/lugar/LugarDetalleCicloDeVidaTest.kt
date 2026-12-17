package com.renea.arete_social.gui.lugar

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.renea.arete_social.domain.model.Lugar
import com.renea.arete_social.domain.model.Ubicacion
import com.renea.arete_social.domain.repository.RepositorioLugares
import com.renea.arete_social.feature.lugares.LugarDetalleViewModel
import com.renea.arete_social.gui.theme.Arete_SocialTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LugarDetalleCicloDeVidaTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun conservaLaVistaEnSegundoPlanoYRecuperaElUltimoEstadoAlVolver() {
        val repositorio = RepositorioDePrueba()
        lateinit var viewModel: LugarDetalleViewModel
        lateinit var owner: CicloDePrueba
        compose.runOnUiThread {
            viewModel = LugarDetalleViewModel(repositorio, repositorio.lugar.id)
            owner = CicloDePrueba()
            owner.lifecycle.currentState = Lifecycle.State.STARTED
        }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                Arete_SocialTheme {
                    LugarDetalleScreen(viewModel, onAbrirChat = {}, onCrearEventoAqui = {})
                }
            }
        }
        compose.onNodeWithText("Biblioteca").assertIsDisplayed()

        compose.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.CREATED
        }
        compose.runOnIdle {
            repositorio.lugar = repositorio.lugar.copy(nombre = "Biblioteca renovada")
            viewModel.recargar()
        }
        compose.onNodeWithText("Biblioteca").assertIsDisplayed()
        compose.onNodeWithText("Biblioteca renovada").assertDoesNotExist()

        compose.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.STARTED
        }
        compose.onNodeWithText("Biblioteca renovada").assertIsDisplayed()
    }

    private class CicloDePrueba : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    private class RepositorioDePrueba : RepositorioLugares {
        var lugar = Lugar("lugar", "Biblioteca", "", Ubicacion(0.0, 0.0), "chat")

        override suspend fun obtenerPorId(id: String): Lugar? = lugar.takeIf { it.id == id }
        override fun observarLugar(id: String) = flowOf(lugar.takeIf { it.id == id })
        override suspend fun lugaresCercanos(origen: Ubicacion, radioMetros: Double) = listOf(lugar)
        override suspend fun crear(nombre: String, descripcion: String, ubicacion: Ubicacion): Lugar =
            error("La pantalla de detalle no debe crear lugares")
    }
}
