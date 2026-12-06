package com.renea.arete_social.feature.ahorcado.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.renea.arete_social.AreteApp
import com.renea.arete_social.domain.model.FeatureFlags
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.renea.arete_social.feature.ahorcado.campaign.CatalogoCampana
import com.renea.arete_social.feature.ahorcado.campaign.NivelSpec
import com.renea.arete_social.feature.ahorcado.campaign.ProgresoCampana
import com.renea.arete_social.feature.ahorcado.campaign.RegistroCampana
import com.renea.arete_social.feature.ahorcado.campaign.etiqueta
import com.renea.arete_social.feature.ahorcado.content.Contenido
import com.renea.arete_social.feature.ahorcado.content.Dificultad
import com.renea.arete_social.feature.ahorcado.content.elegirSinRepetir
import com.renea.arete_social.feature.ahorcado.core.Reloj
import com.renea.arete_social.feature.ahorcado.data.AhorcadoPrefs
import com.renea.arete_social.feature.ahorcado.data.AssetContenido
import com.renea.arete_social.feature.ahorcado.data.PartidaGuardada
import com.renea.arete_social.feature.ahorcado.data.SharedPrefsAhorcadoStore
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoSesionUi
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoSessionCoordinator
import com.renea.arete_social.feature.ahorcado.integration.CierreAhorcado
import com.renea.arete_social.feature.ahorcado.integration.mesh.AreteAhorcadoCercanos
import com.renea.arete_social.feature.ahorcado.integration.mesh.AreteAhorcadoTransport
import com.renea.arete_social.feature.ahorcado.integration.texto
import com.renea.arete_social.feature.ahorcado.match.CoopCoordinator
import com.renea.arete_social.feature.ahorcado.match.DueloCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.random.Random

/** Qué pantalla del Ahorcado se ve cuando no hay una partida en curso. */
private enum class PantallaAhorcado { Menu, Campana }

/**
 * El Ahorcado dentro de Michi: pantalla completa abierta desde ANALIZAR → «Desfragmentar».
 *
 *  - Menú previo: dificultad (fácil = palabras comunes, normal = menos frecuentes) y partida guardada.
 *    Salir de aquí NO consume nada ni crea ninguna sesión.
 *  - «Jugar con Michi»: abre una sesión (si Michi puede jugar); al terminar el puente aplica como
 *    mucho una recompensa, y solo si se resolvió con el mínimo de turnos. Abandonar no da nada.
 *  - «Práctica»: sin recompensa; no toca a Michi.
 *  - «Campaña» (Fase 4): mapa de 4 mundos × 5 niveles con candados y estrellas. Cada nivel tiene su texto,
 *    sus errores y su tiempo; las estrellas dan XP extra a Michi (con el mismo tope y verificación que el
 *    resto). El progreso se guarda al terminar cada nivel, también en práctica y aunque Michi no pueda jugar.
 *  - «Duelo cercano» (Fase 5, tras el flag AHORCADO_DUELO): la misma palabra en dos teléfonos cercanos y gana quien
 *    resuelve con menos turnos; ver [DueloHub]. Nunca da recompensa a Michi ni abre una sesión suya.
 *  - La partida se guarda tras cada jugada (semilla, id de entrada, jugadas y tiempo) y se reconstruye
 *    con las reglas; al volver (rotación, proceso cerrado) queda en pausa para retomarla.
 *
 * @param onCerrar se llama al salir. Trae el último resultado guardado (si lo hubo) para que Michi lo celebre.
 */
