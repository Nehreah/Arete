package com.renea.arete_social.gui.tamagotchi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.domain.util.duracionLegible
import com.renea.arete_social.feature.tamagotchi.logic.RequisitoSuper
import com.renea.arete_social.feature.tamagotchi.logic.momentoDespertar
import com.renea.arete_social.feature.tamagotchi.logic.progresoSuper
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * «Camino al Súper»: progreso limpio con las cinco estadísticas, la pista más útil
 * para avanzar y la hora a la que despertará Michi.
 */
@Composable
internal fun PetSuperPanel(pet: PetEntity) {
    val ahora by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000L)
            value = System.currentTimeMillis()
        }
    }
    val progreso = remember(pet, ahora) { pet.progresoSuper(ahora) }
    val despertar = remember(pet, ahora) { pet.momentoDespertar(ahora) }
    val scheme = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(RADIO_TARJETA)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(scheme.surface)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.35f), forma)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Camino al Súper",
                    color = scheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (progreso.activo) "Activo · ${duracionLegible(progreso.restanteMillis)}"
                    else "${progreso.cumplidos} de ${progreso.requisitos.size} metas cumplidas",
                    color = if (progreso.activo) PetPalette.NeonGold else scheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = if (progreso.activo) FontWeight.SemiBold else FontWeight.Normal
                )
            }
            if (progreso.activo) {
                PetPill("Súper", PetPalette.NeonGold)
            }
        }

        PetThinBar(
            progress = if (progreso.activo) 1f else progreso.cumplidos / progreso.requisitos.size.toFloat(),
            color = PetPalette.NeonGold
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            progreso.requisitos.forEach { ChipRequisito(it, Modifier.weight(1f)) }
        }

        val mensaje = if (progreso.activo) {
            "Mientras dure, ves los lugares y eventos públicos de tu zona regional, aunque estén lejos."
        } else progreso.pista
        if (mensaje != null) {
            Text(mensaje, color = scheme.onSurfaceVariant, fontSize = 12.5.sp, lineHeight = 18.sp)
        }

        if (despertar != null) {
            val hora = formatearHoraDespertar(despertar)
            Text(
                if (pet.isSleeping) "Despertará hacia las $hora." else "Si la duermes ahora, despertará hacia las $hora.",
                color = scheme.onSurfaceVariant.copy(alpha = 0.85f),
                fontSize = 12.sp
            )
        }
    }
}

private fun formatearHoraDespertar(despertar: Long): String = try {
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(despertar))
} catch (_: Exception) {
    ""
}

@Composable
private fun ChipRequisito(r: RequisitoSuper, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val color = if (r.cumplido) PetPalette.NeonGold else scheme.onSurfaceVariant
    val forma = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(forma)
            .background(if (r.cumplido) color.copy(alpha = 0.14f) else scheme.background)
            .border(0.75.dp, if (r.cumplido) color.copy(alpha = 0.55f) else scheme.outline.copy(alpha = 0.25f), forma)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(r.estadistica.titulo, color = scheme.onSurfaceVariant, fontSize = 10.sp, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text("${r.valor}", color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
