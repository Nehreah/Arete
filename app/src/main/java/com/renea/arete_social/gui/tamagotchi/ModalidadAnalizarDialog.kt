package com.renea.arete_social.gui.tamagotchi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.gui.tamagotchi.theme.FormaTarjetaMichi
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import com.renea.arete_social.gui.theme.RadarOutlinedButton

/**
 * Selector de modalidad de ANALIZAR como hoja inferior limpia:
 * dos tarjetas amplias («Desinfectar» automático y «Desfragmentar» con Ahorcado de Michi) y Cancelar.
 * El contenido se desplaza para adaptarse a pantallas pequeñas.
 * Targets de ≥ 88 dp de alto y rol de botón para lectores de pantalla.
 */
@Composable
fun ModalidadAnalizarDialog(selector: SelectorAnalizar, nombreMascota: String) {
    if (!selector.abierto) return
    PetBottomSheet(
        titulo = "¿Cómo quieres analizar?",
        subtitulo = "Elige cómo analizar a $nombreMascota ahora",
        onDismiss = selector::cancelar
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TarjetaAnalizar(
                titulo = "Desinfectar",
                detalle = "$nombreMascota se limpia automáticamente, como siempre.",
                acento = PetPalette.Hygiene,
                onClick = selector::elegirDesinfectar
            ) { PetIcons.Clean(Modifier.size(20.dp), PetPalette.Hygiene) }

            TarjetaAnalizar(
                titulo = "Desfragmentar",
                detalle = "Adivina la palabra en Ahorcado de Michi. Si la completas de verdad, cuenta como analizar.",
                acento = MaterialTheme.colorScheme.secondary,
                onClick = selector::elegirDesfragmentar
            ) { PetIcons.Spark(Modifier.size(20.dp), MaterialTheme.colorScheme.secondary) }

            RadarOutlinedButton("Cancelar", onClick = selector::cancelar, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun TarjetaAnalizar(
    titulo: String,
    detalle: String,
    acento: Color,
    onClick: () -> Unit,
    icono: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val forma = FormaTarjetaMichi
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 88.dp)
            .clip(forma)
            .background(scheme.background)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.45f), forma)
            .semantics { contentDescription = "$titulo. $detalle" }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icono()
        Spacer(Modifier.width(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(titulo, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = acento)
            Text(detalle, fontSize = 13.sp, color = scheme.onSurfaceVariant, lineHeight = 18.sp)
        }
    }
}
