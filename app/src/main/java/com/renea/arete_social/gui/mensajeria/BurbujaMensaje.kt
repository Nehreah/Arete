package com.renea.arete_social.gui.mensajeria

import com.renea.arete_social.gui.theme.pixelCorners
import com.renea.arete_social.R
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.EstadoMediaChat
import com.renea.arete_social.ChatMediaLan
import com.renea.arete_social.feature.mensajeria.CodecContenidoChat
import com.renea.arete_social.feature.mensajeria.ContenidoChat
import com.renea.arete_social.feature.mensajeria.MensajeUi
import com.renea.arete_social.domain.util.formatearFechaConDiaDeSemanaLocal
import com.renea.arete_social.gui.theme.AvatarUsuario
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BurbujaMensaje(
    mensaje: MensajeUi,
    mostrarRemitente: Boolean,
    onVerPerfil: ((String) -> Unit)?,
    onVerComunidad: ((String) -> Unit)?,
    onVerEvento: ((String) -> Unit)?,
    onEliminarMensaje: ((MensajeUi) -> Unit)? = null,
    chatId: String = "",
    gestorMediaChat: ChatMediaLan? = null,
    estadoMedia: EstadoMediaChat? = null,
    onAbrirVisorFoto: ((ContenidoChat.ReferenciaMultimedia) -> Unit)? = null,
    onAbrirReproductorVideo: ((ContenidoChat.ReferenciaMultimedia, String) -> Unit)? = null
) {
    val texto = mensaje.contenido
    val scheme = MaterialTheme.colorScheme
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    val bubbleColor = when {
        mensaje.esPropio && neon.isDark -> neon.accentSoft
        mensaje.esPropio -> scheme.primary
        neon.isDark -> neon.surfaceDeep
        else -> scheme.surface
    }
    val bubbleText = when {
        mensaje.esPropio && neon.isDark -> neon.textPrimary
        mensaje.esPropio -> scheme.onPrimary
        else -> neon.textPrimary
    }
    val metadataColor = when {
        mensaje.esPropio && neon.isDark -> neon.textSecondary
        mensaje.esPropio -> scheme.onPrimary
        else -> neon.textSecondary
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (mensaje.esPropio) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        // Foto pequeña del remitente (solo mensajes ajenos). En mensajes consecutivos de la misma
        // persona se reserva el hueco para que las burbujas queden alineadas.
        if (!mensaje.esPropio) {
            if (mostrarRemitente) {
                AvatarUsuario(
                    foto = mensaje.remitenteFoto,
                    nombre = mensaje.remitenteNombre,
                    tamano = 32.dp,
                    onClick = onVerPerfil?.let { abrir -> { abrir(mensaje.remitenteId) } }
                )
            } else {
                Spacer(modifier = Modifier.width(32.dp))
            }
            Spacer(modifier = Modifier.width(8.dp))
        }
        Column(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (mensaje.esPropio) 16.dp else 4.dp,
                        bottomEnd = if (mensaje.esPropio) 4.dp else 16.dp
                    )
                )
                .then(
                    if (mensaje.esPropio && onEliminarMensaje != null) {
                        Modifier.combinedClickable(
                            onClick = {},
                            onLongClick = { onEliminarMensaje(mensaje) }
                        )
                    } else Modifier
                )
                .background(bubbleColor)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = if (mensaje.esPropio) 0.4f else 0.15f),
                    shape = RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (mensaje.esPropio) 16.dp else 4.dp,
                        bottomEnd = if (mensaje.esPropio) 4.dp else 16.dp
                    )
                )
                .then(if (mensaje.esPropio) Modifier.pixelCorners(bubbleText.copy(alpha = 0.28f)) else Modifier)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            // Remitente interactivo (Click para abrir perfil y agregar a amigos)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!mensaje.esPropio && mostrarRemitente) {
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onVerPerfil?.invoke(mensaje.remitenteId) }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = mensaje.remitenteNombre,
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    modifier = if (mensaje.esPropio) Modifier.fillMaxWidth() else Modifier,
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)
                ) {
                    if (mensaje.esE2ee) {
                        Text(
                            text = "🔒 E2EE",
                            color = metadataColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (mensaje.esPropio) {
                        val entrega = when (mensaje.estadoEntrega) {
                            com.renea.arete_social.domain.model.EstadoEntregaMensaje.PENDIENTE -> "Pendiente"
                            com.renea.arete_social.domain.model.EstadoEntregaMensaje.ACEPTADO_POR_ENLACE -> "Esperando recibo"
                            com.renea.arete_social.domain.model.EstadoEntregaMensaje.PUBLICADO -> "Publicado"
                            com.renea.arete_social.domain.model.EstadoEntregaMensaje.REPLICADO -> "Replicado en grupo"
                            com.renea.arete_social.domain.model.EstadoEntregaMensaje.ENTREGADO -> "Entregado"
                            com.renea.arete_social.domain.model.EstadoEntregaMensaje.SIN_CONFIRMACION -> "Sin confirmación"
                            com.renea.arete_social.domain.model.EstadoEntregaMensaje.REQUIERE_ATENCION -> "No confirmado"
                            null -> null
                        }
                        if (entrega != null) {
                            Text(entrega, modifier = Modifier.weight(1f, fill = false), fontSize = 11.sp, color = metadataColor)
                        }
                    }
                    if (mensaje.esPropio && onEliminarMensaje != null) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { onEliminarMensaje(mensaje) },
                            contentAlignment = Alignment.Center
                        ) {
                            ChatIcon(R.drawable.ic_arete_chat_delete, "Eliminar mensaje", tint = bubbleText)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(3.dp))

            // Renderizado de tarjetas interactivas o texto normal
            when (val contenido = CodecContenidoChat.decodificar(texto)) {
                is ContenidoChat.ReferenciaComunidad -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(scheme.surface)
                            .border(1.2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                            .padding(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("🏛️", fontSize = 16.sp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(contenido.nombre, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text("Comunidad • ${contenido.tipo}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp)
                            }
                        }
                        if (contenido.descripcion.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(contenido.descripcion, color = MaterialTheme.colorScheme.onBackground, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable { onVerComunidad?.invoke(contenido.comunidadId) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("🏛️ VER COMUNIDAD", color = scheme.onPrimary, fontSize = 10.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }

                is ContenidoChat.ReferenciaEvento -> {
                    val subtituloEvento = contenido.fechaMs?.let { formatearFechaConDiaDeSemanaLocal(it) }
                        ?: "Evento compartido"

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(scheme.surface)
                            .border(1.2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                            .padding(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("📅", fontSize = 16.sp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(contenido.titulo, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(subtituloEvento, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp)
                            }
                        }
                        if (contenido.descripcion.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(contenido.descripcion, color = MaterialTheme.colorScheme.onBackground, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable { onVerEvento?.invoke(contenido.eventoId) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("📅 VER EVENTO", color = scheme.onPrimary, fontSize = 10.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }

                is ContenidoChat.ReferenciaMultimedia -> {
                    LaunchedEffect(contenido.attachmentId, gestorMediaChat) {
                        if (!contenido.esVideo && gestorMediaChat != null && !gestorMediaChat.tieneFotoLocal(contenido.attachmentId)) {
                            gestorMediaChat.solicitarDescarga(
                                attachmentId = contenido.attachmentId,
                                chatId = chatId,
                                remitenteId = mensaje.remitenteId,
                                cekBase64 = contenido.cekBase64,
                                sha256Plain = contenido.sha256Plain,
                                sha256Cipher = contenido.sha256Cipher,
                                bytesPlain = contenido.bytes,
                                esVideo = false
                            )
                        }
                    }
                    val fotoDisponible = estadoMedia == null || estadoMedia == EstadoMediaChat.Verificada
                    val bitmapLocal by produceState<androidx.compose.ui.graphics.ImageBitmap?>(
                        initialValue = null,
                        key1 = contenido.attachmentId,
                        key2 = fotoDisponible
                    ) {
                        value = if (!contenido.esVideo && gestorMediaChat != null && fotoDisponible) {
                            withContext(Dispatchers.IO) {
                                val bytes = gestorMediaChat.leerFotoLocal(contenido.attachmentId) ?: return@withContext null
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                            }
                        } else {
                            null
                        }
                    }
                    val videoListo = contenido.esVideo && gestorMediaChat?.tieneVideoLocal(contenido.attachmentId) == true
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(scheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (bitmapLocal != null) {
                            Image(
                                bitmap = bitmapLocal!!,
                                contentDescription = "Foto compartida en chat",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(170.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onAbrirVisorFoto?.invoke(contenido) }
                            )
                            Text("📷 Foto verificada · Toca para ampliar", color = metadataColor, fontSize = 10.sp)
                        } else if (videoListo) {
                            val durSeg = ((contenido.duracionMs ?: 0L) / 1000L).coerceAtLeast(1L)
                            Text(
                                "🎬 Vídeo verificado (${durSeg}s · ${contenido.bytes / 1024} KB)",
                                color = bubbleText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                                    .clickable { onAbrirReproductorVideo?.invoke(contenido, mensaje.remitenteId) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text("▶️ Reproducir vídeo", color = scheme.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            val etiquetaEstado = when (estadoMedia) {
                                is EstadoMediaChat.Preparando -> "⏳ Preparando adjunto..."
                                is EstadoMediaChat.Descargando -> "⬇️ Descargando (${(estadoMedia.progreso * 100).toInt()}%)"
                                is EstadoMediaChat.PendienteLan -> "📶 Esperando conexión local (LAN)"
                                is EstadoMediaChat.Error -> "⚠️ ${estadoMedia.mensaje}"
                                is EstadoMediaChat.Cancelada -> "✖️ Transferencia cancelada"
                                else -> if (contenido.esVideo) {
                                    val durSeg = ((contenido.duracionMs ?: 0L) / 1000L).coerceAtLeast(1L)
                                    "🎬 Vídeo (${durSeg}s · ${contenido.bytes / 1024} KB)"
                                } else {
                                    "📷 Foto (${contenido.bytes / 1024} KB)"
                                }
                            }
                            Text(etiquetaEstado, color = bubbleText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            if (gestorMediaChat != null && (estadoMedia is EstadoMediaChat.PendienteLan ||
                                    estadoMedia is EstadoMediaChat.Error || (contenido.esVideo && estadoMedia == null))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                        .clickable {
                                            gestorMediaChat.solicitarDescarga(
                                                attachmentId = contenido.attachmentId,
                                                chatId = chatId,
                                                remitenteId = mensaje.remitenteId,
                                                cekBase64 = contenido.cekBase64,
                                                sha256Plain = contenido.sha256Plain,
                                                sha256Cipher = contenido.sha256Cipher,
                                                bytesPlain = contenido.bytes,
                                                esVideo = contenido.esVideo
                                            )
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        if (contenido.esVideo && estadoMedia == null) "⬇️ Descargar vídeo (LAN)" else "Reintentar descarga LAN",
                                        color = scheme.onPrimary,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                is ContenidoChat.VozPtt -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(scheme.surfaceVariant)
                            .padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("🎙️", fontSize = 14.sp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Nota de voz en tiempo real", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                is ContenidoChat.Desconocido -> {
                    Text(
                        "🧩 Contenido compatible con una versión más reciente",
                        color = bubbleText,
                        fontSize = 13.sp
                    )
                }

                is ContenidoChat.Texto -> {
                    Text(mensaje.contenido, color = bubbleText, fontSize = 14.sp)
                }
            }
        }
    }
}