@Composable
fun AhorcadoEnMichi(
    coordinator: AhorcadoSessionCoordinator,
    nombreMascota: String,
    onCerrar: (CierreAhorcado?) -> Unit
) {
    val estado by coordinator.estado.collectAsState()
    val contexto = LocalContext.current
    val usuarioScope = remember {
        runCatching { (contexto.applicationContext as? AreteApp)?.contenedor?.usuarioIdActual() }.getOrNull()
    }
    val store = remember(usuarioScope) { SharedPrefsAhorcadoStore(contexto, usuarioScope) }
    val contenido: Result<Contenido> = remember { AssetContenido.cargar(contexto) }
    val reloj = remember { Reloj { SystemClock.elapsedRealtime() } }

    var dificultad by remember { mutableStateOf(store.cargarPrefs().dificultad) }
    var guardada by remember { mutableStateOf(store.cargarPartida()) }
    var conMichi by remember { mutableStateOf(true) }
    var ultimoCierreRecompensado by remember { mutableStateOf<CierreAhorcado.Recompensado?>(null) }
    var ultimaEntradaId by remember { mutableStateOf<String?>(null) }
    var controlador by remember { mutableStateOf<AhorcadoPlayController?>(null) }
    var partidaDelControlador by remember { mutableIntStateOf(-1) }

    // Campaña. `nivelElegido` es el nivel de la partida en curso (null = partida libre); `nivelSeleccionado`
    // es el que se ve en el detalle del mapa. El progreso vive en el store y aquí solo se refleja.
    var progreso by remember { mutableStateOf(store.cargarProgreso()) }
    var pantalla by remember { mutableStateOf(PantallaAhorcado.Menu) }
    var nivelElegido by remember { mutableStateOf<NivelSpec?>(null) }
    var nivelSeleccionado by remember { mutableStateOf(progreso.proximoNivel()) }
    var ultimoRegistro by remember { mutableStateOf<RegistroCampana?>(null) }
    var registradaEnPartida by remember { mutableIntStateOf(-1) }

    // Duelo cercano (Fase 5) y cooperativo cercano (Fase 6): solo existen con sus flags encendidos y la malla
    // de Aréte disponible. Se arman aquí, pero no escuchan nada hasta que se abre la pantalla correspondiente.
    var enDuelo by remember { mutableStateOf(false) }
    var enCoop by remember { mutableStateOf(false) }
    val dueloScopeJob = remember { SupervisorJob() }
    val cercanos = remember {
        val c = (contexto.applicationContext as? AreteApp)?.contenedor ?: return@remember null
        val yo: () -> String? = { runCatching { c.usuarioIdActual() }.getOrNull() }
        AreteAhorcadoCercanos(c.detectorProximidad, yo)
    }
    val duelo = remember {
        val c = (contexto.applicationContext as? AreteApp)?.contenedor
        if (!FeatureFlags.AHORCADO_DUELO || c == null || cercanos == null) {
            null
        } else {
            val yo: () -> String? = { runCatching { c.usuarioIdActual() }.getOrNull() }
            Pair(
                DueloCoordinator(
                    transport = AreteAhorcadoTransport(c.messageRouter, yo),
                    meProvider = yo,
                    nameProvider = { nombreMascota },
                    contenidoProvider = { contenido.getOrNull() },
                    reglas = AhorcadoBalance.reglasLibre(),
                    scope = CoroutineScope(dueloScopeJob + Dispatchers.Default)
                ),
                cercanos
            )
        }
    }
    val coop = remember {
        val c = (contexto.applicationContext as? AreteApp)?.contenedor
        if (!FeatureFlags.AHORCADO_COOP || c == null || cercanos == null) {
            null
        } else {
            val yo: () -> String? = { runCatching { c.usuarioIdActual() }.getOrNull() }
            Pair(
                CoopCoordinator(
                    transport = AreteAhorcadoTransport(c.messageRouter, yo),
                    meProvider = yo,
                    nameProvider = { nombreMascota },
                    contenidoProvider = { contenido.getOrNull() },
                    reglasPorBolsa = AhorcadoBalance::reglasCoop,
                    scope = CoroutineScope(dueloScopeJob + Dispatchers.Default)
                ),
                cercanos
            )
        }
    }
    DisposableEffect(dueloScopeJob) {
        onDispose {
            duelo?.first?.cerrarPantalla()
            coop?.first?.cerrarPantalla()
            kotlinx.coroutines.CoroutineScope(Dispatchers.Default).launch {
                delay(450L)
                dueloScopeJob.cancel()
            }
        }
    }

    // Entrar con la máquina limpia, salvo que haya una partida en curso (rotación o vuelta a la pantalla):
    // esa se retoma desde lo guardado en vez de abandonarse.
    LaunchedEffect(Unit) {
        if (coordinator.estado.value !is AhorcadoSesionUi.Jugando) coordinator.volver()
    }

    // Prepara el controlador cuando empieza una partida: retoma lo guardado si es de esta sesión, o crea una nueva.
    LaunchedEffect(estado) {
        val e = estado
        if (e is AhorcadoSesionUi.Jugando && e.partida != partidaDelControlador) {
            val cont = contenido.getOrNull()
            if (cont == null) {
                coordinator.errorDeCarga(contenido.exceptionOrNull() ?: IllegalStateException("sin contenido"))
                return@LaunchedEffect
            }
            val g = store.cargarPartida()?.takeIf { it.sesionId == e.sesionId }
            val nivelGuardado = g?.nivelId?.let { CatalogoCampana.nivel(it) }
            val restaurado = g?.let { gg ->
                cont.entrada(gg.entradaId)?.let { AhorcadoPlayController.restaurar(gg, it, reloj, nivelGuardado) }
            }
            // Un nivel de campaña que no se pudo restaurar (p. ej. se reajustó en una actualización) se
            // reinicia limpio; una partida libre sigue como siempre.
            val nivelActivo = restaurado?.nivel ?: nivelElegido ?: nivelGuardado
            val entradaNivel = nivelActivo?.let { cont.entrada(it.entradaId) }
            if (restaurado == null && nivelActivo != null && entradaNivel == null) {
                // No debería pasar (una prueba comprueba que todo nivel apunta a una entrada real).
                coordinator.abandonar()
                return@LaunchedEffect
            }
            val c = restaurado ?: if (nivelActivo != null && entradaNivel != null) {
                AhorcadoPlayController.nueva(entradaNivel, Dificultad.FACIL, 0L, nivelActivo.reglas(), e.sesionId, reloj, nivelActivo)
            } else {
                val (semilla, entrada) = elegirSinRepetir(Random.nextLong(), cont.bolsa(dificultad.bolsa), ultimaEntradaId)
                AhorcadoPlayController.nueva(entrada, dificultad, semilla, AhorcadoBalance.reglasLibre(), e.sesionId, reloj)
            }
            c.onCambio = { x ->
                // Solo se guarda mientras la partida sigue en curso: abandonar/cerrar no la resucita.
                if (coordinator.estado.value is AhorcadoSesionUi.Jugando) store.guardarPartida(x.aGuardada())
            }
            ultimaEntradaId = c.entrada.id
            nivelElegido = c.nivel
            partidaDelControlador = e.partida
            controlador = c
            c.onCambio(c)
        }
        if (e is AhorcadoSesionUi.Terminada) {
            if (e.cierre is CierreAhorcado.Recompensado) ultimoCierreRecompensado = e.cierre
            // Con el resultado ya guardado en Michi (o en práctica) la partida guardada sobra.
            if (e.cierre !is CierreAhorcado.Error) {
                store.borrarPartida()
                guardada = null
            }
        }
    }

    fun descartarGuardada() {
        val g = store.cargarPartida() ?: return
        store.borrarPartida()
        guardada = null
        coordinator.descartarGuardada(g.sesionId)
    }

    fun empezar(michi: Boolean) {
        conMichi = michi
        nivelElegido = null
        pantalla = PantallaAhorcado.Menu
        descartarGuardada()
        store.guardarPrefs(AhorcadoPrefs(dificultad))
        if (contenido.isFailure) {
            coordinator.errorDeCarga(contenido.exceptionOrNull() ?: IllegalStateException("sin contenido"))
        } else if (michi) {
            coordinator.jugarConMichi()
        } else {
            coordinator.jugarPractica()
        }
    }

    /** Empieza un nivel de campaña desde el mapa. No hace nada si el nivel sigue bloqueado. */
    fun empezarNivel(nivel: NivelSpec, michi: Boolean) {
        if (!progreso.desbloqueado(nivel)) return
        conMichi = michi
        nivelElegido = nivel
        nivelSeleccionado = nivel
        pantalla = PantallaAhorcado.Campana
        descartarGuardada()
        if (contenido.isFailure) {
            coordinator.errorDeCarga(contenido.exceptionOrNull() ?: IllegalStateException("sin contenido"))
        } else if (michi) {
            coordinator.jugarConMichi()
        } else {
            coordinator.jugarPractica()
        }
    }

    /** «Siguiente nivel» desde el resultado: mismo modo (con Michi o práctica) que la partida anterior. */
    fun jugarSiguiente(nivel: NivelSpec) {
        if (!progreso.desbloqueado(nivel)) return
        nivelElegido = nivel
        nivelSeleccionado = nivel
        pantalla = PantallaAhorcado.Campana
        store.borrarPartida()
        guardada = null
        if (contenido.isFailure) {
            coordinator.errorDeCarga(contenido.exceptionOrNull() ?: IllegalStateException("sin contenido"))
        } else {
            coordinator.reiniciar(conMichi)
        }
    }

    /** Guarda el progreso al terminar un nivel (también en práctica). Una derrota no registra nada. */
    fun registrarCampana(c: AhorcadoPlayController) {
        val nivel = c.nivel ?: return
        val registro = progreso.registrar(nivel, c.estrellasGanadas())
        ultimoRegistro = registro
        if (registro.cambio) {
            progreso = registro.progreso
            store.guardarProgreso(registro.progreso)
        }
    }

    fun retomar() {
        val g = store.cargarPartida() ?: return
        val nivel = g.nivelId?.let { CatalogoCampana.nivel(it) }
        if (g.nivelId != null && nivel == null) {
            // Nivel de una versión que ya no existe: no se puede retomar.
            descartarGuardada()
            return
        }
        guardada = g
        conMichi = g.sesionId != null
        nivelElegido = nivel
        if (nivel != null) {
            nivelSeleccionado = nivel
            pantalla = PantallaAhorcado.Campana
        } else {
            dificultad = g.dificultad
            pantalla = PantallaAhorcado.Menu
        }
        coordinator.retomar(g.sesionId)
    }

    fun jugarOtra() {
        store.borrarPartida()
        guardada = null
        if (contenido.isFailure) {
            coordinator.errorDeCarga(contenido.exceptionOrNull() ?: IllegalStateException("sin contenido"))
        } else {
            coordinator.reiniciar(conMichi)
        }
    }

    fun abandonar() {
        store.borrarPartida()
        guardada = null
        coordinator.abandonar()
    }

    fun salir() {
        val cierre = (coordinator.estado.value as? AhorcadoSesionUi.Terminada)?.cierre ?: ultimoCierreRecompensado
        // Si se sale a mitad de partida (no debería: la pausa pide abandonar), se cuenta como abandono.
        if (coordinator.estado.value is AhorcadoSesionUi.Jugando) store.borrarPartida()
        coordinator.volver()
        onCerrar(cierre)
    }

    Dialog(
        onDismissRequest = { salir() },
        properties = DialogProperties(
            dismissOnBackPress = false, // «atrás» lo gestionan los BackHandler (la partida pausa antes de salir)
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        // «Atrás» en el mapa de campaña vuelve al menú; en el menú sale. Durante una partida manda el
        // BackHandler de PantallaJuego (se registra después y tiene prioridad).
        BackHandler(enabled = true) {
            if (pantalla == PantallaAhorcado.Campana && coordinator.estado.value !is AhorcadoSesionUi.Jugando) {
                pantalla = PantallaAhorcado.Menu
            } else {
                salir()
            }
        }
        val vista = LocalView.current
        DisposableEffect(vista) {
            vista.keepScreenOn = true
            onDispose { vista.keepScreenOn = false }
        }

        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val actual = estado
            val c = controlador
            val numPartida = when (actual) {
                is AhorcadoSesionUi.Jugando -> actual.partida
                is AhorcadoSesionUi.Cerrando -> actual.partida
                is AhorcadoSesionUi.Terminada -> actual.partida
                else -> -1
            }
            when {
                enDuelo && duelo != null -> DueloHub(
                    coordinator = duelo.first,
                    cercanos = duelo.second.peers(),
                    reglas = AhorcadoBalance.reglasLibre(),
                    dificultadInicial = dificultad,
                    onClose = { enDuelo = false }
                )
                enCoop && coop != null -> CoopHub(
                    coordinator = coop.first,
                    cercanos = coop.second.peers(),
                    onClose = { enCoop = false }
                )
                c != null && numPartida >= 0 && numPartida == partidaDelControlador -> {
                    val conSesion = c.sesionId != null
                    val modo = if (conSesion) "CON ${nombreMascota.uppercase()}" else "PRÁCTICA"
                    val nivelPartida = c.nivel
                    val acciones = nivelPartida?.let { n ->
                        AccionesCampana(
                            mensaje = ultimoRegistro?.takeIf { it.nivel.id == n.id }?.mensaje(),
                            siguiente = CatalogoCampana.siguiente(n)?.takeIf { progreso.desbloqueado(it) },
                            onSiguiente = { jugarSiguiente(it) },
                            onNiveles = {
                                pantalla = PantallaAhorcado.Campana
                                coordinator.volver()
                            },
                            onMenu = {
                                pantalla = PantallaAhorcado.Menu
                                coordinator.volver()
                            }
                        )
                    }
                    androidx.compose.runtime.key(numPartida) {
                        PantallaJuego(
                            controlador = c,
                            etiquetaModo = if (nivelPartida != null) "${nivelPartida.etiqueta()} · $modo" else modo,
                            onResultado = { r ->
                                // El progreso se guarda al terminar el nivel, antes y con independencia de lo que
                                // diga Michi. Una vez por partida: repetir el aviso (recomposición) no repite nada.
                                if (registradaEnPartida != numPartida) {
                                    registradaEnPartida = numPartida
                                    registrarCampana(c)
                                }
                                coordinator.partidaTerminada(r)
                            },
                            onAbandonar = { abandonar() },
                            onMenu = {
                                pantalla = if (nivelPartida != null) PantallaAhorcado.Campana else PantallaAhorcado.Menu
                                coordinator.volver()
                            },
                            pie = { PieResultado(actual, nombreMascota, coordinator, conMichi, ::jugarOtra, acciones) }
                        )
                    }
                }
                actual is AhorcadoSesionUi.Jugando -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Preparando la partida…", fontSize = 14.sp)
                }
                pantalla == PantallaAhorcado.Campana -> PantallaCampana(
                    progreso = progreso,
                    seleccionado = nivelSeleccionado,
                    nombreMascota = nombreMascota,
                    habilitado = actual !is AhorcadoSesionUi.Abriendo && actual !is AhorcadoSesionUi.Cerrando && contenido.isSuccess,
                    avisos = {
                        AvisosSesion(actual, nombreMascota, contenido.isSuccess)
                        guardada?.let { g ->
                            AvisoGuardada(g, onContinuar = { retomar() }, habilitado = actual !is AhorcadoSesionUi.Abriendo)
                        }
                    },
                    onSeleccionar = { nivelSeleccionado = it },
                    onJugarConMichi = { empezarNivel(it, true) },
                    onPractica = { empezarNivel(it, false) },
                    onVolver = { pantalla = PantallaAhorcado.Menu }
                )
                else -> MenuAhorcado(
                    estado = actual,
                    nombre = nombreMascota,
                    dificultad = dificultad,
                    onDificultad = { dificultad = it },
                    guardada = guardada,
                    progreso = progreso,
                    contenidoListo = contenido.isSuccess,
                    onJugarConMichi = { empezar(true) },
                    onPractica = { empezar(false) },
                    onCampana = {
                        pantalla = PantallaAhorcado.Campana
                        nivelSeleccionado = nivelSeleccionado ?: progreso.proximoNivel()
                    },
                    onContinuar = { retomar() },
                    onDescartar = { descartarGuardada() },
                    onDuelo = duelo?.let { { enDuelo = true } },
                    onCoop = coop?.let { { enCoop = true } },
                    onVolver = { salir() }
                )
            }
        }
    }
}

