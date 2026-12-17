package com.renea.arete_social.feature.ahorcado.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.ahorcado.content.DificultadCoop
import com.renea.arete_social.feature.ahorcado.core.Fin
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance
import com.renea.arete_social.feature.ahorcado.match.AhorcadoPeer
import com.renea.arete_social.feature.ahorcado.match.CoopCoordinator
import com.renea.arete_social.feature.ahorcado.match.FaseCoop
import com.renea.arete_social.feature.ahorcado.match.RolDuelo
import com.renea.arete_social.feature.ahorcado.match.VistaCoop
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Cooperativo cercano (Fase 6): tablero compartido de una frase entre dos teléfonos por Bluetooth o Wi‑Fi.
 * Turnos alternados de 20 s y 4 errores por persona. Nunca abre ni recompensa sesiones de Michi.
 */
@Composable
fun CoopHub(
    coordinator: CoopCoordinator,
    cercanos: Flow<List<AhorcadoPeer>>,
    soloInvitacion: Boolean = false,
    onClose: () -> Unit
) {
    DisposableEffect(coordinator) {
        coordinator.start()
        onDispose { coordinator.stop() }
    }
    val vista by coordinator.session.collectAsState()
    val enlazados by coordinator.linkedPeers.collectAsState()
    val aviso by coordinator.notice.collectAsState()
    val v = vista
    val buscando = !soloInvitacion && v == null
    val fuente = remember(buscando) { if (buscando) cercanos else emptyFlow() }
    val peers by fuente.collectAsState(initial = emptyList())
    var dificultad by remember { mutableStateOf(DificultadCoop.FACIL) }

    BackHandler(enabled = true) {
        when {
            v == null -> onClose()
            v.fase == FaseCoop.INVITADO -> coordinator.rechazar()
            v.fase == FaseCoop.CERRADO || v.fase == FaseCoop.TERMINADO -> coordinator.cerrarPantalla()
            else -> coordinator.salir()
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (v != null && (v.fase == FaseCoop.JUGANDO || v.fase == FaseCoop.TERMINADO)) {
            TableroCoop(v, coordinator)
        } else {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                EncabezadoAhorcado(
                    titulo = "Cooperativo cercano",
                    subtitulo = "Una frase compartida por turnos",
                    onCerrar = {
                        when {
                            v == null -> onClose()
                            v.fase == FaseCoop.INVITADO -> coordinator.rechazar()
                            v.fase == FaseCoop.CERRADO -> coordinator.cerrarPantalla()
                            else -> coordinator.salir()
                        }
                    },
                    iconoAtras = true,
                    descripcionCerrar = "Volver"
                )
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    aviso?.let { CajaAviso(it, onEntendido = { coordinator.clearNotice() }) }
                    if (v == null && soloInvitacion) {
                        CajaAviso("No hay una invitación activa.", onEntendido = onClose)
                    } else if (v == null) {
                        InicioCoop(
                            peers = peers,
                            enlazados = enlazados,
                            dificultad = dificultad,
                            onDificultad = { dificultad = it },
                            onInvitar = { coordinator.invitar(it, dificultad) }
                        )
                    } else {
                        SalaCoop(v, coordinator)
                    }
                }
            }
        }
    }
}

private fun dificultadDe(v: VistaCoop): DificultadCoop =
    DificultadCoop.entries.firstOrNull { it.bolsa == v.config.bolsa } ?: DificultadCoop.FACIL

