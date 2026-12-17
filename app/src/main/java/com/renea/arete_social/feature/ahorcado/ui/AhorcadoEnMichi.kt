package com.renea.arete_social.feature.ahorcado.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.renea.arete_social.AreteApp
import com.renea.arete_social.domain.model.FeatureFlags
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
import com.renea.arete_social.feature.juegos.mesh.InvitacionMichiVigente
import com.renea.arete_social.feature.ahorcado.integration.mesh.modoInvitacionCoop
import com.renea.arete_social.feature.ahorcado.match.DueloCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Pestañas del menú principal del Ahorcado. */
private enum class PantallaAhorcado(val titulo: String) {
    Menu("Libre"),
    Campana("Campaña"),
    Cercano("Cercano")
}

private enum class CategoriaDificultad(val titulo: String) {
    PALABRAS("Palabras"),
    CULTURA("Cultura pop")
}

/**
 * El Ahorcado dentro de Michi: pantalla completa abierta desde ANALIZAR → «Desfragmentar».
 */
@Composable
internal fun AhorcadoEnMichi(
    coordinator: AhorcadoSessionCoordinator,
    nombreMascota: String,
    interrumpirPorLlamada: Boolean = false,
    invitacionInicial: InvitacionMichiVigente? = null,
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

    var progreso by remember { mutableStateOf(store.cargarProgreso()) }
    var pantalla by remember { mutableStateOf(PantallaAhorcado.Menu) }
    var nivelElegido by remember { mutableStateOf<NivelSpec?>(null) }
    var nivelSeleccionado by remember { mutableStateOf(progreso.proximoNivel()) }
    var ultimoRegistro by remember { mutableStateOf<RegistroCampana?>(null) }
    var registradaEnPartida by remember { mutableIntStateOf(-1) }

    val iniciarCooperativo = invitacionInicial?.modo == modoInvitacionCoop
    var enDuelo by remember(invitacionInicial) {
        mutableStateOf(invitacionInicial != null && !iniciarCooperativo)
    }
    var enCoop by remember(invitacionInicial) {
        mutableStateOf(invitacionInicial != null && iniciarCooperativo)
    }
    val dueloScopeJob = remember(invitacionInicial) { SupervisorJob() }
    val cercanos = remember {
        val c = (contexto.applicationContext as? AreteApp)?.contenedor ?: return@remember null
        val yo: () -> String? = { runCatching { c.usuarioIdActual() }.getOrNull() }
        AreteAhorcadoCercanos(c.detectorProximidad, yo)
    }
    val duelo = remember(dueloScopeJob) {
        val c = (contexto.applicationContext as? AreteApp)?.contenedor
        if (!FeatureFlags.AHORCADO_DUELO || c == null || cercanos == null) {
            null
        } else {
            val yo: () -> String? = { runCatching { c.usuarioIdActual() }.getOrNull() }
            Pair(
                DueloCoordinator(
                    transport = AreteAhorcadoTransport(c.messageRouter, yo, invitacionInicial?.paquete?.takeUnless { iniciarCooperativo }),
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
    val coop = remember(dueloScopeJob) {
        val c = (contexto.applicationContext as? AreteApp)?.contenedor
        if (!FeatureFlags.AHORCADO_COOP || c == null || cercanos == null) {
            null
        } else {
            val yo: () -> String? = { runCatching { c.usuarioIdActual() }.getOrNull() }
            Pair(
                CoopCoordinator(
                    transport = AreteAhorcadoTransport(c.messageRouter, yo, invitacionInicial?.paquete?.takeIf { iniciarCooperativo }),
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
            CoroutineScope(Dispatchers.Default).launch {
                delay(450L)
                dueloScopeJob.cancel()
            }
        }
    }

    LaunchedEffect(Unit) {
        if (coordinator.estado.value !is AhorcadoSesionUi.Jugando) coordinator.volver()
    }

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
            val nivelActivo = restaurado?.nivel ?: nivelElegido ?: nivelGuardado
            val entradaNivel = nivelActivo?.let { cont.entrada(it.entradaId) }
            if (restaurado == null && nivelActivo != null && entradaNivel == null) {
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
        if (coordinator.estado.value is AhorcadoSesionUi.Jugando) store.borrarPartida()
        coordinator.volver()
        onCerrar(cierre)
    }

    // Una llamada aceptada tiene prioridad. Usa el mismo cierre que el botón salir.
    LaunchedEffect(interrumpirPorLlamada) {
        if (interrumpirPorLlamada) salir()
    }

    Dialog(
        onDismissRequest = { salir() },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        BackHandler(enabled = true) {
            if (pantalla != PantallaAhorcado.Menu && coordinator.estado.value !is AhorcadoSesionUi.Jugando) {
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

        com.renea.arete_social.gui.tamagotchi.MichiPortraitGameFrame(MaterialTheme.colorScheme.background) {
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
                    soloInvitacion = invitacionInicial != null,
                    onClose = { if (invitacionInicial != null) onCerrar(null) else enDuelo = false }
                )
                enCoop && coop != null -> CoopHub(
                    coordinator = coop.first,
                    cercanos = coop.second.peers(),
                    soloInvitacion = invitacionInicial != null,
                    onClose = { if (invitacionInicial != null) onCerrar(null) else enCoop = false }
                )
                c != null && numPartida >= 0 && numPartida == partidaDelControlador -> {
                    val conSesion = c.sesionId != null
                    val modo = if (conSesion) "Con $nombreMascota" else "Práctica"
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
                else -> ShellAhorcado(
                    pantalla = pantalla,
                    onPantalla = { p ->
                        pantalla = p
                        if (p == PantallaAhorcado.Campana) {
                            nivelSeleccionado = nivelSeleccionado ?: progreso.proximoNivel()
                        }
                    },
                    estado = actual,
                    nombre = nombreMascota,
                    dificultad = dificultad,
                    onDificultad = {
                        dificultad = it
                        store.guardarPrefs(AhorcadoPrefs(it))
                    },
                    guardada = guardada,
                    progreso = progreso,
                    seleccionado = nivelSeleccionado,
                    onSeleccionarNivel = { nivelSeleccionado = it },
                    contenidoListo = contenido.isSuccess,
                    onJugarConMichi = { empezar(true) },
                    onPractica = { empezar(false) },
                    onJugarNivelConMichi = { empezarNivel(it, true) },
                    onJugarNivelPractica = { empezarNivel(it, false) },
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

private class AccionesCampana(
    val mensaje: String?,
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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BotonAhorcado("Niveles", campana.onNiveles, Modifier.weight(1f), habilitado = !ocupado)
            BotonAhorcado("Menú", campana.onMenu, Modifier.weight(1f), habilitado = !ocupado)
        }
    }
}

@Composable
private fun ShellAhorcado(
    pantalla: PantallaAhorcado,
    onPantalla: (PantallaAhorcado) -> Unit,
    estado: AhorcadoSesionUi,
    nombre: String,
    dificultad: Dificultad,
    onDificultad: (Dificultad) -> Unit,
    guardada: PartidaGuardada?,
    progreso: ProgresoCampana,
    seleccionado: NivelSpec?,
    onSeleccionarNivel: (NivelSpec) -> Unit,
    contenidoListo: Boolean,
    onJugarConMichi: () -> Unit,
    onPractica: () -> Unit,
    onJugarNivelConMichi: (NivelSpec) -> Unit,
    onJugarNivelPractica: (NivelSpec) -> Unit,
    onContinuar: () -> Unit,
    onDescartar: () -> Unit,
    onDuelo: (() -> Unit)?,
    onCoop: (() -> Unit)?,
    onVolver: () -> Unit
) {
    val esquema = MaterialTheme.colorScheme
    val abriendo = estado is AhorcadoSesionUi.Abriendo
    val maximoEstrellas = CatalogoCampana.niveles.size * AhorcadoBalance.MAX_ESTRELLAS
    val tieneCercano = onDuelo != null || onCoop != null
    val tabs = remember(tieneCercano) {
        if (tieneCercano) listOf(PantallaAhorcado.Menu, PantallaAhorcado.Campana, PantallaAhorcado.Cercano)
        else listOf(PantallaAhorcado.Menu, PantallaAhorcado.Campana)
    }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .background(esquema.background)
    ) {
        EncabezadoAhorcado(
            titulo = "Ahorcado",
            subtitulo = "Con $nombre",
            onCerrar = onVolver,
            iconoAtras = false,
            descripcionCerrar = "Volver a $nombre",
            trailing = {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(esquema.surface)
                        .border(1.dp, esquema.outline.copy(alpha = 0.45f), RoundedCornerShape(99.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    AhorcadoIcons.Star(esquema.primary, Modifier.size(14.dp))
                    Text("${progreso.totalEstrellas}/$maximoEstrellas", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        )

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (pantalla) {
                PantallaAhorcado.Menu -> TabLibre(
                    estado = estado,
                    nombre = nombre,
                    dificultad = dificultad,
                    onDificultad = onDificultad,
                    guardada = guardada,
                    contenidoListo = contenidoListo,
                    onJugarConMichi = onJugarConMichi,
                    onPractica = onPractica,
                    onContinuar = onContinuar,
                    onDescartar = onDescartar
                )
                PantallaAhorcado.Campana -> PantallaCampana(
                    progreso = progreso,
                    seleccionado = seleccionado,
                    nombreMascota = nombre,
                    habilitado = estado !is AhorcadoSesionUi.Abriendo && estado !is AhorcadoSesionUi.Cerrando && contenidoListo,
                    avisos = {
                        AvisosSesion(estado, nombre, contenidoListo)
                        guardada?.let { g ->
                            AvisoGuardada(g, onContinuar = onContinuar, habilitado = !abriendo)
                        }
                    },
                    onSeleccionar = onSeleccionarNivel,
                    onJugarConMichi = onJugarNivelConMichi,
                    onPractica = onJugarNivelPractica,
                    onVolver = { onPantalla(PantallaAhorcado.Menu) },
                    mostrarCabecera = false
                )
                PantallaAhorcado.Cercano -> TabCercano(
                    nombre = nombre,
                    habilitado = contenidoListo && !abriendo,
                    onDuelo = onDuelo,
                    onCoop = onCoop
                )
            }
        }

        AhorcadoBottomNav(
            tabs = tabs,
            actual = pantalla,
            onSelect = onPantalla
        )
    }
}

@Composable
private fun TabLibre(
    estado: AhorcadoSesionUi,
    nombre: String,
    dificultad: Dificultad,
    onDificultad: (Dificultad) -> Unit,
    guardada: PartidaGuardada?,
    contenidoListo: Boolean,
    onJugarConMichi: () -> Unit,
    onPractica: () -> Unit,
    onContinuar: () -> Unit,
    onDescartar: () -> Unit
) {
    val esquema = MaterialTheme.colorScheme
    val abriendo = estado is AhorcadoSesionUi.Abriendo
    val reglas = AhorcadoBalance.reglasLibre()
    var categoria by remember(dificultad) {
        mutableStateOf(
            if (dificultad == Dificultad.FACIL || dificultad == Dificultad.NORMAL) CategoriaDificultad.PALABRAS
            else CategoriaDificultad.CULTURA
        )
    }
    val opcionesCategoria = remember(categoria) {
        if (categoria == CategoriaDificultad.PALABRAS) {
            listOf(Dificultad.FACIL, Dificultad.NORMAL)
        } else {
            listOf(Dificultad.CULTURA_FACIL, Dificultad.CULTURA_NORMAL, Dificultad.CULTURA_DIFICIL)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AvisosSesion(estado, nombre, contenidoListo)

            if (guardada != null) {
                val restante = (guardada.tiempoTotalMs - guardada.transcurridoMs).coerceAtLeast(0L)
                TarjetaAhorcado(destacada = true) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Partida en curso", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        EtiquetaAhorcado("${formatoTiempo(restante)}", destacada = true)
                    }
                    Text(
                        "${descripcionGuardada(guardada)} · ${guardada.jugadas.size} jugadas",
                        fontSize = 13.sp,
                        color = esquema.onSurfaceVariant
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BotonAhorcado("Descartar", onDescartar, Modifier.weight(1f), habilitado = !abriendo)
                        BotonAhorcado("Continuar", onContinuar, Modifier.weight(1.4f), principal = true, habilitado = !abriendo)
                    }
                }
            }

            // Selector limpio de categoría (Palabras vs Cultura pop) + dificultad
            Text("Modo libre · Dificultad", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(esquema.surfaceVariant.copy(alpha = 0.65f))
                    .border(1.dp, esquema.outline.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (cat in CategoriaDificultad.entries) {
                    val activa = cat == categoria
                    Box(
                        Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (activa) esquema.primary else Color.Transparent)
                            .clickable(role = Role.Tab) {
                                categoria = cat
                                val lista = if (cat == CategoriaDificultad.PALABRAS) {
                                    listOf(Dificultad.FACIL, Dificultad.NORMAL)
                                } else {
                                    listOf(Dificultad.CULTURA_FACIL, Dificultad.CULTURA_NORMAL, Dificultad.CULTURA_DIFICIL)
                                }
                                if (dificultad !in lista) onDificultad(lista.first())
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            cat.titulo,
                            fontSize = 13.sp,
                            fontWeight = if (activa) FontWeight.Bold else FontWeight.Medium,
                            color = if (activa) esquema.onPrimary else esquema.onSurface
                        )
                    }
                }
            }

            for (d in opcionesCategoria) {
                TarjetaOpcion(d.titulo, d.detalle, elegida = d == dificultad, onClick = { onDificultad(d) })
            }

            TarjetaAhorcado {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EtiquetaAhorcado("${reglas.maxErrores} errores")
                    EtiquetaAhorcado(formatoTiempo(reglas.tiempoTotalMs))
                    EtiquetaAhorcado("Mín. ${AhorcadoBalance.MIN_TURNOS_RECOMPENSA} turnos")
                }
                Text(
                    "Resuelve la palabra con al menos ${AhorcadoBalance.MIN_TURNOS_RECOMPENSA} turnos para analizar a $nombre.",
                    fontSize = 12.sp,
                    color = esquema.onSurfaceVariant
                )
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .background(esquema.background)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BotonAhorcado(
                texto = if (abriendo) "Preparando…" else "Jugar con $nombre",
                onClick = { if (!abriendo) onJugarConMichi() },
                modifier = Modifier.fillMaxWidth(),
                principal = true,
                habilitado = !abriendo && contenidoListo,
                leadingIcon = { color -> AhorcadoIcons.Play(color, Modifier.size(16.dp)) }
            )
            BotonAhorcado(
                texto = "Práctica libre (sin recompensa)",
                onClick = { if (!abriendo) onPractica() },
                modifier = Modifier.fillMaxWidth(),
                habilitado = !abriendo && contenidoListo
            )
        }
    }
}

@Composable
private fun TabCercano(
    nombre: String,
    habilitado: Boolean,
    onDuelo: (() -> Unit)?,
    onCoop: (() -> Unit)?
) {
    val esquema = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Multijugador cercano", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
        Text(
            "Juega con teléfonos cercanos por Bluetooth o Wi‑Fi. Solo por diversión: no da recompensa a $nombre.",
            fontSize = 12.sp,
            color = esquema.onSurfaceVariant
        )

        if (onDuelo != null) {
            TarjetaAhorcado(destacada = true) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Duelo cercano", fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                    EtiquetaAhorcado("1 VS 1", destacada = true)
                }
                Text(
                    "Los dos juegan la misma palabra por separado. Gana quien la resuelva con menos turnos.",
                    fontSize = 13.sp,
                    color = esquema.onSurfaceVariant
                )
                BotonAhorcado(
                    texto = "Abrir Duelo cercano",
                    onClick = onDuelo,
                    modifier = Modifier.fillMaxWidth(),
                    principal = true,
                    habilitado = habilitado
                )
            }
        }

        if (onCoop != null) {
            TarjetaAhorcado {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Cooperativo cercano", fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                    EtiquetaAhorcado("EN EQUIPO")
                }
                Text(
                    "Resuelvan una frase juntos por turnos alternados (4 errores por persona y 20 s por turno).",
                    fontSize = 13.sp,
                    color = esquema.onSurfaceVariant
                )
                BotonAhorcado(
                    texto = "Abrir Cooperativo cercano",
                    onClick = onCoop,
                    modifier = Modifier.fillMaxWidth(),
                    habilitado = habilitado
                )
            }
        }
    }
}

@Composable
private fun AhorcadoBottomNav(
    tabs: List<PantallaAhorcado>,
    actual: PantallaAhorcado,
    onSelect: (PantallaAhorcado) -> Unit
) {
    val esquema = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .background(esquema.surface)
            .border(1.dp, esquema.outline.copy(alpha = 0.4f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (tab in tabs) {
            val activa = tab == actual
            val color = if (activa) esquema.primary else esquema.onSurfaceVariant
            Column(
                Modifier
                    .weight(1f)
                    .height(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Tab, onClickLabel = tab.titulo) { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (activa) esquema.primary.copy(alpha = 0.14f) else Color.Transparent)
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when (tab) {
                        PantallaAhorcado.Menu -> AhorcadoIcons.Letters(color, Modifier.size(18.dp))
                        PantallaAhorcado.Campana -> AhorcadoIcons.Campaign(color, Modifier.size(18.dp))
                        PantallaAhorcado.Cercano -> AhorcadoIcons.Nearby(color, Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    tab.titulo,
                    fontSize = 12.sp,
                    fontWeight = if (activa) FontWeight.Bold else FontWeight.Medium,
                    color = color,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun AvisosSesion(estado: AhorcadoSesionUi, nombre: String, contenidoListo: Boolean) {
    val esquema = MaterialTheme.colorScheme
    when (estado) {
        is AhorcadoSesionUi.NoDisponible -> Aviso(
            estado.motivo.texto(nombre) + " Puedes jugar en modo práctica sin recompensa."
        )
        is AhorcadoSesionUi.ErrorCarga -> Aviso(
            "No se pudo abrir el Ahorcado. Inténtalo de nuevo o vuelve a $nombre." +
                (estado.causa.message?.takeIf { it.isNotBlank() }?.let { "\n($it)" } ?: "")
        )
        is AhorcadoSesionUi.Abriendo -> Text("Preparando la partida…", fontSize = 13.sp, color = esquema.onSurfaceVariant)
        is AhorcadoSesionUi.Cerrando -> Text("Guardando el resultado anterior…", fontSize = 13.sp, color = esquema.onSurfaceVariant)
        else -> Unit
    }
    if (!contenidoListo) {
        Aviso("No se pudieron cargar las palabras. Actualiza la app e inténtalo de nuevo.")
    }
}

@Composable
private fun AvisoGuardada(g: PartidaGuardada, onContinuar: () -> Unit, habilitado: Boolean) {
    val esquema = MaterialTheme.colorScheme
    TarjetaAhorcado(destacada = true) {
        Text(
            "Tienes una partida a medias (${descripcionGuardada(g)}). Empezar otro nivel la descarta.",
            fontSize = 13.sp,
            color = esquema.onSurface
        )
        BotonAhorcado("Continuar la partida", onContinuar, Modifier.fillMaxWidth(), principal = true, habilitado = habilitado)
    }
}

private fun descripcionGuardada(g: PartidaGuardada): String =
    CatalogoCampana.nivel(g.nivelId)?.let { "Campaña · ${it.etiqueta()}" } ?: g.dificultad.titulo

@Composable
private fun Aviso(texto: String) {
    val esquema = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(esquema.surfaceVariant.copy(alpha = 0.65f))
            .border(1.dp, esquema.outline.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Text(texto, fontSize = 13.sp, color = esquema.onSurface)
    }
}
