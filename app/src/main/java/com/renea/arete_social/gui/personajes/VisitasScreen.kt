package com.renea.arete_social.gui.personajes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.personajes.model.Recuerdo
import com.renea.arete_social.feature.personajes.model.Relacion
import com.renea.arete_social.gui.tamagotchi.PetIcons
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import com.renea.arete_social.gui.theme.AreteDimens
import com.renea.arete_social.gui.theme.RadarScaffold
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pantalla del centro de visitas y libro de recuerdos entre personajes.
 * Adaptada al sistema de diseño minimalista y tema Claro/Oscuro de Aréte.
 */
@Composable
fun VisitasScreen(
    amigosIds: List<String>,
    relaciones: List<Relacion>,
    recuerdos: List<Recuerdo>,
    onSolicitarVisita: (String) -> Unit,
    onRegresar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme

    RadarScaffold(
        titulo = "Visitas y recuerdos",
        onAtras = onRegresar,
        modifier = modifier
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(scheme.background),
            contentPadding = PaddingValues(horizontal = AreteDimens.space4, vertical = AreteDimens.space3),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "Amistades disponibles (${amigosIds.size})",
                    color = scheme.onBackground,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (amigosIds.isEmpty()) {
                item {
                    EmptyInfoBox("Aún no tienes amistades agregadas. Agrega amigos para visitar sus casas.")
                }
            } else {
                items(amigosIds) { amigoId ->
                    val rel = relaciones.find { it.otroOwnerId == amigoId }
                    AmigoVisitaCard(
                        amigoId = amigoId,
                        relacion = rel,
                        onVisitar = { onSolicitarVisita(amigoId) }
                    )
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Libro de recuerdos (${recuerdos.size})",
                    color = scheme.onBackground,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (recuerdos.isEmpty()) {
                item {
                    EmptyInfoBox("Tus visitas generarán recuerdos firmados que aparecerán aquí.")
                }
            } else {
                items(recuerdos) { recuerdo ->
                    RecuerdoItemCard(recuerdo = recuerdo)
                }
            }
        }
    }
}

@Composable
private fun EmptyInfoBox(texto: String) {
    val scheme = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(scheme.surface)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.28f), forma)
            .padding(14.dp)
    ) {
        Text(text = texto, color = scheme.onSurfaceVariant, fontSize = 12.5.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun AmigoVisitaCard(
    amigoId: String,
    relacion: Relacion?,
    onVisitar: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(scheme.surface)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.28f), forma)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(scheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                PetIcons.Paw(Modifier.size(16.dp), scheme.primary)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = relacion?.nombreOtro ?: "Amigo ${amigoId.take(8)}",
                    color = scheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${relacion?.nivelVinculo?.titulo ?: "Conocido"} · ${relacion?.confianza ?: 0} pts",
                    color = scheme.onSurfaceVariant,
                    fontSize = 11.5.sp
                )
            }
        }

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(scheme.primary)
                .clickable(role = Role.Button, onClick = onVisitar)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            PetIcons.Home(Modifier.size(14.dp), scheme.onPrimary)
            Text("Visitar", fontSize = 12.sp, color = scheme.onPrimary, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun RecuerdoItemCard(recuerdo: Recuerdo) {
    val scheme = MaterialTheme.colorScheme
    val formatoFecha = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
    val fechaStr = formatoFecha.format(Date(recuerdo.fechaMillis))
    val forma = RoundedCornerShape(14.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(scheme.surface)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.28f), forma)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = recuerdo.tipo.titulo,
                color = scheme.primary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = fechaStr,
                color = scheme.onSurfaceVariant,
                fontSize = 10.5.sp
            )
        }
        Text(
            text = recuerdo.textoCorto,
            color = scheme.onSurface,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${recuerdo.lugar} · Con ${recuerdo.conQuienNombre}",
                color = scheme.onSurfaceVariant,
                fontSize = 11.sp
            )
            if (recuerdo.firmaMutua != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PetIcons.Lock(Modifier.size(11.dp), PetPalette.Health)
                    Text(
                        text = "Sellado",
                        color = PetPalette.Health,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
