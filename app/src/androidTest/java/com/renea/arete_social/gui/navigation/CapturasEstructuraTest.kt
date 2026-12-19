package com.renea.arete_social.gui.navigation

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.renea.arete_social.gui.auth.AreteAuthArt
import com.renea.arete_social.gui.theme.Arete_SocialTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalTestApi::class)
class CapturasEstructuraTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun claro() = guardarCaptura(oscuro = false, nombre = "claro")

    @Test fun oscuro() = guardarCaptura(oscuro = true, nombre = "oscuro")

    private fun guardarCaptura(oscuro: Boolean, nombre: String) {
        compose.setContent {
            Arete_SocialTheme(darkTheme = oscuro) {
                Surface(Modifier.testTag("captura-estructura").fillMaxWidth()) {
                    Column(
                        Modifier.padding(top = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        AreteAuthArt()
                        AccesoMichiMapa(onClick = {})
                        AreteBottomBar(tabActual = TabNavegacion.MAPA, onTabSeleccionado = {})
                    }
                }
            }
        }
        compose.onNodeWithText("Aréte").assertIsDisplayed()
        compose.onNodeWithText("Mapa").assertIsDisplayed()
        val imagen = capturarVentana()
        val destino = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "estructura-$nombre.png")
        destino.outputStream().use { assertTrue(imagen.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    // captureToImage() depende de que la ventana complete un redibujado en 2 s, algo que
    // no ocurre de forma fiable en emuladores con renderizado por software. PixelCopy
    // lee la superficie ya presentada y sólo exige que la ventana se haya dibujado una vez.
    private fun capturarVentana(): Bitmap {
        compose.waitForIdle()
        val actividad = compose.activity
        val vista = actividad.window.decorView
        val dibujada = CountDownLatch(1)
        compose.runOnUiThread {
            vista.viewTreeObserver.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
                override fun onDraw() {
                    dibujada.countDown()
                }
            })
            vista.invalidate()
        }
        assertTrue("La ventana no se dibujó en 30 s", dibujada.await(30, TimeUnit.SECONDS))
        compose.waitForIdle()

        var ultimo = PixelCopy.ERROR_UNKNOWN
        repeat(5) {
            val mapa = Bitmap.createBitmap(vista.width, vista.height, Bitmap.Config.ARGB_8888)
            val listo = CountDownLatch(1)
            var codigo = PixelCopy.ERROR_UNKNOWN
            compose.runOnUiThread {
                PixelCopy.request(actividad.window, mapa, { resultado ->
                    codigo = resultado
                    listo.countDown()
                }, Handler(Looper.getMainLooper()))
            }
            if (listo.await(10, TimeUnit.SECONDS) && codigo == PixelCopy.SUCCESS) return mapa
            ultimo = codigo
            Thread.sleep(500)
        }
        throw AssertionError("PixelCopy no pudo capturar la ventana: $ultimo")
    }
}
