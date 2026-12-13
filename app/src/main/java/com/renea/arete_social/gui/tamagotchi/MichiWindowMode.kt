package com.renea.arete_social.gui.tamagotchi

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

internal tailrec fun Context.hostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.hostActivity()
    else -> null
}

/** Una única sesión por host: captura el estado original una vez, no en cada giro. */
private class MichiWindowSession(private val activity: Activity) {
    private val previousOrientation = activity.requestedOrientation
    private val decor = activity.window.decorView
    private val previousInsets = ViewCompat.getRootWindowInsets(decor)
    private val statusVisible = previousInsets?.isVisible(WindowInsetsCompat.Type.statusBars()) ?: true
    private val navigationVisible = previousInsets?.isVisible(WindowInsetsCompat.Type.navigationBars()) ?: true
    private val controller = WindowCompat.getInsetsController(activity.window, decor)
    private val previousBehavior = controller.systemBarsBehavior
    private var lastLandscape: Boolean? = null

    fun apply(mode: MichiOrientationMode) {
        val landscape = mode == MichiOrientationMode.HABITAT_LANDSCAPE
        if (lastLandscape == landscape) return
        lastLandscape = landscape
        val orientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if (activity.requestedOrientation != orientation) {
            if (com.renea.arete_social.BuildConfig.DEBUG) android.util.Log.d("MichiOrientation", "request=$orientation mode=$mode")
            activity.requestedOrientation = orientation
        }
        if (landscape) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else restoreBars()
    }

    private fun restoreBars() {
        controller.systemBarsBehavior = previousBehavior
        if (statusVisible) controller.show(WindowInsetsCompat.Type.statusBars()) else controller.hide(WindowInsetsCompat.Type.statusBars())
        if (navigationVisible) controller.show(WindowInsetsCompat.Type.navigationBars()) else controller.hide(WindowInsetsCompat.Type.navigationBars())
    }

    fun restore() {
        restoreBars()
        if (activity.requestedOrientation != previousOrientation) activity.requestedOrientation = previousOrientation
    }
}

/** MapaScreen es el único propietario de requestedOrientation y barras. */
@Composable
internal fun MichiWindowMode(mode: MichiOrientationMode) {
    val activity = LocalContext.current.hostActivity()
    val session = remember(activity) { activity?.let { MichiWindowSession(it) } }
    DisposableEffect(session) { onDispose { session?.restore() } }
    SideEffect { session?.apply(mode) }
}

/** Espera la configuración efectiva, no un retardo fijo. El límite solo cubre
 * fabricantes/ventanas que ignoran la orientación solicitada. */
@Composable
internal fun MichiOrientationReady(mode: MichiOrientationMode, enabled: Boolean = true): Boolean {
    val configuration = LocalConfiguration.current
    val activity = LocalContext.current.hostActivity()
    val expected = if (mode == MichiOrientationMode.HABITAT_LANDSCAPE)
        Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
    val matches = configuration.orientation == expected
    val adaptive = configuration.smallestScreenWidthDp >= 600 || activity?.isInMultiWindowMode == true
    var fallback by remember(mode, enabled, matches, adaptive) { mutableStateOf(false) }
    LaunchedEffect(mode, enabled, matches, adaptive) {
        if (enabled && !matches && !adaptive) {
            delay(1500)
            fallback = true
        }
    }
    return enabled && (matches || adaptive || fallback || activity == null)
}

/** Cubierta durante la rotación: conserva la composición y consume gestos. */
@Composable
internal fun MichiRotationCover(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .semantics { contentDescription = "Ajustando orientación" }
        .pointerInput(Unit) {
            awaitEachGesture {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }, contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

/** Si Android ignora el giro, centra el juego en una columna sin estirar el tablero. */
@Composable
internal fun MichiPortraitGameFrame(background: Color, content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(background), contentAlignment = Alignment.Center) {
        val landscape = maxWidth > maxHeight
        val width = if (landscape) minOf(maxWidth, maxOf(320.dp, maxHeight * 0.68f)) else maxWidth
        Box(Modifier.widthIn(max = width).fillMaxSize(), content = content)
    }
}
