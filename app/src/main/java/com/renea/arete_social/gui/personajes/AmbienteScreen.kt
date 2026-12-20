package com.renea.arete_social.gui.personajes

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.personajes.logic.MotorAmbiente
import com.renea.arete_social.feature.personajes.model.ambiente.AccionAmbiente
import com.renea.arete_social.feature.personajes.model.ambiente.CatalogoAmbientes
import com.renea.arete_social.feature.personajes.model.ambiente.PersonajeEnAmbiente
import com.renea.arete_social.feature.personajes.model.ambiente.TipoAmbiente
import com.renea.arete_social.gui.mapa.MimiMapaSprite
import com.renea.arete_social.gui.tamagotchi.PetIcons
import com.renea.arete_social.gui.tamagotchi.theme.DangerRed
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import com.renea.arete_social.gui.theme.AreteDimens
import com.renea.arete_social.gui.theme.RadarScaffold

/**
 * Pantalla del Ambiente Compartido (Parque, Gimnasio, Cafetería) con estética minimalista:
 *  - Respeta el tema Claro/Oscuro.
 *  - Renderiza los personajes con [MimiMapaSprite] animados según su identidad.
 *  - Selector superior fluido entre ambientes.
 */
@Composable
fun AmbienteScreen(
    motor: MotorAmbiente,
    onVolver: () -> Unit,
    onCambiarAmbiente: ((TipoAmbiente) -> Unit)? = null,
    onBloquearUsuario: ((String) -> Unit)? = null
) {
    val motorActual = remember(motor) { motor }
    var personajeSeleccionado by remember(motor) { mutableStateOf<PersonajeEnAmbiente?>(null) }
    var menuSeguridadVisible by remember { mutableStateOf(false) }
    var mensajeFeedback by remember(motor) { mutableStateOf<String?>(null) }

    val participantes = motorActual.participantes
    val miOwnerId = motorActual.miPersonaje.ownerId
    val definicion = motorActual.definicion
    val scheme = MaterialTheme.colorScheme
    val esOscuro = scheme.background.luminance() < 0.5f

    val animLoop = rememberInfiniteTransition(label = "ambienteLoop")
    val tiempoSeg by animLoop.animateFloat(
        initialValue = 0f,
        targetValue = 60f,
        animationSpec = infiniteRepeatable(tween(60_000, easing = LinearEasing), RepeatMode.Restart),
        label = "t"
    )

    RadarScaffold(
        titulo = definicion.nombre,
        onAtras = {
            motorActual.salir()
            onVolver()
        },
        acciones = {
            Text(
                text = "${participantes.size}/${definicion.aforoMaximo}",
                color = if (participantes.size >= definicion.aforoMaximo) DangerRed else PetPalette.Health,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 6.dp)
            )
            Box {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(scheme.background)
                        .clickable { menuSeguridadVisible = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text("•••", color = scheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                DropdownMenu(
                    expanded = menuSeguridadVisible,
                    onDismissRequest = { menuSeguridadVisible = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Salir de la sala") },
                        onClick = {
                            menuSeguridadVisible = false
                            motorActual.salir()
                            onVolver()
                        }
                    )
                    personajeSeleccionado?.let { target ->
                        if (target.ownerId != miOwnerId) {
                            val estaSilenciado = motorActual.estaSilenciado(target.ownerId)
                            DropdownMenuItem(
                                text = { Text(if (estaSilenciado) "Desilenciar a ${target.nombre}" else "Silenciar a ${target.nombre}") },
                                onClick = {
                                    menuSeguridadVisible = false
                                    if (estaSilenciado) {
                                        motorActual.desilenciar(target.ownerId)
                                        mensajeFeedback = "Has desilenciado a ${target.nombre}"
                                    } else {
                                        motorActual.silenciar(target.ownerId)
                                        mensajeFeedback = "Has silenciado a ${target.nombre}"
                                    }
                                }
                            )
                            onBloquearUsuario?.let { bloquear ->
                                DropdownMenuItem(
                                    text = { Text("Bloquear a ${target.nombre}", color = DangerRed) },
                                    onClick = {
                                        menuSeguridadVisible = false
                                        bloquear(target.ownerId)
                                        mensajeFeedback = "${target.nombre} ha sido bloqueado"
                                        motorActual.salir()
                                        onVolver()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = AreteDimens.space4, vertical = AreteDimens.space3),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // ── Selector de Ambientes ────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.outline.copy(alpha = 0.14f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CatalogoAmbientes.TODOS.forEach { amb ->
                    val esActual = amb.tipo == definicion.tipo
                    val nombreCorto = when (amb.tipo) {
                        TipoAmbiente.PARQUE -> "Parque"
                        TipoAmbiente.GIMNASIO -> "Gimnasio"
                        TipoAmbiente.CAFETERIA -> "Cafetería"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (esActual) scheme.surface else Color.Transparent)
                            .clickable(enabled = !esActual && onCambiarAmbiente != null) {
                                onCambiarAmbiente?.invoke(amb.tipo)
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = nombreCorto,
                            fontSize = 12.sp,
                            fontWeight = if (esActual) FontWeight.Bold else FontWeight.Medium,
                            color = if (esActual) scheme.onSurface else scheme.onSurfaceVariant
                        )
                    }
                }
            }

            // ── Feedback Temporal ────────────────────────────────────────────
            mensajeFeedback?.let { msg ->
                val forma = RoundedCornerShape(12.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(forma)
                        .background(scheme.surface)
                        .border(0.75.dp, scheme.primary.copy(alpha = 0.4f), forma)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = msg,
                        color = scheme.onSurface,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable { mensajeFeedback = null },
                        contentAlignment = Alignment.Center
                    ) {
                        PetIcons.Close(Modifier.size(12.dp), scheme.onSurfaceVariant)
                    }
                }
            }

            // ── Escenario del Ambiente ───────────────────────────────────────
            val formaEscenario = RoundedCornerShape(22.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .aspectRatio(1f)
                    .clip(formaEscenario)
                    .background(obtenerFondoAmbiente(definicion.tipo, esOscuro))
                    .border(0.75.dp, scheme.outline.copy(alpha = 0.35f), formaEscenario)
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val tileWidth = maxWidth / definicion.anchoTiles
                    val tileHeight = maxHeight / definicion.altoTiles

                    // Motivo sutil de puntos sobre el piso
                    Canvas(Modifier.fillMaxSize()) {
                        val dotColor = if (esOscuro) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)
                        val sx = size.width / definicion.anchoTiles
                        val sy = size.height / definicion.altoTiles
                        for (gx in 1 until definicion.anchoTiles) {
                            for (gy in 1 until definicion.altoTiles) {
                                drawCircle(dotColor, 1.2.dp.toPx(), Offset(sx * gx, sy * gy))
                            }
                        }
                    }

                    // Objetos fijos del catálogo
                    definicion.objetosFijos.forEach { obj ->
                        val (etiqueta, colorObj) = estiloObjetoAmbiente(obj.catalogoId)
                        Box(
                            modifier = Modifier
                                .size(tileWidth, tileHeight)
                                .align(Alignment.TopStart)
                                .padding(
                                    start = tileWidth * obj.x + 2.dp,
                                    top = tileHeight * obj.y + 2.dp
                                )
                                .clip(RoundedCornerShape(8.dp))
                                .background(scheme.surface.copy(alpha = 0.85f))
                                .border(0.5.dp, colorObj.copy(alpha = 0.45f), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = etiqueta,
                                color = colorObj,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Personajes vivos con MimiMapaSprite
                    participantes.forEach { p ->
                        val esMio = p.ownerId == miOwnerId
                        val estaSeleccionado = p.ownerId == personajeSeleccionado?.ownerId
                        val silenciado = motorActual.estaSilenciado(p.ownerId)

                        Column(
                            modifier = Modifier
                                .size(tileWidth, tileHeight)
                                .align(Alignment.TopStart)
                                .padding(
                                    start = tileWidth * p.posicion.x,
                                    top = tileHeight * p.posicion.y
                                )
                                .clickable {
                                    personajeSeleccionado = if (estaSeleccionado) null else p
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(tileWidth * 0.68f)
                                    .clip(CircleShape)
                                    .then(
                                        if (estaSeleccionado || esMio) {
                                            Modifier.border(
                                                width = if (estaSeleccionado) 1.5.dp else 1.dp,
                                                color = if (estaSeleccionado) scheme.primary else PetPalette.Health,
                                                shape = CircleShape
                                            )
                                        } else Modifier
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (silenciado) {
                                    PetIcons.Close(Modifier.size(14.dp), scheme.onSurfaceVariant)
                                } else {
                                    MimiMapaSprite(
                                        semilla = p.ownerId,
                                        tiempoSegundos = { tiempoSeg },
                                        caminando = { true },
                                        modifier = Modifier.fillMaxSize(0.88f)
                                    )
                                }
                            }
                            Text(
                                text = p.nombre.take(7),
                                fontSize = 8.5.sp,
                                fontWeight = if (esMio) FontWeight.Bold else FontWeight.Medium,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // ── Panel Inferior de Actividades y Moderación ───────────────────
            val seleccionado = personajeSeleccionado
            if (seleccionado != null && seleccionado.ownerId != miOwnerId) {
                val forma = RoundedCornerShape(16.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(forma)
                        .background(scheme.surface)
                        .border(0.75.dp, scheme.outline.copy(alpha = 0.3f), forma)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = seleccionado.nombre,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurface,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Temperamento: ${seleccionado.temperamento.name.lowercase().replaceFirstChar { it.uppercase() }}",
                                fontSize = 11.5.sp,
                                color = scheme.onSurfaceVariant
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable { personajeSeleccionado = null },
                            contentAlignment = Alignment.Center
                        ) {
                            PetIcons.Close(Modifier.size(14.dp), scheme.onSurfaceVariant)
                        }
                    }

                    Text(
                        text = "Actividad compartida:",
                        fontSize = 12.sp,
                        color = PetPalette.Health,
                        fontWeight = FontWeight.SemiBold
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(definicion.accionesDisponibles) { accion ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(scheme.primary)
                                    .clickable(role = Role.Button) {
                                        val res = motorActual.iniciarActividadConjunta(seleccionado.ownerId, accion)
                                        mensajeFeedback = if (res != null) {
                                            "¡Actividad «${accion.titulo}» completada con ${seleccionado.nombre}!"
                                        } else {
                                            "Límite diario alcanzado para esta actividad."
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(text = accion.titulo, fontSize = 11.5.sp, color = scheme.onPrimary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            } else {
                PanelAccionesIndividuales(motorActual, definicion.accionesDisponibles) { nuevaAccion ->
                    motorActual.cambiarAccion(nuevaAccion)
                    mensajeFeedback = "Realizando: ${nuevaAccion.titulo}"
                }
            }
        }
    }
}

@Composable
private fun PanelAccionesIndividuales(
    motor: MotorAmbiente,
    acciones: List<AccionAmbiente>,
    onAccionSeleccionada: (AccionAmbiente) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(scheme.surface)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.28f), forma)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Actividades en este espacio",
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            color = scheme.onSurface
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(acciones) { accion ->
                val esActual = motor.miPersonaje.accionActual == accion
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (esActual) scheme.primary else scheme.background)
                        .border(
                            0.75.dp,
                            if (esActual) scheme.primary else scheme.outline.copy(alpha = 0.35f),
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onAccionSeleccionada(accion) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = accion.titulo,
                        fontSize = 11.5.sp,
                        fontWeight = if (esActual) FontWeight.Bold else FontWeight.Medium,
                        color = if (esActual) scheme.onPrimary else scheme.onSurface
                    )
                }
            }
        }
    }
}

private fun obtenerFondoAmbiente(tipo: TipoAmbiente, esOscuro: Boolean): Brush = when (tipo) {
    TipoAmbiente.PARQUE -> Brush.verticalGradient(
        if (esOscuro) listOf(Color(0xFF13261F), Color(0xFF1A342B))
        else listOf(Color(0xFFEAF7F0), Color(0xFFDDF0E6))
    )
    TipoAmbiente.GIMNASIO -> Brush.verticalGradient(
        if (esOscuro) listOf(Color(0xFF182030), Color(0xFF212B3E))
        else listOf(Color(0xFFEEF2F7), Color(0xFFE3E9F2))
    )
    TipoAmbiente.CAFETERIA -> Brush.verticalGradient(
        if (esOscuro) listOf(Color(0xFF261C19), Color(0xFF332520))
        else listOf(Color(0xFFFBF3EC), Color(0xFFF3E5D8))
    )
}

private fun estiloObjetoAmbiente(catId: String): Pair<String, Color> = when (catId) {
    "mueble_banca" -> "Banca" to PetPalette.Health
    "dec_arbol" -> "Árbol" to PetPalette.Health
    "dec_fuente" -> "Fuente" to PetPalette.Hygiene
    "gym_cinta" -> "Cinta" to PetPalette.NeonCyan
    "gym_pesas" -> "Pesas" to PetPalette.Hunger
    "gym_colchoneta" -> "Tapete" to PetPalette.Energy
    "cafe_barra" -> "Barra" to PetPalette.Hunger
    "cafe_mesa" -> "Mesa" to PetPalette.Mood
    "cafe_maquina" -> "Café" to PetPalette.Hunger
    else -> "Objeto" to PetPalette.Energy
}
