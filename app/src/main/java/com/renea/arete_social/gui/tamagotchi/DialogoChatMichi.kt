package com.renea.arete_social.gui.tamagotchi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.tamagotchi.mensajes.MensajeMichiLocal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Buzón de notas de Michi (solo lectura), presentado como hoja inferior limpia.
 * Michi deposita aquí todos sus avisos y mensajes históricos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DialogoChatMichi(
    nombreMascota: String,
    mensajes: List<MensajeMichiLocal>,
    onCerrar: () -> Unit
) {
    val colores = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onCerrar,
        sheetState = sheetState,
        containerColor = colores.surface,
        contentColor = colores.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .fillMaxWidth()
                .heightIn(min = 260.dp, max = 520.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Cabecera limpia
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(colores.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        PetIcons.Chat(Modifier.size(18.dp), colores.primary)
                    }
                    Column {
                        Text(
                            text = "Notas de $nombreMascota",
                            color = colores.onSurface,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Avisos automáticos sobre lo que ve y siente (solo lectura)",
                            color = colores.onSurfaceVariant,
                            fontSize = 11.5.sp
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onCerrar),
                    contentAlignment = Alignment.Center
                ) {
                    PetIcons.Close(Modifier.size(16.dp), colores.onSurfaceVariant)
                }
            }

            if (mensajes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PetIcons.Chat(Modifier.size(32.dp), colores.onSurfaceVariant.copy(alpha = 0.5f))
                        Text(
                            text = "Aún no hay notas de $nombreMascota",
                            color = colores.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Cuando detecte amigos, planes o lecturas de obras, aparecerán aquí.",
                            color = colores.onSurfaceVariant,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(mensajes, key = { it.id }) { msg ->
                        TarjetaBurbujaMensajeMichi(msg = msg)
                    }
                }
            }
        }
    }
}

private fun formatearHoraMichi(timestamp: Long): String = try {
    SimpleDateFormat("h:mm a · d MMM", Locale.getDefault()).format(Date(timestamp))
} catch (_: Exception) {
    ""
}

@Composable
private fun TarjetaBurbujaMensajeMichi(msg: MensajeMichiLocal) {
    val colores = MaterialTheme.colorScheme
    val horaTexto = formatearHoraMichi(msg.timestamp)
    val forma = RoundedCornerShape(14.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(colores.background)
            .border(0.5.dp, colores.outline.copy(alpha = 0.28f), forma)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(colores.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Text(msg.tipo.icono, fontSize = 13.sp)
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = msg.texto,
                color = colores.onSurface,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            Text(
                text = horaTexto,
                color = colores.onSurfaceVariant.copy(alpha = 0.75f),
                fontSize = 10.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
