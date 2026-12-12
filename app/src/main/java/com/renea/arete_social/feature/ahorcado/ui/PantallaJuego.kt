package com.renea.arete_social.feature.ahorcado.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.renea.arete_social.feature.ahorcado.campaign.textoEstrellas
import com.renea.arete_social.feature.ahorcado.content.Entrada
import com.renea.arete_social.feature.ahorcado.core.Fin
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance
import com.renea.arete_social.feature.ahorcado.integration.ResultadoAhorcado
import kotlinx.coroutines.delay

private const val TICK_MS = 250L

/**
 * Pantalla de partida individual o de campaña.
 */
@Composable
fun PantallaJuego(
    controlador: AhorcadoPlayController,
    etiquetaModo: String,
    onResultado: (ResultadoAhorcado.Terminada) -> Unit,
    onAbandonar: () -> Unit,
    onMenu: () -> Unit,
    pie: @Composable ColumnScope.() -> Unit
) {
    val fase = controlador.fase
    val estado = controlador.estado

    LaunchedEffect(controlador, fase) {
        if (fase != FasePartida.Jugando) return@LaunchedEffect
        while (true) {
            controlador.tick()
            delay(TICK_MS)
        }
    }

    LifecycleResumeEffect(controlador) {
        onPauseOrDispose { controlador.pausar() }
    }

    LaunchedEffect(controlador, fase) {
        if (fase == FasePartida.Terminada) {
            onResultado(
                ResultadoAhorcado.Terminada(
                    entrada = controlador.entrada,
                    reglas = controlador.reglas,
                    jugadas = controlador.jugadas,
                    resultado = controlador.resultado,
                    estrellas = controlador.estrellasGanadas()
                )
            )
        }
    }

    BackHandler(enabled = true) {
        when (controlador.fase) {
            FasePartida.Jugando -> controlador.pausar()
            FasePartida.Pausada -> controlador.reanudar()
            FasePartida.Terminada -> onMenu()
        }
    }

    var dialogoCompleta by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Cabecera(controlador, etiquetaModo)

        if (fase == FasePartida.Pausada) {
            PanelPausa(
                onContinuar = controlador::reanudar,
                onAbandonar = onAbandonar,
                modifier = Modifier.weight(1f)
            )
        } else {
            Cuerpo(controlador, pie, Modifier.weight(1f))
            if (fase == FasePartida.Jugando) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    BotonAhorcado(
                        texto = "Adivinar todo",
                        onClick = { dialogoCompleta = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Teclado(
                        acertadas = estado.acertadas,
                        falladas = estado.falladas,
                        habilitado = true,
                        onLetra = { controlador.letra(it) }
                    )
                }
            }
        }
    }

    if (dialogoCompleta && fase == FasePartida.Jugando) {
        DialogoCompleta(
            onConfirmar = { texto ->
                dialogoCompleta = false
                controlador.completa(texto)
            },
            onCancelar = { dialogoCompleta = false }
        )
    }
}

@Composable
private fun Cabecera(controlador: AhorcadoPlayController, etiquetaModo: String) {
    val esquema = MaterialTheme.colorScheme
    val restante = controlador.restanteMs
    val total = controlador.reglas.tiempoTotalMs
    val maxErr = controlador.reglas.maxErrores
    val errores = controlador.estado.errores

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(esquema.surface)
            .border(1.dp, esquema.outline.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (controlador.fase == FasePartida.Jugando) {
                    BotonIconoAhorcado(
                        onClick = controlador::pausar,
                        descripcion = "Pausar partida"
                    ) {
                        AhorcadoIcons.Pause(esquema.onSurface)
                    }
                }
                Column {
                    Text(
                        "Ahorcado",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(etiquetaModo, fontSize = 12.sp, color = esquema.onSurfaceVariant)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    formatoTiempo(restante),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { contentDescription = "Tiempo restante ${formatoTiempo(restante)}" }
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "Errores $errores/$maxErr",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (errores >= maxErr - 1) esquema.error else esquema.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.clearAndSetSemantics { }) {
                        for (i in 0 until maxErr) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (i < errores) esquema.error else esquema.outline.copy(alpha = 0.4f))
                            )
                        }
                    }
                }
            }
        }
        BarraTiempo(restante, total)
    }
}

@Composable
internal fun BarraTiempo(restanteMs: Long, totalMs: Long) {
    val esquema = MaterialTheme.colorScheme
    val fraccion = (restanteMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(esquema.surfaceVariant)
            .clearAndSetSemantics { }
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraccion)
                .fillMaxHeight()
                .clip(RoundedCornerShape(99.dp))
                .background(if (fraccion < 0.25f) esquema.error else esquema.primary)
        )
    }
}

