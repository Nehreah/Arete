package com.renea.arete_social.gui.personajes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.personajes.logic.MotorCasa
import com.renea.arete_social.feature.personajes.logic.ValidadorTextoSocial
import com.renea.arete_social.feature.personajes.model.escena.AccionObjeto
import com.renea.arete_social.feature.personajes.model.escena.CatalogoObjetosCasa
import com.renea.arete_social.feature.personajes.model.escena.ObjetoColocado
import com.renea.arete_social.feature.personajes.model.visita.VisitaResultado
import com.renea.arete_social.gui.tamagotchi.theme.DangerRed
import com.renea.arete_social.gui.theme.AreteDimens
import com.renea.arete_social.gui.theme.RadarButton
import com.renea.arete_social.gui.theme.RadarScaffold

/**
 * Pantalla de visualización en modo lectura de la casa de un amigo visitado,
 * unificada al sistema de diseño minimalista de Aréte.
 */
@Composable
fun CasaVisitaScreen(
    resultadoVisita: VisitaResultado,
    onCompletarVisita: (accion: AccionObjeto, objetoCatalogoId: String?, nota: String?) -> Unit,
    onRegresar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val esOscuro = scheme.background.luminance() < 0.5f

    var objetoSeleccionado by remember { mutableStateOf<ObjetoColocado?>(null) }
    var textoNota by remember { mutableStateOf("") }
    var errorNota by remember { mutableStateOf<String?>(null) }
    var accionElegida by remember { mutableStateOf(AccionObjeto.JUGAR) }

    RadarScaffold(
        titulo = "Casa de ${resultadoVisita.anfitrionNombre}",
        onAtras = onRegresar,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = AreteDimens.space4, vertical = AreteDimens.space3),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Modo visitante · Toca un objeto para interactuar y deja una nota",
                color = scheme.onSurfaceVariant,
                fontSize = 12.sp
            )

            val pisoColor = if (esOscuro) Color(0xFF171D2B) else Color(0xFFF3F6FA)
            val formaHabitacion = RoundedCornerShape(20.dp)

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(formaHabitacion)
                    .background(pisoColor)
                    .border(0.75.dp, scheme.outline.copy(alpha = 0.35f), formaHabitacion)
            ) {
                val cellSize = maxWidth / MotorCasa.GRID_TAMANO

                for (obj in resultadoVisita.casaSnapshot.objetos) {
                    val def = CatalogoObjetosCasa.obtenerPorId(obj.catalogoId) ?: continue
                    val anchoPx = cellSize * def.anchoTiles
                    val altoPx = cellSize * def.altoTiles
                    val acento = colorCategoria(def.categoria)
                    val esSeleccionado = objetoSeleccionado?.instanciaId == obj.instanciaId

                    Box(
                        modifier = Modifier
                            .size(width = anchoPx, height = altoPx)
                            .align(Alignment.TopStart)
                            .padding(start = cellSize * obj.x + 3.dp, top = cellSize * obj.y + 3.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (esSeleccionado) scheme.primary.copy(alpha = 0.14f) else scheme.surface)
                            .border(
                                width = if (esSeleccionado) 1.5.dp else 0.75.dp,
                                color = if (esSeleccionado) scheme.primary else acento.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                objetoSeleccionado = obj
                                accionElegida = def.acciones.firstOrNull() ?: AccionObjeto.JUGAR
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(acento)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = def.nombre,
                                color = scheme.onSurface,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            // Panel de Interacción y Recibo
            val formaTarjeta = RoundedCornerShape(16.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(formaTarjeta)
                    .background(scheme.surface)
                    .border(0.75.dp, scheme.outline.copy(alpha = 0.3f), formaTarjeta)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Dejar nota o saludo",
                    color = scheme.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = textoNota,
                    onValueChange = {
                        textoNota = it.take(120)
                        errorNota = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Escribe un mensaje amistoso (máx. 120 caracteres)…", fontSize = 12.sp) },
                    shape = RoundedCornerShape(12.dp),
                    singleLine = true
                )

                if (errorNota != null) {
                    Text(
                        text = errorNota.orEmpty(),
                        color = DangerRed,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(Modifier.height(2.dp))

                RadarButton(
                    texto = "Sellar visita y guardar recuerdo",
                    onClick = {
                        val valRes = if (textoNota.isNotBlank()) {
                            ValidadorTextoSocial.validar(textoNota)
                        } else null

                        if (valRes != null && !valRes.esValido) {
                            errorNota = valRes.mensajeError
                            return@RadarButton
                        }

                        val notaFinal = valRes?.textoLimpio?.takeIf { it.isNotBlank() } ?: "¡Visité tu casa y la pasé genial!"
                        onCompletarVisita(
                            accionElegida,
                            objetoSeleccionado?.catalogoId,
                            notaFinal
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
