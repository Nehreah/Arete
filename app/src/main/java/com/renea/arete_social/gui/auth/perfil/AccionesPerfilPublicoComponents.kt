package com.renea.arete_social.gui.auth.perfil

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.R
import com.renea.arete_social.feature.auth.BluetoothPerfilUiState
import com.renea.arete_social.feature.auth.PerfilPublicoUiState
import com.renea.arete_social.gui.theme.RadarLoading

@Composable
internal fun AccionesCabeceraPerfilPublico(
    estado: PerfilPublicoUiState,
    onAgregar: () -> Unit,
    onCancelarSolicitud: () -> Unit,
    onAceptar: () -> Unit,
    onRechazar: () -> Unit,
    onEliminarAmigo: () -> Unit,
    onBloquear: () -> Unit,
    onDesbloquear: () -> Unit,
    onReportar: () -> Unit
) {
    val actual = estado as? PerfilPublicoUiState.Listo ?: return
    if (actual.esPropio) return

    var menuAmistadAbierto by remember(actual.usuario.id) { mutableStateOf(false) }

    LaunchedEffect(
        actual.usuario.id,
        actual.estaBloqueado,
        actual.esAmigo,
        actual.solicitudRecibida,
        actual.solicitudEnviada,
        actual.solicitudEntregada
    ) {
        menuAmistadAbierto = false
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!actual.estaBloqueado) {
            val descripcionAmistad = when {
                actual.esAmigo -> "Opciones de amistad: son amigos"
                actual.solicitudRecibida -> "Opciones de amistad: solicitud recibida"
                actual.solicitudEnviada && actual.solicitudEntregada -> "Opciones de amistad: solicitud entregada"
                actual.solicitudEnviada -> "Opciones de amistad: solicitud pendiente"
                else -> "Opciones de amistad: enviar solicitud"
            }
            val hayIndicadorSolicitud = !actual.esAmigo && (actual.solicitudRecibida || actual.solicitudEnviada)

            Box {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { menuAmistadAbierto = true }
                        .semantics { contentDescription = descripcionAmistad },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arete_chat_friends),
                        contentDescription = null,
                        tint = if (actual.esAmigo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(21.dp)
                    )
                    if (hayIndicadorSolicitud) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }

                DropdownMenu(
                    expanded = menuAmistadAbierto,
                    onDismissRequest = { menuAmistadAbierto = false },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                ) {
                    when {
                        actual.esAmigo -> {
                            DropdownMenuItem(
                                text = { Text("✓ Amigos", fontWeight = FontWeight.SemiBold) },
                                enabled = false,
                                onClick = {}
                            )
                            DropdownMenuItem(
                                text = { Text("Eliminar amistad", color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    menuAmistadAbierto = false
                                    onEliminarAmigo()
                                }
                            )
                        }

                        actual.solicitudRecibida -> {
                            DropdownMenuItem(
                                text = { Text("Aceptar solicitud", fontWeight = FontWeight.SemiBold) },
                                onClick = {
                                    menuAmistadAbierto = false
                                    onAceptar()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Rechazar") },
                                onClick = {
                                    menuAmistadAbierto = false
                                    onRechazar()
                                }
                            )
                        }

                        actual.solicitudEnviada && actual.solicitudEntregada -> {
                            DropdownMenuItem(
                                text = { Text("✓ Solicitud entregada", fontWeight = FontWeight.SemiBold) },
                                enabled = false,
                                onClick = {}
                            )
                            DropdownMenuItem(
                                text = { Text("Cancelar solicitud") },
                                onClick = {
                                    menuAmistadAbierto = false
                                    onCancelarSolicitud()
                                }
                            )
                        }

                        actual.solicitudEnviada -> {
                            DropdownMenuItem(
                                text = { Text("⏳ Enviando…", fontWeight = FontWeight.SemiBold) },
                                enabled = false,
                                onClick = {}
                            )
                            DropdownMenuItem(
                                text = { Text("Reintentar envío") },
                                onClick = {
                                    menuAmistadAbierto = false
                                    onAgregar()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Cancelar solicitud") },
                                onClick = {
                                    menuAmistadAbierto = false
                                    onCancelarSolicitud()
                                }
                            )
                        }

                        else -> {
                            DropdownMenuItem(
                                text = { Text("＋ Enviar solicitud de amistad") },
                                onClick = {
                                    menuAmistadAbierto = false
                                    onAgregar()
                                }
                            )
                        }
                    }
                }
            }
        }

        // Bloquear o desbloquear
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button) {
                    if (actual.estaBloqueado) onDesbloquear() else onBloquear()
                }
                .semantics {
                    contentDescription = if (actual.estaBloqueado) "Desbloquear usuario" else "Bloquear usuario"
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "🚫",
                fontSize = 18.sp,
                color = if (actual.estaBloqueado) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
        }

        // Reportar
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button) { onReportar() }
                .semantics { contentDescription = "Reportar usuario" },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "🚩",
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
internal fun BarraSocialCompactaPerfilPublico(
    actual: PerfilPublicoUiState.Listo,
    bluetoothEstado: BluetoothPerfilUiState,
    onMensaje: () -> Unit,
    onVideo: () -> Unit,
    onMascota: () -> Unit,
    onEncontrarnos: () -> Unit,
    onBluetooth: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (actual.esPropio || actual.estaBloqueado) return

    val mostrarMapa = actual.esAmigo
    val mostrarBluetooth = actual.contenidoVisible

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (actual.abriendoChat) {
                Box(
                    modifier = Modifier
                        .weight(3f)
                        .fillMaxHeight()
                        .semantics { contentDescription = "Abriendo chat directo" },
                    contentAlignment = Alignment.Center
                ) {
                    RadarLoading(modifier = Modifier.height(34.dp))
                }
            } else {
                // 1. Chat
                BotonAccionCompacto(
                    descripcion = "Enviar mensaje",
                    onClick = onMensaje,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arete_chat_chat),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(21.dp)
                    )
                }

                SeparadorVerticalBarra()

                // 2. Videollamada (auricular telefónico conserva videollamada)
                BotonAccionCompacto(
                    descripcion = "Iniciar videollamada",
                    onClick = onVideo,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "📞",
                        fontSize = 19.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                SeparadorVerticalBarra()

                // 3. Michi / Habitación
                BotonAccionCompacto(
                    descripcion = "Visitar habitación de mascota",
                    onClick = onMascota,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "🐾",
                        fontSize = 19.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (mostrarMapa) {
                SeparadorVerticalBarra()
                // 4. Mapa / Encuentro
                BotonAccionCompacto(
                    descripcion = "Encontrarnos en el mapa",
                    onClick = onEncontrarnos,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_pin_mapa),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            if (mostrarBluetooth) {
                SeparadorVerticalBarra()
                // 5. Bluetooth (consulta textual de perfil cercano)
                BotonAccionCompacto(
                    descripcion = if (bluetoothEstado.buscando) "Buscando perfil por Bluetooth" else "Ver perfil por Bluetooth",
                    habilitado = !bluetoothEstado.buscando,
                    onClick = onBluetooth,
                    modifier = Modifier.weight(1f)
                ) {
                    if (bluetoothEstado.buscando) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Text(
                            text = "📡",
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeparadorVerticalBarra() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(26.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    )
}

@Composable
private fun BotonAccionCompacto(
    descripcion: String,
    habilitado: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contenido: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = habilitado, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = descripcion
                if (!habilitado) disabled()
            },
        contentAlignment = Alignment.Center
    ) {
        contenido()
    }
}