@Composable
private fun Cuerpo(
    controlador: AhorcadoPlayController,
    pie: @Composable ColumnScope.() -> Unit,
    modifier: Modifier
) {
    val esquema = MaterialTheme.colorScheme
    val estado = controlador.estado
    val terminada = controlador.fase == FasePartida.Terminada
    val maxErrores = controlador.reglas.maxErrores
    val etapa = etapaMuneco(estado.errores, maxErrores)
    var expresion by remember(controlador) { mutableStateOf("normal") }
    var erroresPrevios by remember(controlador) { mutableStateOf(estado.errores) }
    var turnosPrevios by remember(controlador) { mutableStateOf(estado.turnos) }
    LaunchedEffect(controlador, estado.turnos, estado.errores, estado.fin, controlador.fase) {
        expresion = when {
            estado.fin == Fin.RESUELTO -> "victory"
            estado.fin != null -> "defeat"
            estado.errores > erroresPrevios -> "error"
            estado.turnos > turnosPrevios -> "correct"
            else -> "normal"
        }
        erroresPrevios = estado.errores
        turnosPrevios = estado.turnos
        if (estado.fin == null && controlador.fase == FasePartida.Jugando) {
            kotlinx.coroutines.delay(900L)
            expresion = "thinking"
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(esquema.surface)
                .border(1.dp, esquema.outline.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Muneco(
                etapa = etapa,
                fin = estado.fin,
                expresion = expresion,
                animacionActiva = controlador.fase == FasePartida.Jugando,
                colorHorca = esquema.outline,
                colorFigura = esquema.onSurface,
                descripcion = "Corrupción digital: $etapa de $ETAPAS_MUNECO. Errores ${estado.errores} de $maxErrores.",
                modifier = Modifier.widthIn(max = 224.dp).fillMaxWidth(0.85f)
            )
        }

        EtiquetaAhorcado("Pista: ${controlador.entrada.categoria}")

        TextoConHuecos(controlador.entrada, estado.acertadas, revelarTodo = terminada)

        val falladas = letrasFalladas(estado)
        Text(
            if (falladas.isEmpty()) "Sin letras falladas" else "Falladas: $falladas",
            fontSize = 13.sp,
            color = esquema.onSurfaceVariant
        )

        Text(
            controlador.aviso,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .defaultMinSize(minHeight = 20.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )

        if (terminada) {
            ResultadoPanel(controlador)
            pie()
        }
    }
}

@Composable
internal fun TextoConHuecos(entrada: Entrada, acertadas: Set<Char>, revelarTodo: Boolean) {
    val visible = textoVisible(entrada.texto, acertadas, revelarTodo)
    val tamano = when {
        visible.length <= 10 -> 34.sp
        visible.length <= 30 -> 26.sp
        else -> 20.sp
    }
    Text(
        text = visible,
        fontFamily = FontFamily.Monospace,
        fontSize = tamano,
        fontWeight = FontWeight.Bold,
        letterSpacing = 4.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = descripcionAccesible(entrada.texto, acertadas, revelarTodo) }
    )
}

@Composable
private fun ResultadoPanel(controlador: AhorcadoPlayController) {
    val esquema = MaterialTheme.colorScheme
    val estado = controlador.estado
    val resuelto = estado.fin == Fin.RESUELTO
    val titulo = when (estado.fin) {
        Fin.RESUELTO -> "¡Lo lograste!"
        Fin.SIN_INTENTOS -> "Se acabaron los intentos"
        Fin.SIN_TIEMPO -> "Se acabó el tiempo"
        null -> ""
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (resuelto) esquema.primaryContainer else esquema.errorContainer)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val colorTexto = if (resuelto) esquema.onPrimaryContainer else esquema.onErrorContainer
        Text(
            titulo,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = colorTexto,
            modifier = Modifier.semantics { heading() }
        )
        Text("Turnos: ${estado.turnos} · Errores: ${estado.errores}", fontSize = 14.sp, color = colorTexto)
        if (!resuelto) {
            Text(
                "La respuesta era: ${controlador.entrada.texto}",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorTexto,
                textAlign = TextAlign.Center
            )
        }
        if (controlador.nivel != null) {
            if (resuelto) {
                val ganadas = controlador.estrellasGanadas()
                val max = AhorcadoBalance.MAX_ESTRELLAS
                Text(
                    textoEstrellas(ganadas),
                    fontSize = 30.sp,
                    color = colorTexto,
                    modifier = Modifier.clearAndSetSemantics { }
                )
                Text("$ganadas de $max estrellas", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colorTexto)
            } else {
                Text(
                    "Inténtalo de nuevo: lo que ya superaste no se pierde.",
                    fontSize = 13.sp,
                    color = colorTexto,
                    textAlign = TextAlign.Center
                )
            }
        }
        if (!controlador.entrada.bolsa.esPalabra) {
            Text("Fuente: ${controlador.entrada.fuente}", fontSize = 12.sp, color = colorTexto, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun PanelPausa(onContinuar: () -> Unit, onAbandonar: () -> Unit, modifier: Modifier) {
    val esquema = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        TarjetaAhorcado(destacada = true) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EtiquetaAhorcado("EN PAUSA")
                Text(
                    "Partida en pausa",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    "El reloj está detenido y la palabra se oculta hasta que continúes.",
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    color = esquema.onSurfaceVariant
                )
                BotonAhorcado("Continuar", onContinuar, Modifier.fillMaxWidth(), principal = true)
                BotonAhorcado("Salir y abandonar", onAbandonar, Modifier.fillMaxWidth())
                Text(
                    "Abandonar no cuenta para analizar.",
                    fontSize = 12.sp,
                    color = esquema.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
internal fun DialogoCompleta(onConfirmar: (String) -> Unit, onCancelar: () -> Unit) {
    var texto by remember { mutableStateOf("") }
    val valido = soloLetras(normalizarTexto(texto)).isNotEmpty()
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Adivinar todo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Escribe la respuesta completa. Si fallas, cuenta como un error.", fontSize = 14.sp)
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it.take(80) },
                    singleLine = true,
                    label = { Text("Tu respuesta") },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (valido) onConfirmar(texto) })
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirmar(texto) },
                enabled = valido,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) { Text("Probar") }
        },
        dismissButton = {
            TextButton(onClick = onCancelar, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("Cancelar") }
        }
    )
}
