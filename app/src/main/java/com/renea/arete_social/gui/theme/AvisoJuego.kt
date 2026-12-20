package com.renea.arete_social.gui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
internal fun AvisoJuego(fondo: Color, borde: Color, contenido: @Composable () -> Unit) {
    val forma = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(fondo)
            .border(1.dp, borde, forma)
            .padding(12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        contenido()
    }
}
