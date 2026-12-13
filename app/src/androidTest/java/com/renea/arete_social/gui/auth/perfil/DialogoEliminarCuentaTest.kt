package com.renea.arete_social.gui.auth.perfil

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.renea.arete_social.AreteApp
import com.renea.arete_social.domain.model.Visibilidad
import com.renea.arete_social.gui.theme.Arete_SocialTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Recorre el diálogo real de ajustes hasta la confirmación de borrado.
 *
 * El primer caso comprueba la cadena de UI y que «Cancelar» no dispara la
 * eliminación. El segundo, marcado con `-e borrado_e2e true`, usa el mismo
 * callback de producción (`ContenedorApp.solicitarBorradoDatosLocales`), por lo
 * que Android termina el proceso: el resultado se verifica desde el host
 * comprobando que el sandbox de la app quedó vacío.
 */
@RunWith(AndroidJUnit4::class)
class DialogoEliminarCuentaTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun cancelarNoEliminaYConfirmarInvocaElBorradoUnaSolaVez() {
        var eliminaciones = 0
        var cierres = 0
        compose.setContent {
            Arete_SocialTheme {
                AjustesDePrueba(
                    onEliminarCuenta = { eliminaciones++ },
                    onDismiss = { cierres++ }
                )
            }
        }

        compose.onNodeWithText("Cuenta").performClick()
        compose.onNodeWithText("Eliminar cuenta y datos").performScrollTo().performClick()
        compose.onNodeWithText("¿Eliminar cuenta y datos?").assertIsDisplayed()
        compose.onNodeWithText("Sí, eliminar definitivamente").assertIsDisplayed()

        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("¿Eliminar cuenta y datos?").assertDoesNotExist()
        assertEquals("Cancelar no debe eliminar la cuenta", 0, eliminaciones)
        assertEquals("Cancelar no debe cerrar los ajustes", 0, cierres)

        compose.onNodeWithText("Eliminar cuenta y datos").performScrollTo().performClick()
        compose.onNodeWithText("Sí, eliminar definitivamente").performClick()

        assertEquals("La confirmación debe pedir el borrado una sola vez", 1, eliminaciones)
        assertEquals("La confirmación debe cerrar los ajustes", 1, cierres)
    }

    @Test
    fun confirmarBorraElSandboxConLaRutaDeProduccion() {
        assumeTrue(
            "Solo se ejecuta con -e borrado_e2e true",
            InstrumentationRegistry.getArguments().getString("borrado_e2e") == "true"
        )
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val marca = File(contexto.filesDir, "marca-borrado-e2e.txt")
        assertTrue("El host debe sembrar la marca antes del borrado", marca.exists())

        val contenedor = requireNotNull((contexto.applicationContext as AreteApp).contenedor)
        compose.setContent {
            Arete_SocialTheme {
                AjustesDePrueba(
                    onEliminarCuenta = {
                        CoroutineScope(Dispatchers.IO).launch {
                            contenedor.solicitarBorradoDatosLocales()
                        }
                    }
                )
            }
        }

        compose.onNodeWithText("Cuenta").performClick()
        compose.onNodeWithText("Eliminar cuenta y datos").performScrollTo().performClick()
        compose.onNodeWithText("Sí, eliminar definitivamente").performClick()

        // Si el borrado funciona, Android mata el proceso antes de llegar aquí.
        Thread.sleep(15_000)
        assertTrue(
            "Android no eliminó el sandbox tras confirmar el diálogo",
            !marca.exists()
        )
        throw AssertionError("Android mantuvo vivo el proceso pese a borrar los datos")
    }
}

@Composable
private fun AjustesDePrueba(
    onEliminarCuenta: () -> Unit,
    onDismiss: () -> Unit = {}
) {
    DialogoAjustesPerfil(
        nombre = "Prueba",
        onNombreCambia = {},
        descripcion = "",
        onDescripcionCambia = {},
        visibilidad = Visibilidad.VISIBLE,
        onVisibilidadCambia = {},
        perfilPrivado = false,
        onPerfilPrivadoCambia = {},
        compartirPorCercania = false,
        onCompartirPorCercaniaCambia = {},
        guardando = false,
        onGuardar = {},
        onEditarGustos = {},
        onCerrarSesion = onDismiss,
        onEliminarCuenta = onEliminarCuenta,
        onDismiss = onDismiss
    )
}
