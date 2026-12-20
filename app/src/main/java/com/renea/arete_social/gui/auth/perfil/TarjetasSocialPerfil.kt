package com.renea.arete_social.gui.auth.perfil

import androidx.compose.ui.semantics.Role
import com.renea.arete_social.gui.theme.pixelCorners
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.renea.arete_social.domain.model.SolicitudAmistad
import com.renea.arete_social.domain.model.Usuario
import com.renea.arete_social.feature.auth.MensajeDirectoItem

/**
 * Tarjeta minimalista de un amigo en la lista del perfil.
 */
@Composable
internal fun TarjetaAmigoSocial(
    amigo: Usuario,
    onAbrirChat: () -> Unit,
    onIniciarVideollamada: () -> Unit,
    onVerPerfil: () -> Unit,
    onEliminar: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .pixelCorners(MaterialTheme.colorScheme.primary.copy(alpha = .30f))
            .clickable { onVerPerfil() },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarSocialPequeno(
                foto = amigo.foto,
                nombre = amigo.nombre,
                fallback = "A"
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = amigo.nombre,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = amigo.descripcion.ifBlank { "Amigo en Aréte" },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.11f))
                        .clickable(onClickLabel = "Abrir chat", role = Role.Button) { onAbrirChat() },
                    contentAlignment = Alignment.Center
                ) {
                    IconoPestanaSocial("mensajes", "Mensajes", MaterialTheme.colorScheme.primary, Modifier.size(20.dp))
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .clickable(onClickLabel = "Videollamada", role = Role.Button) { onIniciarVideollamada() },
                    contentAlignment = Alignment.Center
                ) {
                    IconoVideoPerfil(MaterialTheme.colorScheme.primary, Modifier.size(20.dp))
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f))
                        .clickable(onClickLabel = "Eliminar amistad", role = Role.Button) { onEliminar() },
                    contentAlignment = Alignment.Center
                ) {
                    IconoCerrarVectorial(
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
    }
}

/**
 * Tarjeta minimalista de una solicitud de amistad pendiente.
 */
@Composable
internal fun TarjetaSolicitudAmistad(
    solicitud: SolicitudAmistad,
    onAceptar: () -> Unit,
    onRechazar: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().pixelCorners(MaterialTheme.colorScheme.primary.copy(alpha = .30f)),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarSocialPequeno(
                foto = solicitud.remitenteFoto,
                nombre = solicitud.remitenteNombre,
                fallback = "S"
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = solicitud.remitenteNombre,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Quiere conectar contigo",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.heightIn(min = 48.dp).clickable(onClickLabel = "Aceptar solicitud", role = Role.Button) { onAceptar() },
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        text = "Aceptar",
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                        .clickable(onClickLabel = "Rechazar solicitud", role = Role.Button) { onRechazar() },
                    contentAlignment = Alignment.Center
                ) {
                    IconoCerrarVectorial(
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
    }
}

/**
 * Tarjeta minimalista de un mensaje directo recibido en el perfil propio.
 */
@Composable
internal fun TarjetaMensajeRecibido(
    item: MensajeDirectoItem,
    onAbrirChat: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .pixelCorners(MaterialTheme.colorScheme.primary.copy(alpha = .30f))
            .clickable { onAbrirChat() },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarSocialPequeno(
                foto = item.remitenteFoto,
                nombre = item.remitenteNombre,
                fallback = "U"
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.remitenteNombre,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.ultimoMensaje,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            ) {
                Text(
                    text = "Abrir ›",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun AvatarSocialPequeno(
    foto: String?,
    nombre: String,
    fallback: String
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        if (!foto.isNullOrBlank()) {
            AsyncImage(
                model = foto,
                contentDescription = nombre,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape)
            )
        } else {
            Text(
                text = nombre.firstOrNull()?.uppercase() ?: fallback,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun IconoVideoPerfil(color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width; val h = size.height
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())
        drawRoundRect(color, topLeft = androidx.compose.ui.geometry.Offset(w*.08f,h*.24f),
            size = androidx.compose.ui.geometry.Size(w*.58f,h*.52f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = stroke)
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w*.66f,h*.40f); lineTo(w*.92f,h*.24f); lineTo(w*.92f,h*.76f); lineTo(w*.66f,h*.60f)
        }
        drawPath(path,color,style=stroke)
    }
}