@Composable
private fun InicioCoop(
    peers: List<AhorcadoPeer>,
    enlazados: Int,
    dificultad: DificultadCoop,
    onDificultad: (DificultadCoop) -> Unit,
    onInvitar: (AhorcadoPeer) -> Unit
) {
    val esquema = MaterialTheme.colorScheme
    TarjetaAhorcado {
        EtiquetaAhorcado("SIN RECOMPENSA PARA MICHI")
        Text(
            "Resuelvan una frase por turnos (${AhorcadoBalance.COOP_ERRORES_POR_JUGADOR} errores por persona y ${formatoTiempo(AhorcadoBalance.COOP_TIEMPO_TURNO_MS)} por turno). Si uno agota sus errores, el compañero continúa.",
            fontSize = 13.sp,
            color = esquema.onSurfaceVariant
        )
    }

    Text("Nivel de frase", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    for (d in DificultadCoop.entries) {
        TarjetaOpcion(d.titulo, d.detalle, elegida = d == dificultad, onClick = { onDificultad(d) })
    }

    Text("Teléfonos cercanos", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    ListaParesCercanos(
        peers = peers,
        enlazados = enlazados,
        sinEnlaceTexto = "No hay teléfonos conectados por Bluetooth o Wi‑Fi ahora mismo. Acerca el otro teléfono y abre allí también Cooperativo cercano.",
        buscandoTexto = "Buscando teléfonos cercanos… La otra persona debe abrir Cooperativo cercano.",
        accionEtiqueta = { "Jugar con $it" },
        onElegir = onInvitar
    )
}

@Composable
private fun SalaCoop(v: VistaCoop, c: CoopCoordinator) {
    val esquema = MaterialTheme.colorScheme
    val companero = v.peerName
    val nivel = dificultadDe(v).titulo
    TarjetaAhorcado(destacada = true) {
        EtiquetaAhorcado("NIVEL: ${nivel.uppercase()}", destacada = true)
        when (v.fase) {
            FaseCoop.INVITANDO -> {
                Text("Esperando a que $companero acepte…", fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                BotonAhorcado("Cancelar", { c.salir() }, Modifier.fillMaxWidth())
            }
            FaseCoop.INVITADO -> {
                Text("$companero te invita a jugar en equipo", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Text("Sin recompensa para Michi. Nada empieza hasta que ambos estén listos.", fontSize = 13.sp, color = esquema.onSurfaceVariant)
                BotonAhorcado("Aceptar", { c.aceptar() }, Modifier.fillMaxWidth(), principal = true)
                BotonAhorcado("Rechazar", { c.rechazar() }, Modifier.fillMaxWidth())
            }
            FaseCoop.SALA -> {
                if (v.rol == RolDuelo.INVITADO) {
                    if (!v.yoListo) {
                        Text("Pulsa «Estoy listo» cuando quieras empezar.", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        BotonAhorcado("Estoy listo", { c.listo() }, Modifier.fillMaxWidth(), principal = true)
                    } else {
                        Text("Listo. Esperando a que $companero empiece…", fontSize = 16.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                } else {
                    if (v.puedeEmpezar) {
                        Text("$companero está listo.", fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        BotonAhorcado("Empezar cooperativo", { c.listo() }, Modifier.fillMaxWidth(), principal = true)
                    } else {
                        Text("Esperando a que $companero esté listo…", fontSize = 16.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
                BotonAhorcado("Salir", { c.salir() }, Modifier.fillMaxWidth())
            }
            FaseCoop.CUENTA_ATRAS -> {
                val segundos = ((v.cuentaAtrasMs + 999) / 1000).coerceAtLeast(1)
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("¡Prepárate!", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "$segundos",
                        fontSize = 48.sp,
                        fontWeight = FontWeight.Bold,
                        color = esquema.primary,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
            FaseCoop.CERRADO -> {
                Text(
                    textoCierreCercano(v.motivoCierre, companero, nombreModo = "cooperativo", textoContenido = "las frases"),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                BotonAhorcado("Cerrar", { c.cerrarPantalla() }, Modifier.fillMaxWidth(), principal = true)
            }
            else -> Unit
        }
    }
}

@Composable
private fun TableroCoop(v: VistaCoop, c: CoopCoordinator) {
    val esquema = MaterialTheme.colorScheme
    val base = v.estado.base
    val terminada = v.fase == FaseCoop.TERMINADO
    val maxEquipo = v.reglas.erroresPorJugador * 2
    val etapa = etapaMuneco(base.errores, maxEquipo)
    val expresion = recordarExpresionMichi(v.sessionId, base, v.fase == FaseCoop.JUGANDO)
    var dialogoCompleta by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .background(esquema.background)
    ) {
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
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Cooperativo", fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                    Text("Con ${v.peerName} · ${dificultadDe(v).titulo}", fontSize = 12.sp, color = esquema.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        formatoTiempo(v.restanteTotalMs),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { contentDescription = "Tiempo total restante ${formatoTiempo(v.restanteTotalMs)}" }
                    )
                    val etiquetaTurno = when {
                        terminada -> "Partida terminada"
                        v.soyTurno -> "Tu turno · ${formatoTiempo(v.restanteTurnoMs)}"
                        else -> "Turno de ${v.peerName} · ${formatoTiempo(v.restanteTurnoMs)}"
                    }
                    Text(
                        etiquetaTurno,
                        fontSize = 12.sp,
                        fontWeight = if (v.soyTurno) FontWeight.Bold else FontWeight.Medium,
                        color = if (v.soyTurno) esquema.primary else esquema.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
            BarraTiempo(v.restanteTotalMs, v.reglas.tiempoTotalMs)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val yoTag = "Tú: ${v.erroresMios}/${v.reglas.erroresPorJugador}" + if (v.yoEliminado) " (eliminado)" else ""
                val parTag = "${v.peerName}: ${v.erroresRival}/${v.reglas.erroresPorJugador}" + if (v.rivalEliminado) " (eliminado)" else ""
                EtiquetaAhorcado(yoTag, destacada = !v.yoEliminado && v.soyTurno)
                EtiquetaAhorcado(parTag, destacada = !v.rivalEliminado && !v.soyTurno)
            }
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(esquema.surface)
                    .border(1.dp, esquema.outline.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Muneco(
                    etapa = etapa,
                    fin = base.fin,
                    expresion = expresion,
                    animacionActiva = v.fase == FaseCoop.JUGANDO,
                    colorHorca = esquema.outline,
                    colorFigura = esquema.onSurface,
                    descripcion = "Corrupción digital del equipo: $etapa de $ETAPAS_MUNECO. Tú ${v.erroresMios} errores, ${v.peerName} ${v.erroresRival} errores.",
                    modifier = Modifier.widthIn(max = 224.dp).fillMaxWidth(0.85f)
                )
            }

            EtiquetaAhorcado("Pista: ${v.entrada.categoria}")
            TextoConHuecos(v.entrada, base.acertadas, revelarTodo = terminada)

            val falladas = letrasFalladas(base)
            Text(
                if (falladas.isEmpty()) "Sin letras falladas" else "Falladas: $falladas",
                fontSize = 13.sp,
                color = esquema.onSurfaceVariant
            )

            if (!terminada && v.yoEliminado) {
                CajaAviso("Agotaste tus ${v.reglas.erroresPorJugador} errores. Sigues viendo el tablero mientras ${v.peerName} juega.")
            } else if (!terminada && v.rivalEliminado) {
                CajaAviso("${v.peerName} agotó sus ${v.reglas.erroresPorJugador} errores. Juegas todos los turnos restantes.")
            }

            Text(
                v.aviso,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .defaultMinSize(minHeight = 20.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )

            if (terminada) {
                ResultadoCoopPanel(v)
                BotonAhorcado("Cerrar", { c.cerrarPantalla() }, Modifier.fillMaxWidth(), principal = true)
            }
        }

        if (!terminada) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotonAhorcado(
                        texto = "Salir",
                        onClick = { c.salir() },
                        modifier = Modifier.weight(1f)
                    )
                    BotonAhorcado(
                        texto = "Adivinar todo",
                        onClick = { dialogoCompleta = true },
                        modifier = Modifier.weight(2f),
                        principal = v.soyTurno,
                        habilitado = v.soyTurno
                    )
                }
                Teclado(
                    acertadas = base.acertadas,
                    falladas = base.falladas,
                    habilitado = v.soyTurno,
                    onLetra = { c.jugarLetra(it) }
                )
            }
        }
    }

    if (dialogoCompleta && v.soyTurno) {
        DialogoCompleta(
            onConfirmar = { texto ->
                dialogoCompleta = false
                c.jugarCompleta(texto)
            },
            onCancelar = { dialogoCompleta = false }
        )
    }
}

@Composable
private fun ResultadoCoopPanel(v: VistaCoop) {
    val esquema = MaterialTheme.colorScheme
    val fin = v.estado.fin
    val resuelto = fin == Fin.RESUELTO
    val titulo = when (fin) {
        Fin.RESUELTO -> "¡Lo lograron en equipo!"
        Fin.SIN_INTENTOS -> "Se agotaron los errores del equipo"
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
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }
        )
        Text(
            "Turnos: ${v.estado.base.turnos} · Tú ${v.erroresMios} err. · ${v.peerName} ${v.erroresRival} err.",
            fontSize = 14.sp,
            color = colorTexto,
            textAlign = TextAlign.Center
        )
        if (!resuelto) {
            Text("La respuesta era: ${v.entrada.texto}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colorTexto, textAlign = TextAlign.Center)
        }
        Text("Fuente: ${v.entrada.fuente}", fontSize = 12.sp, color = colorTexto, textAlign = TextAlign.Center)
    }
}
