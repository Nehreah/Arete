package com.renea.arete_social.gui.tamagotchi

import com.renea.arete_social.feature.juegos.JuegoMichiId

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.renea.arete_social.feature.tamagotchi.model.PetStage
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import com.renea.arete_social.gui.tamagotchi.theme.RetratoMichiEnReposo
import com.renea.arete_social.gui.tamagotchi.theme.spriteMichiEnReposo
import com.renea.arete_social.gui.theme.Arete_SocialTheme
import com.renea.arete_social.gui.theme.RadarCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CatalogoJuegosMichiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun montaYcierraUnJuegoRegistradoSinConocerSuImplementacion() {
        val id = JuegoMichiId("juego-de-prueba")
        val activo = mutableStateOf<JuegoMichiId?>(id)
        val cierres = mutableListOf<CelebracionJuegoMichi?>()
        val celebracion = CelebracionJuegoMichi("Partida de prueba completa", PetActionType.PLAY)
        val juegoDePrueba: PantallaJuegoMichi = { entrada, cerrar ->
            RadarCard(modifier = Modifier.testTag("resultado-michi")) {
                RetratoMichiEnReposo(PetStage.ADULTO, Modifier.size(56.dp).testTag("retrato-michi"))
                PetIcons.Trophy(Modifier.size(24.dp).testTag("trofeo-michi"), PetPalette.NeonGold)
                Text(celebracion.texto)
                Button(onClick = { cerrar(celebracion) }) {
                    Text("Cerrar partida de ${entrada.nombreMascota}")
                }
            }
        }

        compose.setContent {
            Arete_SocialTheme {
                activo.value?.let { juego ->
                    MostrarJuegoMichi(
                        juego,
                        mapOf(id to juegoDePrueba),
                        EntradaJuegoMichi("Nika", desdeTunel = false, interrumpirPorLlamada = false)
                    ) {
                        cierres.add(it)
                        activo.value = null
                    }
                }
            }
        }

        compose.onNodeWithTag("resultado-michi").assertIsDisplayed()
        compose.onNodeWithTag("retrato-michi").assertIsDisplayed()
        compose.onNodeWithTag("trofeo-michi").assertIsDisplayed()
        compose.onNodeWithText(celebracion.texto).assertIsDisplayed()
        val boton = compose.onNodeWithText("Cerrar partida de Nika")
        boton.assertIsDisplayed().performClick()
        boton.assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(celebracion), cierres) }
    }

    @Test
    fun cadaSpriteDeReposoResuelveComoImagenEnElApk() {
        val recursos = InstrumentationRegistry.getInstrumentation().targetContext.resources
        for (etapa in PetStage.entries) {
            for (rumbo in HabitatFacing.entries) {
                val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeResource(recursos, spriteMichiEnReposo(etapa, rumbo), limites)
                assertTrue("No se pudo leer el sprite de $etapa hacia $rumbo", limites.outWidth > 0 && limites.outHeight > 0)
            }
        }
    }
}
