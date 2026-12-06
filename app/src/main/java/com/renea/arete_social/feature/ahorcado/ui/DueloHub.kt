package com.renea.arete_social.feature.ahorcado.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.ahorcado.content.Dificultad
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.Reloj
import com.renea.arete_social.feature.ahorcado.core.Resultado
import com.renea.arete_social.feature.ahorcado.match.AhorcadoPeer
import com.renea.arete_social.feature.ahorcado.match.DueloCoordinator
import com.renea.arete_social.feature.ahorcado.match.FaseDuelo
import com.renea.arete_social.feature.ahorcado.match.MotivoCierre
import com.renea.arete_social.feature.ahorcado.match.RolDuelo
import com.renea.arete_social.feature.ahorcado.match.VeredictoDuelo
import com.renea.arete_social.feature.ahorcado.match.VistaDuelo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Duelo cercano (Fase 5): los dos teléfonos juegan la MISMA palabra por su cuenta y, al terminar, se comparan los
 * resultados re-simulando las jugadas. Gana quien resuelve con menos turnos; si empatan, quien tiene menos
 * errores. No hay recompensa para Michi (esta pantalla no sabe que existe). Nada empieza sin una acción
 * explícita, y mientras la pantalla está cerrada el teléfono no escucha invitaciones ni busca gente.
 *
 * La partida reutiliza [PantallaJuego] (mismo muñeco, teclado, reloj y accesibilidad que el modo individual);
 * pausar o ir a segundo plano detiene SU reloj y esconde la palabra, y salir cuenta como abandono.
 */
