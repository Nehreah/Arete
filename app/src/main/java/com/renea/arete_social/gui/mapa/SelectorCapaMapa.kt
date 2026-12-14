package com.renea.arete_social.gui.mapa

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.renea.arete_social.gui.mapa.osm.CapaMapa

/**
 * Botón único de **Mapa**.
 *
 * Al pulsarlo se despliega, justo debajo, un menú con las capas disponibles (cambiar de mapa) y la
 * opción de **descargar el mapa** para usarlo sin internet. Se cierra al elegir una opción o al
 * tocar fuera del menú.
 */
@Composable
fun SelectorCapaMapa(
    capaActual: CapaMapa,
    onCapaSeleccionada: (CapaMapa) -> Unit,
    onDescargarMapa: () -> Unit,
    modifier: Modifier = Modifier
) {
    var abierto by remember { mutableStateOf(false) }
    val colorPrimario = MaterialTheme.colorScheme.primary
    val colorSuperficie = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
    val colorBorde = if (abierto) colorPrimario.copy(alpha = 0.75f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)

    Box(modifier = modifier, contentAlignment = Alignment.TopEnd) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .shadow(6.dp, CircleShape, spotColor = Color.Black.copy(alpha = 0.16f))
                .clip(CircleShape)
                .background(if (abierto) colorPrimario.copy(alpha = 0.15f) else colorSuperficie)
                .border(if (abierto) 1.3.dp else 0.8.dp, colorBorde, CircleShape)
                .clickable { abierto = !abierto }
                .semantics { contentDescription = "Mapa: cambiar de mapa o descargar" },
            contentAlignment = Alignment.Center
        ) {
            Text(capaActual.icono, fontSize = 18.sp)
        }

        MenuCapasPopup(
            abierto = abierto,
            onDismissRequest = { abierto = false },
            capaActual = capaActual,
            onCapaSeleccionada = {
                onCapaSeleccionada(it)
                abierto = false
            },
            onDescargarMapa = {
                abierto = false
                onDescargarMapa()
            }
        )
    }
}

/**
 * Menú desplegable de capas, orientación, decoración estacional y descarga offline.
 */
@Composable
fun MenuCapasPopup(
    abierto: Boolean,
    onDismissRequest: () -> Unit,
    capaActual: CapaMapa,
    onCapaSeleccionada: (CapaMapa) -> Unit,
    onDescargarMapa: () -> Unit,
    offsetY: androidx.compose.ui.unit.Dp = 52.dp,
    mostrarOpcionDiciembre: Boolean = false,
    decoracionDiciembreActiva: Boolean = true,
    onAlternarDecoracionDiciembre: () -> Unit = {},
    giroConBrujula: Boolean = false,
    onCambiarGiroConBrujula: ((Boolean) -> Unit)? = null
) {
    val separacionPx = with(LocalDensity.current) { offsetY.roundToPx() }

    if (abierto) {
        Popup(
            alignment = Alignment.TopEnd,
            offset = IntOffset(0, separacionPx),
            onDismissRequest = onDismissRequest,
            properties = PopupProperties(focusable = true)
        ) {
            val visible = remember { MutableTransitionState(false).apply { targetState = true } }
            AnimatedVisibility(
                visibleState = visible,
                enter = fadeIn() + slideInVertically { -it / 4 }
            ) {
                val colorPrimario = MaterialTheme.colorScheme.primary
                val colorBorde = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                    tonalElevation = 8.dp,
                    shadowElevation = 16.dp,
                    border = BorderStroke(0.8.dp, colorBorde),
                    modifier = Modifier.width(248.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Estilo de mapa",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.4.sp
                        )

                        // Cuadrícula 2×2 minimalista para los 4 estilos de mapa
                        val filas = remember { CapaMapa.entries.chunked(2) }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            filas.forEach { fila ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    fila.forEach { capa ->
                                        val activa = capa == capaActual
                                        val formaTarjeta = RoundedCornerShape(14.dp)
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(formaTarjeta)
                                                .background(
                                                    if (activa) colorPrimario.copy(alpha = 0.12f)
                                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
                                                )
                                                .border(
                                                    width = if (activa) 1.2.dp else 0.7.dp,
                                                    color = if (activa) colorPrimario.copy(alpha = 0.75f)
                                                    else colorBorde,
                                                    shape = formaTarjeta
                                                )
                                                .clickable { onCapaSeleccionada(capa) }
                                                .padding(vertical = 10.dp, horizontal = 8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(capa.icono, fontSize = 19.sp)
                                            Text(
                                                text = capa.etiqueta,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (activa) FontWeight.Bold else FontWeight.Medium,
                                                color = if (activa) colorPrimario else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (onCambiarGiroConBrujula != null) {
                            HorizontalDivider(color = colorBorde)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .toggleable(
                                        value = giroConBrujula,
                                        role = Role.Switch,
                                        onValueChange = onCambiarGiroConBrujula
                                    )
                                    .padding(horizontal = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Girar con la brújula",
                                    modifier = Modifier.weight(1f),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Switch(checked = giroConBrujula, onCheckedChange = null)
                            }
                        }

                        if (mostrarOpcionDiciembre) {
                            HorizontalDivider(color = colorBorde)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (decoracionDiciembreActiva) colorPrimario.copy(alpha = 0.10f)
                                        else Color.Transparent
                                    )
                                    .clickable { onAlternarDecoracionDiciembre() }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("🎆", fontSize = 16.sp)
                                    Text(
                                        text = "Ambiente diciembre",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Surface(
                                    color = if (decoracionDiciembreActiva) colorPrimario.copy(alpha = 0.16f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        text = if (decoracionDiciembreActiva) "Activa" else "Oculta",
                                        color = if (decoracionDiciembreActiva) colorPrimario
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = colorBorde)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f))
                                .clickable { onDescargarMapa() }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("📥", fontSize = 16.sp)
                            Column {
                                Text(
                                    text = "Descargar zona",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Usar mapa sin conexión",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
