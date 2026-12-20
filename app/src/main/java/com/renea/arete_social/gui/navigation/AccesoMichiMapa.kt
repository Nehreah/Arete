package com.renea.arete_social.gui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.gui.theme.PixelArtImage
import com.renea.arete_social.gui.theme.PixelUiArt

/** Acceso a la mascota propia. El rostro es un recurso de marca, no un avatar de usuario. */
@Composable
internal fun AccesoMichiMapa(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    val shape = RoundedCornerShape(20.dp)
    val borderBrush = androidx.compose.ui.graphics.Brush.linearGradient(
        listOf(neon.neonRed, neon.accent)
    )
    Surface(
        modifier = modifier.clip(shape).clickable(role = Role.Button, onClickLabel = "Abrir Michi", onClick = onClick),
        shape = shape,
        color = if (neon.isDark) neon.surfaceDeep.copy(alpha = 0.95f) else scheme.surface,
        shadowElevation = 8.dp,
        border = androidx.compose.foundation.BorderStroke(1.5.dp, borderBrush)
    ) {
        Column(
            modifier = Modifier.widthIn(min = 64.dp).padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PixelArtImage(
                resource = PixelUiArt.michiRostroMarca,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(44.dp).clip(CircleShape)
                    .background(if (neon.isDark) neon.background else scheme.primaryContainer)
                    .border(1.5.dp, neon.neonRed.copy(alpha = 0.75f), CircleShape)
                    .padding(2.dp)
            )
            Text("Aréte", color = neon.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("ALPHA", color = neon.neonRed, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}
