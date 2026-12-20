package com.renea.arete_social.gui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// Tema Aréte: modo claro/oscuro independiente del ciclo ambiental.
// La preferencia de sesión y la configuración de ventanas se conservan.

/**
 * Modo día/noche explícito. Cuando se pasa como argumento a [Arete_SocialTheme],
 * sobreescribe la preferencia del sistema operativo.
 * Persistencia en GestorSesionLocal.guardarModoTema() / obtenerModoTema().
 */
enum class ModoTema { CLARO, OSCURO }

/** Preferencia global de tema, guardada localmente y observable por Compose. */
object PreferenciaTemaApp {
    var modo by mutableStateOf<ModoTema?>(null)
        private set

    fun cargar() {
        modo = com.renea.arete_social.feature.auth.GestorSesionLocal.obtenerModoTema()
    }

    fun establecer(nuevoModo: ModoTema) {
        modo = nuevoModo
        com.renea.arete_social.feature.auth.GestorSesionLocal.guardarModoTema(nuevoModo)
    }
}

internal val AntiredDarkColorScheme = darkColorScheme(
    primary          = AntiredDarkPrimary,
    onPrimary        = AntiredDarkOnPrimary,
    primaryContainer = PixelUiTokens.DarkSelection,
    onPrimaryContainer = PixelUiTokens.DarkOnSelection,
    secondary        = PixelUiTokens.DarkSelection,
    onSecondary      = PixelUiTokens.DarkOnSelection,
    secondaryContainer = PixelUiTokens.DarkSelection,
    onSecondaryContainer = PixelUiTokens.DarkOnSelection,
    tertiary = AntiredDarkPrimaryStrong,
    onTertiary = AntiredDarkOnPrimary,
    tertiaryContainer = PixelUiTokens.DarkSurfaceVariant,
    onTertiaryContainer = AntiredDarkOnBackground,
    background       = AntiredDarkBackground,
    onBackground     = AntiredDarkOnBackground,
    surface          = AntiredDarkSurface,
    onSurface        = AntiredDarkOnBackground,
    onSurfaceVariant = AntiredDarkOnSurfaceMuted,
    surfaceVariant   = PixelUiTokens.DarkSurfaceVariant,
    surfaceTint      = AntiredDarkPrimary,
    outline          = AntiredDarkSurfaceBorder,
    outlineVariant   = PixelUiTokens.DarkOutlineVariant,
    inverseSurface   = PixelUiTokens.LightSurface,
    inverseOnSurface = PixelUiTokens.LightText,
    inversePrimary   = PixelUiTokens.LightPrimary,
    errorContainer   = Color(0xFF4A171B),
    onErrorContainer = AntiredDarkError,
    error            = AntiredDarkError,
    onError          = Color(0xFF690005),
)

internal val AntiredLightColorScheme = lightColorScheme(
    primary          = AntiredLightPrimary,
    onPrimary        = AntiredLightOnPrimary,
    primaryContainer = PixelUiTokens.LightSelection,
    onPrimaryContainer = PixelUiTokens.LightOnSelection,
    secondary        = PixelUiTokens.LightSelection,
    onSecondary      = PixelUiTokens.LightOnSelection,
    secondaryContainer = PixelUiTokens.LightSelection,
    onSecondaryContainer = PixelUiTokens.LightOnSelection,
    tertiary = AntiredLightPrimaryStrong,
    onTertiary = AntiredLightOnPrimary,
    tertiaryContainer = PixelUiTokens.LightSurfaceVariant,
    onTertiaryContainer = AntiredLightOnBackground,
    background       = AntiredLightBackground,
    onBackground     = AntiredLightOnBackground,
    surface          = AntiredLightSurface,
    onSurface        = AntiredLightOnBackground,
    onSurfaceVariant = AntiredLightOnSurfaceMuted,
    surfaceVariant   = PixelUiTokens.LightSurfaceVariant,
    surfaceTint      = AntiredLightPrimary,
    outline          = AntiredLightSurfaceBorder,
    outlineVariant   = PixelUiTokens.LightOutlineVariant,
    inverseSurface   = PixelUiTokens.DarkSurface,
    inverseOnSurface = PixelUiTokens.DarkText,
    inversePrimary   = PixelUiTokens.DarkPrimary,
    errorContainer   = Color(0xFFFDE8E7),
    onErrorContainer = AntiredLightError,
    error            = AntiredLightError,
    onError          = Color.White,
)

@Composable
fun Arete_SocialTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    modoTema: ModoTema? = null,
    content: @Composable () -> Unit
) {
    val esOscuro = when {
        modoTema != null -> modoTema == ModoTema.OSCURO
        else -> darkTheme
    }

    val colorScheme = if (esOscuro) AntiredDarkColorScheme else AntiredLightColorScheme
    val radarColors = if (esOscuro) RadarNightColors else RadarDayColors
    val cicloDiaState = rememberCicloDia()

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !esOscuro
                insetsController.isAppearanceLightNavigationBars = !esOscuro
            }
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalRadarColors provides radarColors,
        LocalCicloDia provides cicloDiaState.value
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AreteShapes,
            content = content
        )
    }
}

