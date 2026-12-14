package com.renea.arete_social.gui.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.renea.arete_social.gui.theme.Arete_SocialTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AreteNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun barraMuestraCuatroDestinosYSeleccionaElCorrecto() {
        val actual = mutableStateOf(TabNavegacion.MAPA)
        val clics = mutableListOf<TabNavegacion>()
        compose.setContent {
            Arete_SocialTheme {
                AreteBottomBar(tabActual = actual.value, onTabSeleccionado = { clics.add(it); actual.value = it })
            }
        }
        compose.onNodeWithText("Mascota", ignoreCase = true).assertDoesNotExist()
        compose.onNodeWithText("Mapa").assertIsSelected()
        listOf("Perfil" to TabNavegacion.PERFIL, "Parche" to TabNavegacion.COMUNIDAD,
            "Chat" to TabNavegacion.CHAT, "Mapa" to TabNavegacion.MAPA).forEach { (texto, destino) ->
            compose.onNodeWithText(texto).assertIsDisplayed().performClick().assertIsSelected()
            compose.runOnIdle { assertEquals(destino, actual.value) }
        }
        compose.runOnIdle { assertEquals(listOf(TabNavegacion.PERFIL, TabNavegacion.COMUNIDAD, TabNavegacion.CHAT, TabNavegacion.MAPA), clics) }
    }

    @Test fun accesoMichiConservaLaMarcaYDisparaUnaSolaAccion() {
        var accesos = 0
        compose.setContent { Arete_SocialTheme { AccesoMichiMapa(onClick = { accesos++ }) } }
        compose.onNodeWithText("Aréte").assertIsDisplayed().performClick()
        compose.onNodeWithText("ALPHA").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, accesos) }
    }
}
