package com.renea.arete_social.gui.mensajeria

import com.renea.arete_social.gui.theme.PixelArtImage
import com.renea.arete_social.gui.theme.PixelUiArt
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.heightIn
import androidx.annotation.DrawableRes
import com.renea.arete_social.R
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.model.Usuario
import com.renea.arete_social.feature.auth.MensajeDirectoItem
import com.renea.arete_social.feature.mensajeria.InterlocutorUi
import com.renea.arete_social.gui.theme.AvatarUsuario
import com.renea.arete_social.domain.util.formatearHoraLocal

@Composable
internal fun BarraSuperiorChat(
    titulo: String = "Chat",
    mostrarBotonSalas: Boolean = true,
    onAtras: () -> Unit,
    onAccionDerecha: (() -> Unit)? = null,
    mostrarMichi: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onAtras() },
                contentAlignment = Alignment.Center
            ) {
                ChatIcon(R.drawable.ic_arete_chat_back, "Volver")
            }

            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center
                ) {
                    ChatIcon(R.drawable.ic_arete_chat_chat)
                }
                Text(
                    text = titulo,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (mostrarMichi) {
            PixelArtImage(PixelUiArt.michiRostroMarca, Modifier.size(40.dp), ContentScale.Fit)
        }
        if (mostrarBotonSalas && onAccionDerecha != null) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), CircleShape)
                    .clickable { onAccionDerecha() },
                contentAlignment = Alignment.Center
            ) {
                ChatIcon(R.drawable.ic_arete_chat_more, "Opciones de conversación")
            }
        }
    }
}

/**
 * Selector segmentado de chats personales; las salas ahora están en Parche.
 */