@Composable
fun DueloHub(
    coordinator: DueloCoordinator,
    cercanos: Flow<List<AhorcadoPeer>>,
    reglas: Reglas,
    dificultadInicial: Dificultad,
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
    val buscando = v == null
    val fuente = remember(buscando) { if (buscando) cercanos else emptyFlow() }
    val peers by fuente.collectAsState(initial = emptyList())
    var dificultad by remember { mutableStateOf(dificultadInicial) }
    val reloj = remember { Reloj { SystemClock.elapsedRealtime() } }

    // Durante la partida manda el BackHandler de PantallaJuego (se registra después y tiene prioridad).
    BackHandler(enabled = true) {
        when {
            v == null -> onClose()
            v.fase == FaseDuelo.INVITADO -> coordinator.rechazar()
            v.fase == FaseDuelo.CERRADO || v.fase == FaseDuelo.TERMINADO -> coordinator.cerrarPantalla()
            else -> coordinator.salir()
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val enJuego = v != null &&
            (v.fase == FaseDuelo.JUGANDO || v.fase == FaseDuelo.ESPERANDO_RIVAL || v.fase == FaseDuelo.TERMINADO)
        if (v != null && enJuego) {
            key(v.sessionId) {
                // Se crea al empezar a jugar (el reloj corre desde aquí) y se conserva hasta cerrar el duelo.
                val controlador = remember {
                    AhorcadoPlayController.nueva(
                        entrada = v.entrada,
                        dificultad = dificultadDe(v),
                        semilla = v.config.seed,
                        reglas = v.reglas,
                        sesionId = null, // un duelo nunca abre sesión de Michi
                        reloj = reloj
                    )
                }
                PantallaJuego(
                    controlador = controlador,
                    etiquetaModo = "DUELO CON ${v.peerName.uppercase()}",
                    onResultado = { r -> coordinator.jugadorTermino(r.resultado, r.jugadas) },
                    onAbandonar = { coordinator.salir() },
                    onMenu = { if (v.fase == FaseDuelo.TERMINADO) coordinator.cerrarPantalla() else coordinator.salir() },
                    pie = { PieDuelo(v, coordinator) }
                )
            }
        } else {
            Column(
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                aviso?.let { CajaAviso(it, onEntendido = { coordinator.clearNotice() }) }
                if (v == null) {
                    Inicio(
                        peers = peers,
                        enlazados = enlazados,
                        dificultad = dificultad,
                        onDificultad = { dificultad = it },
                        reglas = reglas,
                        onRetar = { coordinator.retar(it, dificultad) },
                        onClose = onClose
                    )
                } else {
                    Sala(v, coordinator)
                }
            }
        }
    }
}

private fun dificultadDe(v: VistaDuelo): Dificultad =
    Dificultad.entries.firstOrNull { it.bolsa == v.config.bolsa } ?: Dificultad.FACIL

@Composable
private fun Inicio(
    peers: List<AhorcadoPeer>,
    enlazados: Int,
    dificultad: Dificultad,
    onDificultad: (Dificultad) -> Unit,
    reglas: Reglas,
    onRetar: (AhorcadoPeer) -> Unit,
    onClose: () -> Unit
) {
    val esquema = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BotonAhorcado("✕ Volver", onClose)
        Column {
            Text("DUELO CERCANO", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            Text("Dos teléfonos, la misma palabra", fontSize = 12.sp, color = esquema.onSurfaceVariant)
        }
    }

    Text(
        "Los dos juegan la misma palabra por su cuenta, con ${reglas.maxErrores} errores y ${formatoTiempo(reglas.tiempoTotalMs)}. " +
            "Gana quien la resuelva con menos turnos; si empatan, quien tenga menos errores. " +
            "Es un reto entre amigos: no da recompensa a Michi.",
        fontSize = 13.sp,
        color = esquema.onSurfaceVariant
    )

    Text("Dificultad", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    for (d in Dificultad.entries) {
        TarjetaOpcion(d.titulo, d.detalle, elegida = d == dificultad, onClick = { onDificultad(d) })
    }

    Text("Teléfonos cercanos", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    ListaParesCercanos(
        peers = peers,
        enlazados = enlazados,
        sinEnlaceTexto = "No hay teléfonos conectados por Bluetooth o Wi‑Fi ahora mismo. Acerca el otro teléfono y " +
            "abre allí también el duelo cercano.",
        buscandoTexto = "Buscando teléfonos cercanos… La otra persona debe tener abierta esta misma pantalla.",
        accionEtiqueta = { "Retar a $it" },
        onElegir = onRetar
    )
}

@Composable
private fun Sala(v: VistaDuelo, c: DueloCoordinator) {
    val esquema = MaterialTheme.colorScheme
    val rival = v.peerName
    val dificultad = dificultadDe(v).titulo
    Text("DUELO CERCANO", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    when (v.fase) {
        FaseDuelo.INVITANDO -> {
            Text("Esperando a que $rival acepte…", fontSize = 16.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Text("Dificultad: $dificultad", fontSize = 14.sp, color = esquema.onSurfaceVariant)
            BotonAhorcado("Cancelar", { c.salir() }, Modifier.fillMaxWidth())
        }
        FaseDuelo.INVITADO -> {
            Text("$rival te reta a un duelo", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Text("Dificultad: $dificultad", fontSize = 14.sp, color = esquema.onSurfaceVariant)
            Text("No hay recompensa para Michi. Nada empieza hasta que los dos estén listos.", fontSize = 13.sp, color = esquema.onSurfaceVariant)
            BotonAhorcado("Aceptar", { c.aceptar() }, Modifier.fillMaxWidth(), principal = true)
            BotonAhorcado("Rechazar", { c.rechazar() }, Modifier.fillMaxWidth())
        }
        FaseDuelo.SALA -> {
            Text("Dificultad: $dificultad", fontSize = 14.sp, color = esquema.onSurfaceVariant)
            if (v.rol == RolDuelo.INVITADO) {
                if (!v.yoListo) {
                    Text("Pulsa «Estoy listo» cuando quieras empezar.", fontSize = 16.sp)
                    BotonAhorcado("Estoy listo", { c.listo() }, Modifier.fillMaxWidth(), principal = true)
                } else {
                    Text("Listo. Esperando a que $rival empiece…", fontSize = 16.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            } else {
                if (v.puedeEmpezar) {
                    Text("$rival está listo.", fontSize = 16.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    BotonAhorcado("Empezar el duelo", { c.listo() }, Modifier.fillMaxWidth(), principal = true)
                } else {
                    Text("Esperando a que $rival esté listo…", fontSize = 16.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
            BotonAhorcado("Salir del duelo", { c.salir() }, Modifier.fillMaxWidth())
        }
        FaseDuelo.CUENTA_ATRAS -> {
            val segundos = ((v.cuentaAtrasMs + 999) / 1000).coerceAtLeast(1)
            Text("¡Prepárate!", fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text(
                "Empieza en $segundos",
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
        FaseDuelo.CERRADO -> {
            Text(textoCierre(v.motivoCierre, rival), fontSize = 16.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            v.mio?.let { Text(lineaResultado("Tú", it.resultado), fontSize = 14.sp, color = esquema.onSurfaceVariant) }
            BotonAhorcado("Cerrar", { c.cerrarPantalla() }, Modifier.fillMaxWidth(), principal = true)
        }
        // JUGANDO, ESPERANDO_RIVAL y TERMINADO se dibujan con la pantalla de juego.
        else -> Unit
    }
}

/** Lo que se ve bajo el resultado de MI partida: la espera del rival o el veredicto del duelo. */
@Composable
private fun PieDuelo(v: VistaDuelo, c: DueloCoordinator) {
    val esquema = MaterialTheme.colorScheme
    when (v.fase) {
        FaseDuelo.ESPERANDO_RIVAL -> {
            Text(
                if (v.rivalSalio) "${v.peerName} salió del duelo." else "Esperando el resultado de ${v.peerName}…",
                fontSize = 14.sp,
                color = esquema.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            if (v.resultadoDemasiadoLargo) {
                Text("Tu resultado no se pudo enviar.", fontSize = 14.sp, color = esquema.error, textAlign = TextAlign.Center)
            }
            BotonAhorcado("Salir del duelo", { c.salir() }, Modifier.fillMaxWidth())
        }
        FaseDuelo.TERMINADO -> {
            Text(
                textoVeredicto(v.veredicto, v.peerName),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            v.mio?.let { Text(lineaResultado("Tú", it.resultado), fontSize = 14.sp, textAlign = TextAlign.Center) }
            v.rival?.let { Text(lineaResultado(v.peerName, it.resultado), fontSize = 14.sp, textAlign = TextAlign.Center) }
            if (v.rivalAceptoMio == false) {
                Text("${v.peerName} no pudo validar tu resultado.", fontSize = 13.sp, color = esquema.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            BotonAhorcado("Cerrar", { c.cerrarPantalla() }, Modifier.fillMaxWidth(), principal = true)
        }
        else -> Unit
    }
}

private fun textoVeredicto(v: VeredictoDuelo, rival: String): String = when (v) {
    VeredictoDuelo.GANO -> "¡Ganaste el duelo!"
    VeredictoDuelo.PERDIO -> "Perdiste el duelo."
    VeredictoDuelo.EMPATE -> "Empate."
    VeredictoDuelo.RIVAL_INVALIDO -> "No se pudo validar el resultado de $rival, así que no hay ganador."
    VeredictoDuelo.PENDIENTE -> ""
}

private fun textoCierre(m: MotivoCierre?, rival: String): String =
    textoCierreCercano(m, rival, nombreModo = "duelo", textoContenido = "las palabras")

private fun turnos(n: Int): String = if (n == 1) "1 turno" else "$n turnos"

private fun errores(n: Int): String = if (n == 1) "1 error" else "$n errores"

/** «Tú: resuelta en 5 turnos, 1 error» o «Ana: no resuelta (4 turnos, 2 errores)». Dice el resultado con texto, no con color. */
private fun lineaResultado(quien: String, r: Resultado): String =
    if (r.resuelto) "$quien: resuelta en ${turnos(r.turnos)}, ${errores(r.errores)}"
    else "$quien: no resuelta (${turnos(r.turnos)}, ${errores(r.errores)})"
