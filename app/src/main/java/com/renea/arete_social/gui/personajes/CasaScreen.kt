package com.renea.arete_social.gui.personajes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.personajes.logic.MotorCasa
import com.renea.arete_social.feature.personajes.model.escena.CasaSnapshot
import com.renea.arete_social.feature.personajes.model.escena.CatalogoObjetosCasa
import com.renea.arete_social.feature.personajes.model.escena.CategoriaObjeto
import com.renea.arete_social.feature.personajes.model.escena.CoordenadaTile
import com.renea.arete_social.feature.personajes.model.escena.ObjetoCatalogo
import com.renea.arete_social.feature.personajes.model.escena.ObjetoColocado
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.gui.mapa.MimiMapaSprite
import com.renea.arete_social.gui.tamagotchi.PetIcons
import com.renea.arete_social.gui.tamagotchi.theme.DangerRed
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import com.renea.arete_social.gui.theme.AreteDimens
import com.renea.arete_social.gui.theme.RadarScaffold
import java.util.UUID

/**
 * Pantalla interactiva de la Casa de Michi con estética minimalista ("Santuario Táctico").
 * Permite:
 * 1. Convivencia: interactuar con los muebles colocados y ver a Michi en su habitación.
 * 2. Decoración: tocar un mueble del catálogo para elegir celda destino en la cuadrícula 8x8,
 *    o añadirlo rápido en el primer espacio libre.
 */
