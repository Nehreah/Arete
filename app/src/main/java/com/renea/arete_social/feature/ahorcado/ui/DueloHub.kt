package com.renea.arete_social.feature.ahorcado.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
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
 * Duelo cercano (Fase 5): ambos teléfonos juegan la misma palabra por separado y al terminar se
 * comparan resultados verificados por re-simulación. Nunca da recompensa a Michi.
 */
@Composable
fun DueloHub(
    coordinator: DueloCoordinator,
    cercanos: Flow<List<AhorcadoPeer>>,
    reglas: Reglas,
    dificultadInicial: Dificultad,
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
    var dificultad by remember { mutableStateOf(dificultadInicial) }
    val reloj = remember { Reloj { SystemClock.elapsedRealtime() } }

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
                    etiquetaModo = "Duelo con ${v.peerName}",
                    onResultado = { r -> coordinator.jugadorTermino(r.resultado, r.jugadas) },
                    onAbandonar = { coordinator.salir() },
                    onMenu = { if (v.fase == FaseDuelo.TERMINADO) coordinator.cerrarPantalla() else coordinator.salir() },
                    pie = { PieDuelo(v, coordinator) }
                )
            }
        } else {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                EncabezadoAhorcado(
                    titulo = "Duelo cercano",
                    subtitulo = "Misma palabra · gana quien use menos turnos",
                    onCerrar = {
                        when {
                            v == null -> onClose()
                            v.fase == FaseDuelo.INVITADO -> coordinator.rechazar()
                            v.fase == FaseDuelo.CERRADO -> coordinator.cerrarPantalla()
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
                        Inicio(
                            peers = peers,
                            enlazados = enlazados,
                            dificultad = dificultad,
                            onDificultad = { dificultad = it },
                            reglas = reglas,
                            onRetar = { coordinator.retar(it, dificultad) }
                        )
                    } else {
                        Sala(v, coordinator)
                    }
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
    onRetar: (AhorcadoPeer) -> Unit
) {
    val esquema = MaterialTheme.colorScheme
    TarjetaAhorcado {
        EtiquetaAhorcado("SIN RECOMPENSA PARA MICHI")
        Text(
            "Ambos juegan la misma palabra con ${reglas.maxErrores} errores y ${formatoTiempo(reglas.tiempoTotalMs)}. Gana quien la resuelva en menos turnos (desempate por errores).",
            fontSize = 13.sp,
            color = esquema.onSurfaceVariant
        )
    }

    Text("Dificultad", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    for (d in Dificultad.entries) {
        TarjetaOpcion(d.titulo, d.detalle, elegida = d == dificultad, onClick = { onDificultad(d) })
    }

    Text("Teléfonos cercanos", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
    ListaParesCercanos(
        peers = peers,
        enlazados = enlazados,
        sinEnlaceTexto = "No hay teléfonos conectados por Bluetooth o Wi‑Fi ahora mismo. Acerca el otro teléfono y abre allí también Duelo cercano.",
        buscandoTexto = "Buscando teléfonos cercanos… La otra persona debe abrir Duelo cercano.",
        accionEtiqueta = { "Retar a $it" },
        onElegir = onRetar
    )
}

@Composable
private fun Sala(v: VistaDuelo, c: DueloCoordinator) {
    val esquema = MaterialTheme.colorScheme
    val rival = v.peerName
    val dificultad = dificultadDe(v).titulo
    TarjetaAhorcado(destacada = true) {
        EtiquetaAhorcado("DIFICULTAD: ${dificultad.uppercase()}", destacada = true)
        when (v.fase) {
            FaseDuelo.INVITANDO -> {
                Text("Esperando a que $rival acepte…", fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                BotonAhorcado("Cancelar", { c.salir() }, Modifier.fillMaxWidth())
            }
            FaseDuelo.INVITADO -> {
                Text("$rival te reta a un duelo", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Text("Sin recompensa para Michi. Nada empieza hasta que ambos estén listos.", fontSize = 13.sp, color = esquema.onSurfaceVariant)
                BotonAhorcado("Aceptar", { c.aceptar() }, Modifier.fillMaxWidth(), principal = true)
                BotonAhorcado("Rechazar", { c.rechazar() }, Modifier.fillMaxWidth())
            }
            FaseDuelo.SALA -> {
                if (v.rol == RolDuelo.INVITADO) {
                    if (!v.yoListo) {
                        Text("Pulsa «Estoy listo» cuando quieras empezar.", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        BotonAhorcado("Estoy listo", { c.listo() }, Modifier.fillMaxWidth(), principal = true)
                    } else {
                        Text("Listo. Esperando a que $rival empiece…", fontSize = 16.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                } else {
                    if (v.puedeEmpezar) {
                        Text("$rival está listo.", fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        BotonAhorcado("Empezar el duelo", { c.listo() }, Modifier.fillMaxWidth(), principal = true)
                    } else {
                        Text("Esperando a que $rival esté listo…", fontSize = 16.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                }
                BotonAhorcado("Salir del duelo", { c.salir() }, Modifier.fillMaxWidth())
            }
            FaseDuelo.CUENTA_ATRAS -> {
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
            FaseDuelo.CERRADO -> {
                Text(textoCierre(v.motivoCierre, rival), fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                v.mio?.let { Text(lineaResultado("Tú", it.resultado), fontSize = 14.sp, color = esquema.onSurfaceVariant) }
                BotonAhorcado("Cerrar", { c.cerrarPantalla() }, Modifier.fillMaxWidth(), principal = true)
            }
            else -> Unit
        }
    }
}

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

private fun lineaResultado(quien: String, r: Resultado): String =
    if (r.resuelto) "$quien: resuelta en ${turnos(r.turnos)}, ${errores(r.errores)}"
    else "$quien: no resuelta (${turnos(r.turnos)}, ${errores(r.errores)})"
