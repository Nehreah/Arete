package com.renea.arete_social.gui.tamagotchi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.tamagotchi.logic.nombreMascotaValido
import com.renea.arete_social.feature.tamagotchi.model.FoodType
import com.renea.arete_social.feature.tamagotchi.model.PetBalance
import com.renea.arete_social.gui.tamagotchi.theme.FormaTarjetaMichi
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import com.renea.arete_social.gui.theme.RadarButton
import com.renea.arete_social.gui.theme.RadarOutlinedButton
import com.renea.arete_social.gui.theme.RadarTextField

/** Hoja inferior común para los flujos de Michi: limpia, redondeada y cómoda con una mano. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PetBottomSheet(
    titulo: String,
    subtitulo: String,
    onDismiss: () -> Unit,
    contenido: @Composable () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scheme = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = scheme.surface,
        contentColor = scheme.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(titulo, color = scheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(subtitulo, color = scheme.onSurfaceVariant, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            contenido()
        }
    }
}

/** Elegir qué darle de comer: Croquetas de datos, Ración solar (si hay) o jugar Miau Snake. */
@Composable
fun FoodSelectorDialog(
    chispasDisponibles: Int,
    onSelectFood: (FoodType) -> Unit,
    onSelectSnake: () -> Unit,
    onDismiss: () -> Unit
) {
    PetBottomSheet("¿Qué le das de comer?", "Elige una opción para tu compañero", onDismiss) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FoodType.entries.forEach { food ->
                val usable = !food.costsSpark || chispasDisponibles > 0
                FoodRow(food, chispasDisponibles, usable) { onSelectFood(food) }
            }
            SnakeFoodRow(onClick = onSelectSnake)
            Spacer(Modifier.height(2.dp))
            RadarOutlinedButton("Cancelar", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun SnakeFoodRow(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val forma = FormaTarjetaMichi
    val acento = scheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(scheme.background)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.4f), forma)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(acento.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            PetIcons.Train(Modifier.size(20.dp), acento)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Miau Snake", color = scheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Tú controlas la partida. Si la juegas de verdad, alimenta igual que una porción de croquetas de datos.",
                color = scheme.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Minijuego · Gratis",
                color = acento,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun FoodRow(food: FoodType, chispas: Int, usable: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val forma = FormaTarjetaMichi
    val alfa = if (usable) 1f else 0.5f
    val acento = if (food.costsSpark) PetPalette.Mood else PetPalette.Hunger
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(scheme.background)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.4f), forma)
            .clickable(enabled = usable, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(acento.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            if (food.costsSpark) PetIcons.Solar(Modifier.size(20.dp), acento)
            else PetIcons.Feed(Modifier.size(20.dp), acento)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(food.title, color = scheme.onSurface.copy(alpha = alfa), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(food.desc, color = scheme.onSurfaceVariant.copy(alpha = alfa), fontSize = 12.sp, lineHeight = 16.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (food.costsSpark) {
                    if (chispas > 0) "Consume 1 ración solar · tienes $chispas" else "Sin raciones solares: consíguelas con amigos"
                } else "Gratis",
                color = if (food.costsSpark) PetPalette.Mood.copy(alpha = alfa) else scheme.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** Cambiar el nombre de la mascota. */
@Composable
fun RenombrarMascotaDialog(
    nombreActual: String,
    onGuardar: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var texto by rememberSaveable { mutableStateOf(nombreActual) }
    val valido = nombreMascotaValido(texto) != null
    PetBottomSheet("Cambiar nombre", "Hasta ${PetBalance.NAME_MAX_LENGTH} letras", onDismiss) {
        RadarTextField(
            valor = texto,
            onValorCambia = { texto = it.take(PetBalance.NAME_MAX_LENGTH) },
            etiqueta = "Nombre",
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
        RadarButton(
            texto = "Guardar",
            onClick = { onGuardar(texto) },
            habilitado = valido,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        RadarOutlinedButton("Cancelar", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }
}

/** Publicar, actualizar o borrar el estado breve visible en el mapa durante 24 horas. */
@Composable
internal fun EstadoPublicoMichiSheet(
    estadoInicial: String,
    onGuardar: (String) -> Unit,
    onBorrar: () -> Unit,
    onDismiss: () -> Unit
) {
    var texto by rememberSaveable(estadoInicial) { mutableStateOf(estadoInicial) }
    PetBottomSheet(
        titulo = "Estado en el mapa",
        subtitulo = "Visible para quienes te rodean durante 24 horas",
        onDismiss = onDismiss
    ) {
        OutlinedTextField(
            value = texto,
            onValueChange = { texto = it.take(60) },
            label = { Text("¿Qué quieres contar?") },
            supportingText = { Text("${texto.length}/60 caracteres") },
            singleLine = false,
            maxLines = 3,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(14.dp))
        RadarButton(
            texto = "Publicar estado",
            onClick = { onGuardar(texto) },
            habilitado = texto.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        )
        if (estadoInicial.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            RadarOutlinedButton(
                texto = "Borrar estado actual",
                onClick = onBorrar,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Resumen que aparece cuando la mascota llega al 100 % de energía. */
@Composable
fun PetReportDialog(report: String, onDismiss: () -> Unit) {
    PetBottomSheet("Resumen de tu mascota", "Lo que hay cerca de ti", onDismiss) {
        Text(report, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(18.dp))
        RadarButton("¡Entendido!", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
    }
}