@Composable
internal fun BarraPestanasChats(
    pestanaActiva: Int,
    onPestanaCambia: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(30.dp))
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ItemPestanaChat(
            icono = R.drawable.ic_arete_chat_chat,
            etiqueta = "Activos",
            activo = pestanaActiva == 0,
            onClick = { onPestanaCambia(0) },
            modifier = Modifier.weight(1f)
        )
        ItemPestanaChat(
            icono = R.drawable.ic_arete_chat_friends,
            etiqueta = "Amigos",
            activo = pestanaActiva == 1,
            onClick = { onPestanaCambia(1) },
            modifier = Modifier.weight(1f)
        )
        ItemPestanaChat(
            icono = R.drawable.ic_arete_chat_near,
            etiqueta = "Cercanos",
            activo = pestanaActiva == 2,
            onClick = { onPestanaCambia(2) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun ItemPestanaChat(
    @DrawableRes icono: Int,
    etiqueta: String,
    activo: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (activo) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .border(
                1.dp,
                if (activo) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f) else Color.Transparent,
                RoundedCornerShape(24.dp)
            )
            .selectable(selected = activo, role = Role.Tab, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ChatIcon(icono, modifier = Modifier.size(17.dp), tint = if (activo) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = etiqueta,
                color = if (activo) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = if (activo) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

/**
 * Cabecera de un chat 1-a-1: foto + nombre de la otra persona.
 */
@Composable
internal fun CabeceraInterlocutor(
    interlocutor: InterlocutorUi,
    esE2ee: Boolean,
    onClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarUsuario(foto = interlocutor.foto, nombre = interlocutor.nombre, tamano = 40.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = interlocutor.nombre,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (esE2ee) Color(0xFF1E3A2F) else Color(0xFF3A2B1E))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = if (esE2ee) "🔒 E2EE" else "⚠️ Sin clave",
                        color = if (esE2ee) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            if (onClick != null) {
                Text(
                    text = "Ver perfil",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (onClick != null) {
            Text(
                text = "›",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Item de conversación activa (Buzón) con avatar, punto verde online, preview y hora.
 */
@Composable
internal fun ItemChatActivo(
    item: MensajeDirectoItem,
    estaCercano: Boolean = false,
    onClick: () -> Unit,
    onClickAvatar: (() -> Unit)? = null,
    onEliminar: (() -> Unit)? = null
) {
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    val rowBg = if (neon.isDark) {
        androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(neon.surfaceElevated, neon.surfaceDeep))
    } else {
        androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.surface))
    }
    val rowBorder = if (neon.isDark) {
        androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(neon.neonRed.copy(alpha = 0.55f), neon.borderSubtle, neon.borderSubtle))
    } else {
        androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(MaterialTheme.colorScheme.outlineVariant, MaterialTheme.colorScheme.outlineVariant))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(rowBg)
            .border(1.dp, rowBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(52.dp),
            contentAlignment = Alignment.Center
        ) {
            AvatarUsuario(
                foto = item.remitenteFoto,
                nombre = item.remitenteNombre,
                tamano = 48.dp,
                onClick = onClickAvatar
            )

            if (estaCercano) {
                Box(
                    modifier = Modifier
                        .size(13.dp)
                        .align(Alignment.BottomEnd)
                        .clip(CircleShape)
                        .background(neon.success)
                        .border(2.dp, neon.background, CircleShape)
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.remitenteNombre,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (item.timestamp > 4_000_000_000_000L) "" else formatearHoraLocal(item.timestamp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.5.sp
                )
            }

            Text(
                text = item.ultimoMensaje,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (onEliminar != null) {
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onEliminar() },
                contentAlignment = Alignment.Center
            ) {
                ChatIcon(R.drawable.ic_arete_chat_delete, "Eliminar conversación", tint = MaterialTheme.colorScheme.error)
            }
        }

        Spacer(modifier = Modifier.width(4.dp))

        Text(
            text = "›",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Item de persona cercana detectada en el radar con acciones rápidas de chat y llamada.
 */
@Composable
internal fun ItemPersonaCercana(
    dispositivo: Dispositivo,
    onChatClick: () -> Unit,
    onLlamadaClick: () -> Unit,
    onPerfilClick: (() -> Unit)? = null
) {
    val listo = dispositivo.usuarioId != null

    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (neon.isDark) neon.surfaceDeep else MaterialTheme.colorScheme.surface)
            .border(1.dp, neon.borderSubtle, RoundedCornerShape(18.dp))
            .then(if (listo) Modifier.clickable(onClick = onChatClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(52.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        1.dp,
                        if (listo) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                        CircleShape
                    )
                    .then(if (onPerfilClick != null) Modifier.clickable(onClick = onPerfilClick) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = dispositivo.nombre.firstOrNull()?.uppercase() ?: "P",
                    color = if (listo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black
                )
            }

            Box(
                modifier = Modifier
                    .size(13.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(
                        if (listo) MaterialTheme.colorScheme.primary
                        else Color(0xFFFFC107)
                    )
                    .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = dispositivo.nombre,
                color = if (listo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val distanciaTexto = if (!listo) {
                "🔄 Sincronizando perfil..."
            } else {
                dispositivo.distanciaMetros?.let { "A ${it.toInt()}m • En rango de radar" } ?: "En rango de radar"
            }
            Text(
                text = distanciaTexto,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (listo) MaterialTheme.colorScheme.surface
                        else MaterialTheme.colorScheme.surface.copy(alpha = 0.4f)
                    )
                    .border(
                        1.dp,
                        if (listo) MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.15f),
                        CircleShape
                    )
                    .then(if (listo) Modifier.clickable(onClick = onChatClick) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                if (listo) ChatIcon(R.drawable.ic_arete_chat_chat, "Escribir") else Text("⏳", fontSize = 13.sp)
            }

            if (listo) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), CircleShape)
                        .clickable(onClick = onLlamadaClick),
                    contentAlignment = Alignment.Center
                ) {
                    ChatIcon(R.drawable.ic_arete_chat_video, "Llamar")
                }
            }
        }
    }
}

/**
 * Item de sala de chat pública o protegida según Chats.jpeg.
 */
@Composable
internal fun ItemSalaChat(
    nombre: String,
    descripcion: String,
    esProtegida: Boolean,
    onClick: () -> Unit,
    icono: String? = null,
    etiqueta: String? = null,
    destacada: Boolean = false
) {
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    val salaBorde = if (destacada && neon.isDark) {
        androidx.compose.ui.graphics.Brush.linearGradient(listOf(neon.neonRed.copy(alpha = 0.7f), neon.accent.copy(alpha = 0.7f)))
    } else {
        androidx.compose.ui.graphics.Brush.linearGradient(listOf(neon.borderSubtle, neon.borderSubtle))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (neon.isDark) neon.surfaceDeep else MaterialTheme.colorScheme.surface)
            .border(if (destacada) 1.5.dp else 1.dp, salaBorde, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    if (destacada) 2.dp else 1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = if (destacada) 0.9f else 0.35f),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = icono ?: if (esProtegida) "🔒" else "📡",
                fontSize = 20.sp
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = nombre,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = descripcion,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (etiqueta != null) {
                Text(
                    text = etiqueta,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Text(
            text = "›",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun ItemAmigoChat(
    usuario: Usuario,
    onClickChat: () -> Unit,
    onClickPerfil: () -> Unit
) {
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (neon.isDark) neon.surfaceDeep else MaterialTheme.colorScheme.surface)
            .border(1.dp, neon.borderSubtle, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onClickPerfil)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                    .border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (!usuario.foto.isNullOrBlank()) {
                    AsyncImage(
                        model = usuario.foto,
                        contentDescription = usuario.nombre,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                } else {
                    Text(
                        text = usuario.nombre.take(1).uppercase(),
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column {
                Text(
                    text = usuario.nombre,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = usuario.descripcion.ifBlank { "Amigo guardado" },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primary)
                .clickable(onClick = onClickChat)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Mensaje",
                color = MaterialTheme.colorScheme.onPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