@Composable
fun CasaScreen(
    pet: PetEntity,
    casaInicial: CasaSnapshot,
    onGuardarCasa: (CasaSnapshot) -> Unit,
    onActualizarPet: (PetEntity) -> Unit,
    onRegresar: () -> Unit,
    modifier: Modifier = Modifier
) {
    var casaActual by remember { mutableStateOf(casaInicial) }
    var modoEditor by remember { mutableStateOf(false) }
    var itemPendienteColocar by remember { mutableStateOf<ObjetoCatalogo?>(null) }
    var mensajeInteraccion by remember { mutableStateOf<String?>(null) }
    var objetoSeleccionadoParaAccion by remember { mutableStateOf<ObjetoColocado?>(null) }
    var errorColocacion by remember { mutableStateOf<String?>(null) }

    val scheme = MaterialTheme.colorScheme
    val esOscuro = scheme.background.luminance() < 0.5f

    val animLoop = rememberInfiniteTransition(label = "casaMichi")
    val tiempoSeg by animLoop.animateFloat(
        initialValue = 0f,
        targetValue = 60f,
        animationSpec = infiniteRepeatable(tween(60_000, easing = LinearEasing), RepeatMode.Restart),
        label = "t"
    )

    val celdaMichi = remember(casaActual.objetos) {
        encontrarCeldaLibreMichi(casaActual.objetos)
    }

    RadarScaffold(
        titulo = "Casa de ${pet.name}",
        onAtras = onRegresar,
        acciones = {
            val activoColor = if (modoEditor) PetPalette.Health else scheme.primary
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(activoColor.copy(alpha = 0.14f))
                    .border(0.75.dp, activoColor.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .clickable(role = Role.Button) {
                        if (modoEditor) {
                            onGuardarCasa(casaActual)
                            mensajeInteraccion = "Distribución guardada."
                        }
                        modoEditor = !modoEditor
                        itemPendienteColocar = null
                        objetoSeleccionadoParaAccion = null
                        errorColocacion = null
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = if (modoEditor) "Guardar" else "Decorar",
                    color = activoColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = AreteDimens.space4, vertical = AreteDimens.space3),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // ── HUD Rápido de Estado de Michi ───────────────────────────────
            val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (neon.isDark) neon.surfaceDeep else scheme.surface)
                    .border(1.dp, neon.borderSubtle, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatBadge("Energía", "${pet.energy}%", PetPalette.Energy)
                StatBadge("Comida", "${pet.hunger}%", PetPalette.Hunger)
                StatBadge("Higiene", "${pet.hygiene}%", PetPalette.Hygiene)
                StatBadge("Ánimo", "${pet.happiness}%", PetPalette.Mood)
            }

            AnimatedVisibility(visible = mensajeInteraccion != null) {
                Text(
                    text = mensajeInteraccion.orEmpty(),
                    color = PetPalette.Health,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            AnimatedVisibility(visible = errorColocacion != null) {
                Text(
                    text = errorColocacion.orEmpty(),
                    color = DangerRed,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            // ── Habitación 8x8 limpia sobre Canvas ──────────────────────────
            val pisoColor = if (esOscuro) Color(0xFF171D2B) else Color(0xFFF3F6FA)
            val lineaGrid = if (esOscuro) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.08f)
            val formaHabitacion = RoundedCornerShape(20.dp)

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(formaHabitacion)
                    .background(pisoColor)
                    .border(
                        width = if (modoEditor) 1.25.dp else 0.75.dp,
                        color = if (modoEditor) PetPalette.NeonGold.copy(alpha = 0.7f) else scheme.outline.copy(alpha = 0.35f),
                        shape = formaHabitacion
                    )
                    .pointerInput(modoEditor, itemPendienteColocar, casaActual.objetos) {
                        detectTapGestures { offset ->
                            if (!modoEditor) return@detectTapGestures
                            val pendiente = itemPendienteColocar ?: return@detectTapGestures
                            val cellPx = size.width / MotorCasa.GRID_TAMANO.toFloat()
                            val tx = (offset.x / cellPx).toInt().coerceIn(0, MotorCasa.GRID_TAMANO - 1)
                            val ty = (offset.y / cellPx).toInt().coerceIn(0, MotorCasa.GRID_TAMANO - 1)
                            val nuevo = ObjetoColocado(
                                instanciaId = UUID.randomUUID().toString(),
                                catalogoId = pendiente.id,
                                x = tx,
                                y = ty
                            )
                            val res = MotorCasa.validarColocacion(casaActual.objetos, nuevo)
                            if (res.exito) {
                                casaActual = casaActual.copy(objetos = casaActual.objetos + nuevo)
                                itemPendienteColocar = null
                                errorColocacion = null
                                mensajeInteraccion = "Colocado: ${pendiente.nombre}"
                            } else {
                                errorColocacion = res.motivo
                            }
                        }
                    }
            ) {
                val cellSize = maxWidth / MotorCasa.GRID_TAMANO

                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (modoEditor) {
                        val step = size.width / MotorCasa.GRID_TAMANO
                        for (i in 1 until MotorCasa.GRID_TAMANO) {
                            drawLine(lineaGrid, Offset(step * i, 0f), Offset(step * i, size.height), 1.dp.toPx())
                            drawLine(lineaGrid, Offset(0f, step * i), Offset(size.width, step * i), 1.dp.toPx())
                        }
                    }
                }

                // Objetos colocados en la habitación
                for (obj in casaActual.objetos) {
                    val def = CatalogoObjetosCasa.obtenerPorId(obj.catalogoId) ?: continue
                    val anchoPx = cellSize * def.anchoTiles
                    val altoPx = cellSize * def.altoTiles
                    val acentoObj = colorCategoria(def.categoria)
                    val seleccionado = objetoSeleccionadoParaAccion?.instanciaId == obj.instanciaId

                    Box(
                        modifier = Modifier
                            .size(width = anchoPx, height = altoPx)
                            .align(Alignment.TopStart)
                            .padding(start = cellSize * obj.x + 3.dp, top = cellSize * obj.y + 3.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(scheme.surface)
                            .border(
                                width = if (seleccionado) 1.5.dp else 0.75.dp,
                                color = if (seleccionado) scheme.primary else acentoObj.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                if (modoEditor) {
                                    casaActual = casaActual.copy(
                                        objetos = casaActual.objetos.filter { it.instanciaId != obj.instanciaId }
                                    )
                                    errorColocacion = null
                                    mensajeInteraccion = "${def.nombre} retirado."
                                } else {
                                    objetoSeleccionadoParaAccion = obj
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(acentoObj)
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
                            if (modoEditor) {
                                Text(
                                    text = "Quitar",
                                    color = DangerRed,
                                    fontSize = 7.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Michi viva en una celda libre de su casa
                if (celdaMichi != null) {
                    Box(
                        modifier = Modifier
                            .size(cellSize)
                            .align(Alignment.TopStart)
                            .padding(start = cellSize * celdaMichi.x, top = cellSize * celdaMichi.y),
                        contentAlignment = Alignment.Center
                    ) {
                        MimiMapaSprite(
                            semilla = pet.ownerId,
                            tiempoSegundos = { tiempoSeg },
                            caminando = { false },
                            modifier = Modifier.size(cellSize * 0.82f)
                        )
                    }
                }
            }

            // ── Panel Inferior Dinámico ──────────────────────────────────────
            if (modoEditor) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (itemPendienteColocar != null) {
                            "Toca una celda libre para ubicar: ${itemPendienteColocar?.nombre}"
                        } else {
                            "Catálogo (${casaActual.objetos.size}/${MotorCasa.MAX_OBJETOS})"
                        },
                        color = if (itemPendienteColocar != null) PetPalette.NeonGold else scheme.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (itemPendienteColocar != null) {
                        Text(
                            text = "Auto",
                            color = scheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable {
                                    val item = itemPendienteColocar ?: return@clickable
                                    val libre = encontrarPrimerLugarLibre(casaActual.objetos, item)
                                    if (libre == null) {
                                        errorColocacion = "No hay espacio libre para '${item.nombre}'."
                                    } else {
                                        val nuevo = ObjetoColocado(UUID.randomUUID().toString(), item.id, libre.first, libre.second)
                                        val res = MotorCasa.validarColocacion(casaActual.objetos, nuevo)
                                        if (res.exito) {
                                            casaActual = casaActual.copy(objetos = casaActual.objetos + nuevo)
                                            errorColocacion = null
                                        } else {
                                            errorColocacion = res.motivo
                                        }
                                    }
                                    itemPendienteColocar = null
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(CatalogoObjetosCasa.todos()) { item ->
                        val seleccionado = itemPendienteColocar?.id == item.id
                        ItemCatalogoCard(
                            item = item,
                            seleccionado = seleccionado,
                            onSeleccionar = {
                                errorColocacion = null
                                itemPendienteColocar = if (seleccionado) null else item
                            }
                        )
                    }
                }
            } else {
                val sel = objetoSeleccionadoParaAccion
                if (sel != null) {
                    val def = CatalogoObjetosCasa.obtenerPorId(sel.catalogoId)
                    val forma = RoundedCornerShape(16.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(forma)
                            .background(scheme.surface)
                            .border(0.75.dp, scheme.outline.copy(alpha = 0.35f), forma)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = def?.nombre ?: "Objeto",
                                color = scheme.onSurface,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { objetoSeleccionadoParaAccion = null },
                                contentAlignment = Alignment.Center
                            ) {
                                PetIcons.Close(Modifier.size(14.dp), scheme.onSurfaceVariant)
                            }
                        }
                        Text(
                            text = def?.descripcion.orEmpty(),
                            color = scheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            def?.acciones?.forEach { accion ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(scheme.primary)
                                        .clickable(role = Role.Button) {
                                            val (petActualizada, msg) = MotorCasa.ejecutarAccionObjeto(pet, accion)
                                            onActualizarPet(petActualizada)
                                            mensajeInteraccion = msg
                                        }
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(accion.titulo, fontSize = 12.sp, color = scheme.onPrimary, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Toca un mueble para usarlo o pulsa «Decorar» para personalizar la habitación.",
                            color = scheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

internal fun colorCategoria(categoria: CategoriaObjeto): Color = when (categoria) {
    CategoriaObjeto.DESCANSO -> PetPalette.Energy
    CategoriaObjeto.ALIMENTACION -> PetPalette.Hunger
    CategoriaObjeto.HIGIENE -> PetPalette.Hygiene
    CategoriaObjeto.DIVERSION -> PetPalette.Mood
    CategoriaObjeto.MUEBLE -> PetPalette.NeonCyan
    CategoriaObjeto.DECORACION -> PetPalette.Health
}

@Composable
private fun StatBadge(nombre: String, valor: String, color: Color) {
    val scheme = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(nombre, fontSize = 10.sp, color = scheme.onSurfaceVariant)
        Text(valor, fontSize = 12.5.sp, color = color, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ItemCatalogoCard(
    item: ObjetoCatalogo,
    seleccionado: Boolean,
    onSeleccionar: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val acento = colorCategoria(item.categoria)
    val forma = RoundedCornerShape(12.dp)
    Column(
        modifier = Modifier
            .width(116.dp)
            .clip(forma)
            .background(if (seleccionado) acento.copy(alpha = 0.14f) else scheme.surface)
            .border(
                width = if (seleccionado) 1.25.dp else 0.75.dp,
                color = if (seleccionado) acento else scheme.outline.copy(alpha = 0.3f),
                shape = forma
            )
            .clickable(onClick = onSeleccionar)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = item.nombre,
            color = scheme.onSurface,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${item.anchoTiles}x${item.altoTiles} · Nv.${item.nivelMinimo}",
            color = scheme.onSurfaceVariant,
            fontSize = 9.5.sp
        )
        Text(
            text = if (seleccionado) "Toca celda" else "Elegir",
            color = acento,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun encontrarCeldaLibreMichi(objetos: List<ObjetoColocado>): CoordenadaTile? {
    val ocupadas = objetos.flatMap { obj ->
        val def = CatalogoObjetosCasa.obtenerPorId(obj.catalogoId) ?: return@flatMap emptyList()
        obj.celdasOcupadas(def.anchoTiles, def.altoTiles)
    }.toSet()
    val centro = listOf(
        CoordenadaTile(3, 3), CoordenadaTile(4, 3), CoordenadaTile(3, 4), CoordenadaTile(4, 4)
    )
    centro.firstOrNull { it !in ocupadas }?.let { return it }
    for (y in 0 until MotorCasa.GRID_TAMANO) {
        for (x in 0 until MotorCasa.GRID_TAMANO) {
            val c = CoordenadaTile(x, y)
            if (c !in ocupadas) return c
        }
    }
    return null
}

private fun encontrarPrimerLugarLibre(
    objetosExistentes: List<ObjetoColocado>,
    item: ObjetoCatalogo
): Pair<Int, Int>? {
    for (y in 0 until MotorCasa.GRID_TAMANO) {
        for (x in 0 until MotorCasa.GRID_TAMANO) {
            val candidato = ObjetoColocado(
                instanciaId = "test_lugar",
                catalogoId = item.id,
                x = x,
                y = y
            )
            if (MotorCasa.validarColocacion(objetosExistentes, candidato, ignorarInstanciaId = "test_lugar").exito) {
                return Pair(x, y)
            }
        }
    }
    return null
}