/** Lo que el resultado de un nivel de campaña añade a la pantalla: novedad del progreso y a dónde ir. */
private class AccionesCampana(
    val mensaje: String?,
    /** El nivel que se acaba de abrir (o ya estaba abierto) tras este; null si no hay o sigue bloqueado. */
    val siguiente: NivelSpec?,
    val onSiguiente: (NivelSpec) -> Unit,
    val onNiveles: () -> Unit,
    val onMenu: () -> Unit
)

@Composable
private fun ColumnScope.PieResultado(
    estado: AhorcadoSesionUi,
    nombre: String,
    coordinator: AhorcadoSessionCoordinator,
    conMichi: Boolean,
    onJugarOtra: () -> Unit,
    campana: AccionesCampana? = null
) {
    val esquema = MaterialTheme.colorScheme
    campana?.mensaje?.let { m ->
        Text(m, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
    when (estado) {
        is AhorcadoSesionUi.Cerrando ->
            Text("Guardando el resultado…", fontSize = 14.sp, color = esquema.onSurfaceVariant)
        is AhorcadoSesionUi.Terminada -> {
            val cierre = estado.cierre
            if (cierre == null) {
                Text("Partida de práctica: sin recompensa.", fontSize = 14.sp, color = esquema.onSurfaceVariant, textAlign = TextAlign.Center)
            } else {
                Text(
                    cierre.texto(nombre),
                    fontSize = 14.sp,
                    fontWeight = if (cierre.recompensado) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center
                )
                if (cierre is CierreAhorcado.Error) {
                    BotonAhorcado("Reintentar", { coordinator.reintentarCierre() }, Modifier.fillMaxWidth(), principal = true)
                }
            }
        }
        else -> Unit
    }
    val ocupado = estado is AhorcadoSesionUi.Cerrando
    if (campana == null) {
        BotonAhorcado(
            texto = if (conMichi) "Jugar otra vez" else "Otra partida de práctica",
            onClick = onJugarOtra,
            modifier = Modifier.fillMaxWidth(),
            principal = true,
            habilitado = !ocupado
        )
        BotonAhorcado("Menú", { coordinator.volver() }, Modifier.fillMaxWidth(), habilitado = !ocupado)
    } else {
        // Campaña: seguir (si hay nivel abierto), repetir para mejorar las estrellas, o volver al mapa.
        campana.siguiente?.let { sig ->
            BotonAhorcado("Siguiente nivel", { campana.onSiguiente(sig) }, Modifier.fillMaxWidth(), principal = true, habilitado = !ocupado)
        }
        BotonAhorcado(
            texto = "Repetir nivel",
            onClick = onJugarOtra,
            modifier = Modifier.fillMaxWidth(),
            principal = campana.siguiente == null,
            habilitado = !ocupado
        )
        BotonAhorcado("Niveles", campana.onNiveles, Modifier.fillMaxWidth(), habilitado = !ocupado)
        BotonAhorcado("Menú", campana.onMenu, Modifier.fillMaxWidth(), habilitado = !ocupado)
    }
}

/** Avisos de la sesión (Michi no puede jugar, error de carga…): los comparten el menú y el mapa. */
@Composable
private fun AvisosSesion(estado: AhorcadoSesionUi, nombre: String, contenidoListo: Boolean) {
    val esquema = MaterialTheme.colorScheme
    when (estado) {
        is AhorcadoSesionUi.NoDisponible -> Aviso(
            estado.motivo.texto(nombre) + " Puedes jugar sin recompensa: esa partida no cuenta para analizar."
        )
        is AhorcadoSesionUi.ErrorCarga -> Aviso(
            "No se pudo abrir el Ahorcado. Inténtalo de nuevo o vuelve a $nombre." +
                (estado.causa.message?.takeIf { it.isNotBlank() }?.let { "\n($it)" } ?: "")
        )
        is AhorcadoSesionUi.Abriendo -> Text("Preparando la partida…", fontSize = 14.sp, color = esquema.onSurfaceVariant)
        is AhorcadoSesionUi.Cerrando -> Text("Guardando el resultado anterior…", fontSize = 14.sp, color = esquema.onSurfaceVariant)
        else -> Unit
    }
    if (!contenidoListo) {
        Aviso("No se pudieron cargar las palabras. Actualiza la app e inténtalo de nuevo.")
    }
}

/** En el mapa: hay una partida a medias; empezar un nivel la descarta, así que se ofrece continuarla. */
@Composable
private fun AvisoGuardada(g: PartidaGuardada, onContinuar: () -> Unit, habilitado: Boolean) {
    val esquema = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(esquema.secondaryContainer)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "Tienes una partida a medias (${descripcionGuardada(g)}). Si empiezas otro nivel, se descarta y no cuenta para analizar.",
            fontSize = 14.sp,
            color = esquema.onSecondaryContainer
        )
        BotonAhorcado("Continuar la partida", onContinuar, Modifier.fillMaxWidth(), habilitado = habilitado)
    }
}

