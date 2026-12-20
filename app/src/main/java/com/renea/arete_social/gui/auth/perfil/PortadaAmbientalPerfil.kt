package com.renea.arete_social.gui.auth.perfil

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.renea.arete_social.gui.theme.AmbienteAssets
import com.renea.arete_social.gui.theme.LocalCicloDia
import com.renea.arete_social.gui.theme.PixelArtImage
import com.renea.arete_social.gui.theme.PixelUiArt
import com.renea.arete_social.gui.theme.PixelUiTokens

/** Default artwork only; never replaces a user-selected cover. */
@Composable
internal fun PortadaAmbientalPerfil(modifier: Modifier = Modifier) {
    Box(modifier) {
        PixelArtImage(AmbienteAssets.bannerPerfil(LocalCicloDia.current), Modifier.fillMaxSize())
        PixelArtImage(PixelUiArt.michiOriginal,
            Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).size(106.dp), ContentScale.Fit)
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            0f to PixelUiTokens.HeaderShade.copy(alpha = .88f),
            .60f to PixelUiTokens.HeaderShade.copy(alpha = .78f),
            1f to Color.Transparent
        )))
    }
}
