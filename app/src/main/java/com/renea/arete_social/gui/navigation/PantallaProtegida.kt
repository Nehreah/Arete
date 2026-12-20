package com.renea.arete_social.gui.navigation

import android.app.Activity
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * Activa FLAG_SECURE mientras esta pantalla está en composición.
 *
 * Se usa solo en destinos con material sensible (por ejemplo, la frase semilla
 * de 12 palabras de Identidad): bloquea capturas de pantalla, grabación y la
 * vista previa en la lista de apps recientes. Al salir del destino se retira el
 * flag para que el resto de la app sí se pueda capturar.
 *
 * SEC-02: la protección es por pantalla, no global desde MainActivity.
 */
@Composable
fun PantallaProtegida() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
