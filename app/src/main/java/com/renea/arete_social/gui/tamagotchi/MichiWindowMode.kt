package com.renea.arete_social.gui.tamagotchi

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

internal tailrec fun Context.hostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.hostActivity()
    else -> null
}

/** Solo la pestaña propia de Michi controla la ventana; al salir restaura el estado previo. */
@Composable
internal fun MichiWindowMode(active: Boolean) {
    val activity = LocalContext.current.hostActivity()
    DisposableEffect(activity, active) {
        if (!active || activity == null) {
            onDispose { }
        } else {
            val previousOrientation = activity.requestedOrientation
            val decor = activity.window.decorView
            val previousInsets = ViewCompat.getRootWindowInsets(decor)
            val types = WindowInsetsCompat.Type.systemBars()
            val statusVisible = previousInsets?.isVisible(WindowInsetsCompat.Type.statusBars()) ?: true
            val navigationVisible = previousInsets?.isVisible(WindowInsetsCompat.Type.navigationBars()) ?: true
            val controller = WindowCompat.getInsetsController(activity.window, decor)
            val previousBehavior = controller.systemBarsBehavior
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(types)
            onDispose {
                controller.systemBarsBehavior = previousBehavior
                if (statusVisible) controller.show(WindowInsetsCompat.Type.statusBars()) else controller.hide(WindowInsetsCompat.Type.statusBars())
                if (navigationVisible) controller.show(WindowInsetsCompat.Type.navigationBars()) else controller.hide(WindowInsetsCompat.Type.navigationBars())
                activity.requestedOrientation = previousOrientation
            }
        }
    }
}
