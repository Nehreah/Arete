package com.renea.arete_social.gui.auth

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.renea.arete_social.gui.theme.PixelArtImage
import com.renea.arete_social.gui.theme.PixelUiArt
import com.renea.arete_social.gui.theme.pixelCorners

/** Marca decorativa; no representa la identidad ni el estado de la mascota del usuario. */
@Composable
internal fun AreteAuthArt(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    val scheme = MaterialTheme.colorScheme
    Box(modifier.size(88.dp).clip(shape).background(scheme.primaryContainer)
        .border(1.dp, scheme.outlineVariant, shape)
        .pixelCorners(scheme.primary.copy(alpha = 0.32f)), contentAlignment = Alignment.Center) {
        PixelArtImage(PixelUiArt.michiOriginal, Modifier.size(68.dp), ContentScale.Fit)
    }
}
