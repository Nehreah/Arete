package com.renea.arete_social.gui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

/** Selector tipo píldora para sub-pestañas dentro de una sección del perfil. */
@Composable
fun SelectorPildoras(
    opciones: List<String>,
    seleccion: Int,
    onSeleccion: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val neon = LocalAreteNeonColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(if (neon.isDark) neon.surfaceDeep else MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, neon.borderSubtle, RoundedCornerShape(24.dp))
            .selectableGroup()
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        opciones.forEachIndexed { index, titulo ->
            val activa = seleccion == index
            val tabMod = when {
                activa && neon.isDark -> Modifier
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(neon.neonRedFill, neon.accent)))
                    .border(1.dp, neon.neonRed.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
                activa -> Modifier.background(MaterialTheme.colorScheme.primary)
                else -> Modifier
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .then(tabMod)
                    .heightIn(min = AreteDimens.touchMinimum)
                    .selectable(selected = activa, role = Role.Tab) { onSeleccion(index) }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = titulo,
                    color = if (activa) neon.textOnRed else neon.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** Estado vacío con el mismo aspecto en todas las secciones sociales. */
@Composable
fun EstadoVacioSocial(icono: String, titulo: String, subtitulo: String, modifier: Modifier = Modifier) {
    val neon = LocalAreteNeonColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(neon.surfaceDeep)
            .border(1.dp, rememberNeonBorderBrush(neon = neon, active = neon.isDark), RoundedCornerShape(20.dp))
            .pixelCorners(neon.accent.copy(alpha = 0.35f))
            .padding(horizontal = 18.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(icono, fontSize = 30.sp)
            Spacer(Modifier.height(8.dp))
            Text(titulo, color = neon.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text(subtitulo, color = neon.textSecondary, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
        }
    }
}

/** Botón de acción en forma de píldora; [destacado] = relleno, si no = contorno. */
@Composable
fun BotonPildora(
    texto: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    habilitado: Boolean = true,
    destacado: Boolean = true
) {
    val colores = MaterialTheme.colorScheme
    val neon = LocalAreteNeonColors.current
    val fondoBrush = when {
        !habilitado -> androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(neon.surfaceElevated, neon.surfaceElevated))
        destacado && neon.isDark -> androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(neon.neonRedFill, neon.accent))
        destacado -> androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(colores.primary, colores.primary))
        else -> androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(neon.surfaceDeep, neon.surfaceDeep))
    }
    val borde = when {
        !habilitado -> neon.borderSubtle.copy(alpha = 0.45f)
        destacado && neon.isDark -> neon.neonRed.copy(alpha = 0.7f)
        destacado -> colores.primary
        else -> neon.borderSubtle
    }
    val contenido = when {
        !habilitado -> neon.textSecondary.copy(alpha = 0.55f)
        destacado -> neon.textOnRed
        else -> neon.textPrimary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(fondoBrush)
            .border(1.dp, borde, RoundedCornerShape(22.dp))
            .heightIn(min = AreteDimens.touchMinimum)
            .clickable(enabled = habilitado, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(texto, color = contenido, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}


/**
 * Avatar circular reutilizable: foto si existe, si no la inicial del nombre.
 * Con [onClick] se vuelve tocable (se usa para abrir el perfil de la persona desde chats,
 * listas y comunidades). Un único componente garantiza que la persona se vea igual en toda la app.
 */
@Composable
fun AvatarUsuario(
    foto: String?,
    nombre: String,
    modifier: Modifier = Modifier,
    tamano: Dp = 36.dp,
    onClick: (() -> Unit)? = null
) {
    val colores = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(tamano)
            .clip(CircleShape)
            .background(colores.primaryContainer)
            .border(1.dp, colores.primary.copy(alpha = 0.45f), CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (!foto.isNullOrBlank()) {
            AsyncImage(
                model = foto,
                contentDescription = "Foto de $nombre",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape)
            )
        } else {
            Text(
                text = nombre.trim().firstOrNull()?.uppercase() ?: "?",
                color = colores.onPrimaryContainer,
                fontSize = (tamano.value * 0.42f).sp,
                fontWeight = FontWeight.Black
            )
        }
    }
}