/** «Campaña · Mundo 2 · Callejero · Nivel 3» o «Fácil»: qué era la partida guardada. */
private fun descripcionGuardada(g: PartidaGuardada): String =
    CatalogoCampana.nivel(g.nivelId)?.let { "Campaña · ${it.etiqueta()}" } ?: g.dificultad.titulo

@Composable
private fun MenuAhorcado(
    estado: AhorcadoSesionUi,
    nombre: String,
    dificultad: Dificultad,
    onDificultad: (Dificultad) -> Unit,
    guardada: PartidaGuardada?,
    progreso: ProgresoCampana,
    contenidoListo: Boolean,
    onJugarConMichi: () -> Unit,
    onPractica: () -> Unit,
    onCampana: () -> Unit,
    onContinuar: () -> Unit,
    onDescartar: () -> Unit,
    onDuelo: (() -> Unit)?,
    onCoop: (() -> Unit)?,
    onVolver: () -> Unit
) {
    val esquema = MaterialTheme.colorScheme
    val abriendo = estado is AhorcadoSesionUi.Abriendo
    val reglas = AhorcadoBalance.reglasLibre()
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BotonAhorcado("✕ Volver", onVolver)
            Column {
                Text("AHORCADO DE MICHI", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                Text("Compañero: $nombre", fontSize = 12.sp, color = esquema.onSurfaceVariant)
            }
        }

        AvisosSesion(estado, nombre, contenidoListo)

        if (guardada != null) {
            val restante = (guardada.tiempoTotalMs - guardada.transcurridoMs).coerceAtLeast(0L)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(esquema.secondaryContainer)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Tienes una partida a medias", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = esquema.onSecondaryContainer)
                Text(
                    "${descripcionGuardada(guardada)} · ${guardada.jugadas.size} jugadas · quedan ${formatoTiempo(restante)}",
                    fontSize = 13.sp,
                    color = esquema.onSecondaryContainer
                )
                BotonAhorcado("Continuar", onContinuar, Modifier.fillMaxWidth(), principal = true, habilitado = !abriendo)
                BotonAhorcado("Descartarla (no cuenta para analizar)", onDescartar, Modifier.fillMaxWidth(), habilitado = !abriendo)
            }
        }

        // Campaña: 4 mundos de 5 niveles. El progreso se ve aquí y en el mapa.
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(esquema.primaryContainer)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Campaña", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = esquema.onPrimaryContainer, modifier = Modifier.semantics { heading() })
            Text(
                "${progreso.nivelesSuperados} de ${CatalogoCampana.niveles.size} niveles · " +
                    "${progreso.totalEstrellas} de ${CatalogoCampana.niveles.size * AhorcadoBalance.MAX_ESTRELLAS} estrellas",
                fontSize = 13.sp,
                color = esquema.onPrimaryContainer
            )
            BotonAhorcado(
                texto = when {
                    progreso.completa -> "CAMPAÑA (completada)"
                    progreso.nivelesSuperados == 0 -> "EMPEZAR LA CAMPAÑA"
                    else -> "CONTINUAR LA CAMPAÑA"
                },
                onClick = onCampana,
                modifier = Modifier.fillMaxWidth(),
                principal = true,
                habilitado = contenidoListo && !abriendo
            )
        }

        // Duelo cercano: solo si el flag está encendido y hay malla. Sin recompensa para Michi.
        if (onDuelo != null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(esquema.tertiaryContainer)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Duelo cercano", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = esquema.onTertiaryContainer, modifier = Modifier.semantics { heading() })
                Text(
                    "Reta a alguien que tengas cerca: los dos juegan la misma palabra y gana quien la resuelva con menos turnos. " +
                        "Es solo por diversión: no da recompensa a $nombre.",
                    fontSize = 13.sp,
                    color = esquema.onTertiaryContainer
                )
                BotonAhorcado(
                    texto = "DUELO CERCANO",
                    onClick = onDuelo,
                    modifier = Modifier.fillMaxWidth(),
                    habilitado = contenidoListo && !abriendo
                )
            }
        }

        // Cooperativo cercano (Fase 6): frase compartida por turnos alternados. Sin recompensa para Michi.
        if (onCoop != null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(esquema.secondaryContainer)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Cooperativo cercano", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = esquema.onSecondaryContainer, modifier = Modifier.semantics { heading() })
                Text(
                    "Resuelvan una frase juntos por turnos alternados (4 errores por persona y 20 s por turno). " +
                        "Es solo por diversión: no da recompensa a $nombre.",
                    fontSize = 13.sp,
                    color = esquema.onSecondaryContainer
                )
                BotonAhorcado(
                    texto = "COOPERATIVO CERCANO",
                    onClick = onCoop,
                    modifier = Modifier.fillMaxWidth(),
                    habilitado = contenidoListo && !abriendo
                )
            }
        }

        Text("Partida libre", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        Text("Dificultad", fontSize = 13.sp, color = esquema.onSurfaceVariant)
        for (d in Dificultad.entries) {
            TarjetaOpcion(d.titulo, d.detalle, elegida = d == dificultad, onClick = { onDificultad(d) })
        }

        Text(
            "${reglas.maxErrores} errores y ${formatoTiempo(reglas.tiempoTotalMs)} de tiempo. " +
                "Cuenta para analizar a $nombre si completas la palabra con al menos ${AhorcadoBalance.MIN_TURNOS_RECOMPENSA} turnos.",
            fontSize = 13.sp,
            color = esquema.onSurfaceVariant
        )

        BotonAhorcado(
            texto = if (abriendo) "Preparando…" else "JUGAR CON ${nombre.uppercase()}",
            onClick = { if (!abriendo) onJugarConMichi() },
            modifier = Modifier.fillMaxWidth(),
            principal = true,
            habilitado = !abriendo && contenidoListo
        )
        BotonAhorcado(
            texto = "Jugar sin recompensa (práctica)",
            onClick = { if (!abriendo) onPractica() },
            modifier = Modifier.fillMaxWidth(),
            habilitado = !abriendo && contenidoListo
        )
    }
}

@Composable
private fun Aviso(texto: String) {
    val esquema = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(esquema.surfaceVariant)
            .padding(12.dp)
    ) {
        Text(texto, fontSize = 14.sp, color = esquema.onSurfaceVariant)
    }
}
