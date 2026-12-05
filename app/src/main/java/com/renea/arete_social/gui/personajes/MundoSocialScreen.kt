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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.personajes.data.RepositorioPersonajesLocal
import com.renea.arete_social.feature.personajes.logic.GestorEventosMundo
import com.renea.arete_social.feature.personajes.logic.GestorLogrosSociales
import com.renea.arete_social.feature.personajes.model.Relacion
import com.renea.arete_social.feature.personajes.model.ambiente.CatalogoAmbientes
import com.renea.arete_social.feature.personajes.model.ambiente.TipoAmbiente
import com.renea.arete_social.feature.personajes.model.logros.LogroSocial
import com.renea.arete_social.gui.tamagotchi.PetIcons
import com.renea.arete_social.gui.tamagotchi.PetPill
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import com.renea.arete_social.gui.theme.AreteDimens
import com.renea.arete_social.gui.theme.RadarScaffold

/**
 * Pantalla completa del Mundo Social (se mantiene como entrada compatible si se abre aislada).
 */
@Composable
fun MundoSocialScreen(
    onVolver: () -> Unit,
    onAbrirCasa: () -> Unit,
    onAbrirVisitas: () -> Unit,
    onAbrirAmbiente: () -> Unit
) {
    RadarScaffold(
        titulo = "Espacios",
        onAtras = onVolver
    ) {
        MundoSocialContent(
            objetosEnCasa = null,
            onAbrirCasa = onAbrirCasa,
            onAbrirVisitas = onAbrirVisitas,
            onAbrirAmbiente = { onAbrirAmbiente() },
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Contenido unificado y minimalista de Espacios (Mundo Social) embebible en PetScreen
 * o en una pantalla dedicada. Respeta el tema Claro/Oscuro de Aréte.
 */
@Composable
fun MundoSocialContent(
    objetosEnCasa: Int?,
    onAbrirCasa: () -> Unit,
    onAbrirVisitas: () -> Unit,
    onAbrirAmbiente: (TipoAmbiente) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current.applicationContext
    val repo = remember(context) { RepositorioPersonajesLocal(context) }
    val gestorLogros = remember(context, repo) { GestorLogrosSociales(context = context, repoPersonajes = repo) }

    val eventoActivo = remember { GestorEventosMundo.eventoActivo() }
    val logros = remember { gestorLogros.evaluarLogros() }
    val relaciones = remember { repo.obtenerRelaciones() }
    val scheme = MaterialTheme.colorScheme

    LazyColumn(
        modifier = modifier.background(scheme.background),
        contentPadding = PaddingValues(horizontal = AreteDimens.space4, vertical = AreteDimens.space3),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Accesos principales: Mi Casa y Visitas ──────────────────────────
        item {
            SeccionTitulo("Espacios personales")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TarjetaEspacio(
                    titulo = "Mi Casa",
                    subtitulo = if (objetosEnCasa != null) "$objetosEnCasa muebles" else "Decorar y convivir",
                    acento = PetPalette.Energy,
                    modifier = Modifier.weight(1f),
                    onClick = onAbrirCasa
                ) { PetIcons.Home(Modifier.size(20.dp), PetPalette.Energy) }

                TarjetaEspacio(
                    titulo = "Visitas",
                    subtitulo = if (relaciones.isEmpty()) "Recuerdos" else "${relaciones.size} amigos",
                    acento = scheme.primary,
                    modifier = Modifier.weight(1f),
                    onClick = onAbrirVisitas
                ) { PetIcons.Paw(Modifier.size(20.dp), scheme.primary) }
            }
        }

        // ── Ambientes Compartidos (Parque · Gimnasio · Cafetería) ───────────
        item {
            SeccionTitulo("Ambientes compartidos")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CatalogoAmbientes.TODOS.forEach { amb ->
                    val etiquetaCorta = when (amb.tipo) {
                        TipoAmbiente.PARQUE -> "Parque"
                        TipoAmbiente.GIMNASIO -> "Gimnasio"
                        TipoAmbiente.CAFETERIA -> "Cafetería"
                    }
                    val acento = when (amb.tipo) {
                        TipoAmbiente.PARQUE -> PetPalette.Health
                        TipoAmbiente.GIMNASIO -> PetPalette.Hunger
                        TipoAmbiente.CAFETERIA -> PetPalette.Mood
                    }
                    ChipAmbienteDirecto(
                        titulo = etiquetaCorta,
                        aforo = "Aforo ${amb.aforoMaximo}",
                        acento = acento,
                        modifier = Modifier.weight(1f),
                        onClick = { onAbrirAmbiente(amb.tipo) }
                    )
                }
            }
        }

        // ── Evento Mundial Activo ───────────────────────────────────────────
        item {
            val forma = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(forma)
                    .background(scheme.surface)
                    .border(0.75.dp, scheme.primary.copy(alpha = 0.35f), forma)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PetPill("Evento activo", scheme.primary) {
                        PetIcons.Spark(Modifier.size(11.dp), scheme.primary)
                    }
                    Text(
                        text = "+${((eventoActivo.multiplicadorConfianza - 1f) * 100).toInt()}% confianza",
                        color = PetPalette.Health,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = eventoActivo.titulo,
                    color = scheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = eventoActivo.descripcion,
                    color = scheme.onSurfaceVariant,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp
                )
            }
        }

        // ── Vitrina de Logros Sociales ──────────────────────────────────────
        item {
            val desbloqueados = logros.count { it.desbloqueado }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SeccionTitulo("Logros sociales")
                Text(
                    text = "$desbloqueados de ${logros.size}",
                    color = scheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(logros) { logro -> TarjetaLogroMinimal(logro) }
            }
        }

        // ── Vínculos Sociales ───────────────────────────────────────────────
        item {
            SeccionTitulo("Vínculos (${relaciones.size})")
            Spacer(Modifier.height(8.dp))
            if (relaciones.isEmpty()) {
                val forma = RoundedCornerShape(14.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(forma)
                        .background(scheme.surface)
                        .border(0.75.dp, scheme.outline.copy(alpha = 0.25f), forma)
                        .padding(14.dp)
                ) {
                    Text(
                        text = "Aún no tienes vínculos sociales. Visita amigos o comparte tiempo en un ambiente para forjar amistades.",
                        color = scheme.onSurfaceVariant,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    relaciones.forEach { rel -> TarjetaVinculoAmigo(rel) }
                }
            }
        }
    }
}

@Composable
private fun SeccionTitulo(texto: String) {
    Text(
        text = texto,
        color = MaterialTheme.colorScheme.onBackground,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun TarjetaEspacio(
    titulo: String,
    subtitulo: String,
    acento: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    icono: @Composable () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .clip(forma)
            .background(scheme.surface)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.3f), forma)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(acento.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            icono()
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(titulo, color = scheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                subtitulo,
                color = scheme.onSurfaceVariant,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ChipAmbienteDirecto(
    titulo: String,
    aforo: String,
    acento: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(forma)
            .background(scheme.surface)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.3f), forma)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(acento.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            PetIcons.Park(Modifier.size(16.dp), acento)
        }
        Text(titulo, color = scheme.onSurface, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(aforo, color = scheme.onSurfaceVariant, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable
private fun TarjetaLogroMinimal(logro: LogroSocial) {
    val scheme = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(14.dp)
    val borde = if (logro.desbloqueado) PetPalette.NeonGold.copy(alpha = 0.55f) else scheme.outline.copy(alpha = 0.25f)

    Column(
        modifier = Modifier
            .width(134.dp)
            .clip(forma)
            .background(scheme.surface)
            .border(0.75.dp, borde, forma)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(
                    if (logro.desbloqueado) PetPalette.NeonGold.copy(alpha = 0.16f)
                    else scheme.outline.copy(alpha = 0.12f)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (logro.desbloqueado) {
                PetIcons.Trophy(Modifier.size(18.dp), PetPalette.NeonGold)
            } else {
                PetIcons.Lock(Modifier.size(16.dp), scheme.onSurfaceVariant)
            }
        }
        Text(
            text = logro.titulo,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (logro.desbloqueado) scheme.onSurface else scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = logro.descripcion,
            fontSize = 10.sp,
            color = scheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 13.sp
        )
    }
}

@Composable
private fun TarjetaVinculoAmigo(relacion: Relacion) {
    val scheme = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(scheme.surface)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.25f), forma)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = relacion.nombreOtro,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface
            )
            Text(
                text = "${relacion.nivelVinculo.titulo} · ${relacion.confianza} pts de confianza",
                fontSize = 11.5.sp,
                color = PetPalette.Health
            )
        }
        Text(
            text = "${relacion.interaccionesTotales} actividades",
            fontSize = 11.sp,
            color = scheme.onSurfaceVariant
        )
    }
}
