package com.renea.arete_social.gui.auth.perfil

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import com.renea.arete_social.gui.theme.pixelCorners
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.renea.arete_social.domain.model.Visibilidad
import com.renea.arete_social.gui.auth.DialogoEulaNormas
import com.renea.arete_social.gui.theme.ModoTema
import com.renea.arete_social.gui.theme.PreferenciaTemaApp
import com.renea.arete_social.gui.theme.RadarLoading
import com.renea.arete_social.gui.theme.RadarTextField

private enum class SeccionAjustes(val etiqueta: String) {
    PERFIL("Perfil"),
    PRIVACIDAD("Privacidad"),
    RADAR("Radar y red"),
    CUENTA("Cuenta")
}

@Composable
internal fun DialogoAjustesPerfil(
    nombre: String,
    onNombreCambia: (String) -> Unit,
    descripcion: String,
    onDescripcionCambia: (String) -> Unit,
    visibilidad: Visibilidad,
    onVisibilidadCambia: (Visibilidad) -> Unit,
    perfilPrivado: Boolean,
    onPerfilPrivadoCambia: (Boolean) -> Unit,
    compartirPorCercania: Boolean,
    onCompartirPorCercaniaCambia: (Boolean) -> Unit,
    minutosInactividad: Int = 30,
    onMinutosInactividadCambia: (Int) -> Unit = {},
    soloTextoEnDatosMoviles: Boolean = true,
    onSoloTextoEnDatosMovilesCambia: (Boolean) -> Unit = {},
    relayActivo: Boolean = false,
    onRelayActivoCambia: (Boolean) -> Unit = {},
    guardando: Boolean,
    onGuardar: () -> Unit,
    onEditarGustos: () -> Unit,
    onGestionarIdentidad: (() -> Unit)? = null,
    onCerrarSesion: () -> Unit,
    onEliminarCuenta: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var seccionActual by remember { mutableStateOf(SeccionAjustes.PERFIL) }
    var mostrarEula by remember { mutableStateOf(false) }
    var mostrarConfirmarEliminar by remember { mutableStateOf(false) }

    val nombreInicial = remember { nombre }
    val descripcionInicial = remember { descripcion }
    val hayCambiosTexto = nombre != nombreInicial || descripcion != descripcionInicial

    val colorBorde = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 20.dp)
                .fillMaxWidth()
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = 18.dp,
            border = BorderStroke(0.8.dp, colorBorde)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // ── Cabecera limpia ─────────────────────────────────────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Configuración",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Navega por categoría para ajustar tu experiencia",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.5.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                            .clickable { onDismiss() },
                        contentAlignment = Alignment.Center
                    ) {
                        IconoCerrarVectorial(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                // ── Barra de categorías rápida (4 secciones) ────────────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SeccionAjustes.entries.forEach { seccion ->
                        val activa = seccion == seccionActual
                        val fondo by animateColorAsState(
                            targetValue = if (activa) MaterialTheme.colorScheme.surface else Color.Transparent,
                            animationSpec = tween(180),
                            label = "tab_ajuste_bg"
                        )
                        val textoColor by animateColorAsState(
                            targetValue = if (activa) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = tween(180),
                            label = "tab_ajuste_fg"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(fondo)
                                .clickable { seccionActual = seccion }
                                .padding(vertical = 9.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = seccion.etiqueta,
                                color = textoColor,
                                fontSize = 11.5.sp,
                                fontWeight = if (activa) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = colorBorde)

                // ── Contenido desplazable de la categoría activa ────────────
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (seccionActual) {
                        SeccionAjustes.PERFIL -> {
                            SeccionCardAjustes(titulo = "Identidad visible") {
                                RadarTextField(
                                    valor = nombre,
                                    onValorCambia = onNombreCambia,
                                    etiqueta = "Tu nombre"
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                RadarTextField(
                                    valor = descripcion,
                                    onValorCambia = onDescripcionCambia,
                                    etiqueta = "Biografía o estado",
                                    lineasMaximas = 3
                                )
                            }

                            SeccionCardAjustes(titulo = "Gustos e intereses") {
                                FilaAccionAjustes(
                                    titulo = "Editar gustos e intereses",
                                    subtitulo = "Hobby, deporte, música, serie, libro y signo",
                                    onClick = onEditarGustos
                                )
                            }

                            SeccionCardAjustes(titulo = "Apariencia") {
                                val esOscuro = PreferenciaTemaApp.modo == ModoTema.OSCURO
                                FilaSwitchAjustes(
                                    titulo = if (esOscuro) "Modo oscuro" else "Modo claro",
                                    subtitulo = "Se aplica y guarda inmediatamente en este dispositivo",
                                    checked = esOscuro,
                                    onCheckedChange = { activarOscuro ->
                                        PreferenciaTemaApp.establecer(if (activarOscuro) ModoTema.OSCURO else ModoTema.CLARO)
                                    }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                                com.renea.arete_social.gui.theme.AreteAccentPicker()
                            }
                        }

                        SeccionAjustes.PRIVACIDAD -> {
                            SeccionCardAjustes(titulo = "Visibilidad en el radar") {
                                SelectorVisibilidadSocial(
                                    seleccionado = visibilidad,
                                    onSeleccionar = onVisibilidadCambia
                                )
                            }

                            SeccionCardAjustes(titulo = "Privacidad del perfil") {
                                SelectorPrivacidadPerfil(
                                    privado = perfilPrivado,
                                    onCambia = onPerfilPrivadoCambia
                                )
                            }

                            SeccionCardAjustes(titulo = "Descubrimiento Bluetooth") {
                                FilaSwitchAjustes(
                                    titulo = "Compartir lugares y eventos cercanos",
                                    subtitulo = if (compartirPorCercania) {
                                        "Quien se cruce contigo recibe lugares y eventos públicos que descubriste."
                                    } else {
                                        "No compartes lo que descubriste. Igual recibes lo de otros."
                                    },
                                    checked = compartirPorCercania,
                                    onCheckedChange = onCompartirPorCercaniaCambia
                                )
                            }
                        }

                        SeccionAjustes.RADAR -> {
                            SeccionCardAjustes(titulo = "Auto-pausa de ubicación") {
                                Text(
                                    text = "Pausa el radar automáticamente si no usas la app durante el tiempo elegido.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.5.sp
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                SelectorAutoPausaUbicacion(
                                    minutosSeleccionados = minutosInactividad,
                                    onSeleccionar = onMinutosInactividadCambia
                                )
                            }

                            SeccionCardAjustes(titulo = "Ahorro de datos móviles") {
                                FilaSwitchAjustes(
                                    titulo = "Solo texto en datos móviles",
                                    subtitulo = "En conexión celular se envían mensajes ligeros. Fotos e imágenes se reservan para Wi-Fi o Bluetooth.",
                                    checked = soloTextoEnDatosMoviles,
                                    onCheckedChange = onSoloTextoEnDatosMovilesCambia
                                )
                            }
                            SeccionCardAjustes(titulo = "Mensajes por Internet") {
                                FilaSwitchAjustes(
                                    titulo = "Usar relays comunitarios",
                                    subtitulo = "Permite mensajes cifrados a contactos conocidos. El relay ve tu IP, el horario y las etiquetas de buzón.",
                                    checked = relayActivo,
                                    onCheckedChange = onRelayActivoCambia
                                )
                            }
                        }

                        SeccionAjustes.CUENTA -> {
                            val context = LocalContext.current
                            if (onGestionarIdentidad != null) {
                                SeccionCardAjustes(titulo = "Seguridad") {
                                    FilaAccionAjustes(
                                        titulo = "Identidad soberana local",
                                        subtitulo = "Gestionar llaves criptográficas y respaldo",
                                        onClick = onGestionarIdentidad
                                    )
                                }
                            }

                            SeccionCardAjustes(titulo = "Información legal") {
                                FilaAccionAjustes(
                                    titulo = "Términos y condiciones",
                                    subtitulo = "Normas de uso y convivencia en Aréte",
                                    onClick = { mostrarEula = true }
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    color = colorBorde
                                )
                                FilaAccionAjustes(
                                    titulo = "Política de privacidad (Web)",
                                    subtitulo = "Consultar documento oficial en GitHub",
                                    onClick = {
                                        val intent = Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://github.com/Nehreah/Arete/blob/main/docs/POLITICA_PRIVACIDAD.md")
                                        )
                                        runCatching { context.startActivity(intent) }
                                    }
                                )
                            }

                            SeccionCardAjustes(titulo = "Sesión") {
                                FilaAccionAjustes(
                                    titulo = "Cerrar sesión",
                                    subtitulo = "Salir de esta cuenta en el dispositivo",
                                    onClick = {
                                        onDismiss()
                                        onCerrarSesion()
                                    }
                                )
                            }

                            OutlinedButton(
                                onClick = { mostrarConfirmarEliminar = true },
                                shape = RoundedCornerShape(999.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Eliminar cuenta y datos",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            Text(
                                text = "Aréte · Versión Alpha (No lanzada)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                            )
                        }
                    }
                }

                // ── Barra inferior fija para guardar cambios de perfil ──────
                if (seccionActual == SeccionAjustes.PERFIL || hayCambiosTexto || guardando) {
                    HorizontalDivider(color = colorBorde)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                    ) {
                        if (guardando) {
                            RadarLoading(modifier = Modifier.height(44.dp))
                        } else {
                            Button(
                                onClick = {
                                    onGuardar()
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                            ) {
                                Text(
                                    text = if (hayCambiosTexto) "Guardar cambios" else "Listo",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (mostrarEula) {
        DialogoEulaNormas(
            onDismiss = { mostrarEula = false },
            onAceptar = { mostrarEula = false }
        )
    }

    if (mostrarConfirmarEliminar) {
        DialogoConfirmarEliminarCuenta(
            onDismiss = { mostrarConfirmarEliminar = false },
            onConfirmar = {
                mostrarConfirmarEliminar = false
                onDismiss()
                onEliminarCuenta()
            }
        )
    }
}

@Composable
private fun SeccionCardAjustes(
    titulo: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().pixelCorners(MaterialTheme.colorScheme.primary.copy(alpha = .30f)),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = titulo,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.3.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun FilaAccionAjustes(
    titulo: String,
    subtitulo: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = titulo,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitulo,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
        Text(
            text = "›",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 10.dp)
        )
    }
}

@Composable
private fun FilaSwitchAjustes(
    titulo: String,
    subtitulo: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = titulo,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitulo,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
internal fun SelectorVisibilidadSocial(
    seleccionado: Visibilidad,
    onSeleccionar: (Visibilidad) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        BotonPildoraVisibilidad(
            texto = "Visible",
            activo = seleccionado == Visibilidad.VISIBLE,
            onClick = { onSeleccionar(Visibilidad.VISIBLE) },
            modifier = Modifier.weight(1f)
        )
        BotonPildoraVisibilidad(
            texto = "Aprox.",
            activo = seleccionado == Visibilidad.APROXIMADA,
            onClick = { onSeleccionar(Visibilidad.APROXIMADA) },
            modifier = Modifier.weight(1f)
        )
        BotonPildoraVisibilidad(
            texto = "Oculto",
            activo = seleccionado == Visibilidad.INVISIBLE,
            onClick = { onSeleccionar(Visibilidad.INVISIBLE) },
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * Perfil público: cualquier persona ve tus estados, fotos y librería.
 * Perfil privado: solo tus amistades. Las cartas siempre son solo entre quien las escribe y quien las recibe.
 */
@Composable
internal fun SelectorPrivacidadPerfil(
    privado: Boolean,
    onCambia: (Boolean) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BotonPildoraVisibilidad(
                texto = "Público",
                activo = !privado,
                onClick = { onCambia(false) },
                modifier = Modifier.weight(1f)
            )
            BotonPildoraVisibilidad(
                texto = "Privado",
                activo = privado,
                onClick = { onCambia(true) },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (privado) {
                "Solo tus amistades ven tu bitácora y tu librería."
            } else {
                "Cualquier persona puede ver tu bitácora y tu librería."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp
        )
    }
}

/**
 * Si está activado, quienes estén cerca de ti por Bluetooth reciben los lugares y eventos PÚBLICOS que
 * descubriste (los ven 24 h). Lo que otros comparten contigo siempre lo recibes.
 */
@Composable
internal fun SelectorCompartirPorCercania(
    activado: Boolean,
    onCambia: (Boolean) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BotonPildoraVisibilidad(
                texto = "Activado",
                activo = activado,
                onClick = { onCambia(true) },
                modifier = Modifier.weight(1f)
            )
            BotonPildoraVisibilidad(
                texto = "Desactivado",
                activo = !activado,
                onClick = { onCambia(false) },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (activado) {
                "Quien se cruce contigo por Bluetooth recibe los lugares y eventos públicos que descubriste."
            } else {
                "No compartes lo que descubriste. Igual recibes lo que otros compartan contigo."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp
        )
    }
}

@Composable
internal fun BotonPildoraVisibilidad(
    texto: String,
    activo: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fondo by animateColorAsState(
        targetValue = if (activo) MaterialTheme.colorScheme.primary.copy(alpha = 0.13f) else Color.Transparent,
        animationSpec = tween(180),
        label = "pildora_bg"
    )
    val textoColor by animateColorAsState(
        targetValue = if (activo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(180),
        label = "pildora_fg"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(fondo)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = texto,
            color = textoColor,
            fontSize = 12.sp,
            fontWeight = if (activo) FontWeight.Bold else FontWeight.Medium
        )
    }
}

/** Selector de píldoras para la duración de la auto-pausa de ubicación por inactividad. */
@Composable
internal fun SelectorAutoPausaUbicacion(
    minutosSeleccionados: Int,
    onSeleccionar: (Int) -> Unit
) {
    val opciones = listOf(
        15 to "15 min",
        30 to "30 min",
        60 to "1 hora",
        0 to "Nunca"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        opciones.forEach { (minutos, etiqueta) ->
            BotonPildoraVisibilidad(
                texto = etiqueta,
                activo = minutosSeleccionados == minutos,
                onClick = { onSeleccionar(minutos) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}
