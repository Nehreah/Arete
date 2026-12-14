package com.renea.arete_social.gui.tamagotchi

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.renea.arete_social.R
import com.renea.arete_social.feature.tamagotchi.model.PetType
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.renea.arete_social.data.local.ajustes.AjustesParche
import com.renea.arete_social.domain.proximity.DetectorProximidad
import com.renea.arete_social.domain.repository.RepositorioEventos
import com.renea.arete_social.domain.repository.RepositorioLibreria
import com.renea.arete_social.domain.repository.RepositorioUsuarios
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoPlayBridgeLocal
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoSesionViewModel
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoSesionViewModelFactory
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoSessionCoordinator
import com.renea.arete_social.feature.ahorcado.integration.CierreAhorcado
import com.renea.arete_social.feature.ahorcado.integration.texto
import com.renea.arete_social.feature.ahorcado.ui.AhorcadoEnMichi
import com.renea.arete_social.feature.miausnake.integration.CierreSnake
import com.renea.arete_social.feature.miausnake.integration.MiauSnakeSesionViewModel
import com.renea.arete_social.feature.miausnake.integration.MiauSnakeSesionViewModelFactory
import com.renea.arete_social.feature.miausnake.integration.MichiPlayBridgeLocal
import com.renea.arete_social.feature.miausnake.integration.SnakeSessionCoordinator
import com.renea.arete_social.feature.miausnake.integration.texto
import com.renea.arete_social.feature.miausnake.ui.host.MiauSnakeEnMichi
import com.renea.arete_social.feature.personajes.data.RepositorioCasaLocal
import com.renea.arete_social.feature.personajes.data.RepositorioPersonajesLocal
import com.renea.arete_social.feature.personajes.logic.MotorAmbiente
import com.renea.arete_social.feature.personajes.model.ambiente.CatalogoAmbientes
import com.renea.arete_social.feature.personajes.model.ambiente.PersonajeEnAmbiente
import com.renea.arete_social.feature.personajes.model.ambiente.TipoAmbiente
import com.renea.arete_social.feature.personajes.model.escena.CoordenadaTile
import com.renea.arete_social.feature.tamagotchi.data.PetRepository
import com.renea.arete_social.feature.tamagotchi.logic.canPlay
import com.renea.arete_social.feature.tamagotchi.logic.rasgos
import com.renea.arete_social.feature.tamagotchi.logic.resumenAtencionHoy
import com.renea.arete_social.feature.tamagotchi.logic.xpParaSubir
import com.renea.arete_social.feature.tamagotchi.model.PetBalance
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.feature.tamagotchi.model.PetMood
import com.renea.arete_social.feature.tamagotchi.model.PetStage
import com.renea.arete_social.feature.tamagotchi.viewmodel.PetUiState
import com.renea.arete_social.feature.tamagotchi.viewmodel.PetViewModel
import com.renea.arete_social.feature.tamagotchi.viewmodel.PetViewModelFactory
import com.renea.arete_social.gui.personajes.AmbienteScreen
import com.renea.arete_social.gui.personajes.CasaScreen
import com.renea.arete_social.gui.personajes.MundoSocialContent
import com.renea.arete_social.gui.personajes.VisitasScreen
import com.renea.arete_social.gui.tamagotchi.theme.DangerRed
import com.renea.arete_social.gui.tamagotchi.theme.PetGameTheme
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import com.renea.arete_social.gui.tamagotchi.theme.SuccessGreen
import com.renea.arete_social.gui.theme.AreteDimens
import com.renea.arete_social.gui.theme.RadarButton
import kotlinx.coroutines.launch

private enum class PetGame { SNAKE, HANGMAN }

private enum class PetTab(val titulo: String) {
    COMPANERO("Compañero"),
    ESPACIOS("Espacios"),
    PROGRESO("Progreso")
}

private sealed interface VistaEspacio {
    data object Casa : VistaEspacio
    data object Visitas : VistaEspacio
    data class Ambiente(val tipo: TipoAmbiente) : VistaEspacio
}

/**
 * Pantalla principal de Michi ("Santuario Táctico"):
 *  - Cabecera serena con nombre editable, estado público 24h, notas y toggle de Parche.
 *  - Navegación por pestañas ligeras: Compañero (cuidado sin scroll), Espacios (Mundo Social) y Progreso.
 *  - Dock inferior siempre visible con las 5 acciones de cuidado.
 *  - Visitas a mascotas de otras personas en modo solo lectura.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PetScreen(
    repository: PetRepository,
    ownerId: String,
    viewerId: String,
    onAtras: () -> Unit,
    modifier: Modifier = Modifier,
    ownerNombre: String = "Usuario",
    detectorProximidad: DetectorProximidad? = null,
    repositorioEventos: RepositorioEventos? = null,
    repositorioUsuarios: RepositorioUsuarios? = null,
    repositorioLibreria: RepositorioLibreria? = null,
    onEstadoCambiado: ((String?, Long?) -> Unit)? = null,
    inmersivo: Boolean = false,
    onImmersiveAvailability: (Boolean) -> Unit = {},
    onWindowSurfaceChanged: (MichiPetSurface) -> Unit = {},
    hostVisible: Boolean = true,
    interrumpirPorLlamada: Boolean = false,
    michiContextProvider: com.renea.arete_social.feature.tamagotchi.brain.MichiContextProvider? = null
) {
    val context = LocalContext.current.applicationContext
    val factory = remember(repository, ownerId, viewerId, detectorProximidad, repositorioEventos, repositorioLibreria, context, michiContextProvider) {
        PetViewModelFactory(repository, ownerId, ownerNombre, viewerId, detectorProximidad, repositorioEventos, repositorioLibreria, context, michiContextProvider)
    }
    val vm: PetViewModel = viewModel(key = "pet_$ownerId", factory = factory)
    val uiState by vm.uiState.collectAsState()
    // Observe the actual egg-to-baby transition before enabling the landscape habitat.
    // Identity keys prevent replay for a different pet or for a visit.
    val hatchPet = uiState.pet
    val hatchIdentity = listOf(hatchPet?.ownerId, hatchPet?.personajeId, hatchPet?.birthMillis, hatchPet?.petType)
    var observedStage by remember(hatchIdentity) { mutableStateOf(hatchPet?.stage?.ordinal) }
    var observedVisible by remember(hatchIdentity) { mutableStateOf(hostVisible) }
    var hatchFrame by remember(hatchIdentity) { mutableIntStateOf(-1) }
    val ownHealthyCat = uiState.isOwner && hatchPet?.let {
        it.petType == PetType.GATO && it.health > 0 && !it.isCorrupted
    } == true
    val currentStage = hatchPet?.stage?.ordinal
    val pendingHatch = MichiHatchMotion.shouldStart(observedStage, currentStage,
        observedVisible, hostVisible, ownHealthyCat)
    val showHatch = MichiHatchMotion.shouldShow(pendingHatch, hatchFrame, hostVisible,
        ownHealthyCat && hatchPet?.stage == PetStage.BEBE)
    LaunchedEffect(hatchIdentity, currentStage, hostVisible, ownHealthyCat) {
        val start = MichiHatchMotion.shouldStart(observedStage, currentStage,
            observedVisible, hostVisible, ownHealthyCat)
        if (start) hatchFrame = 0
        observedStage = currentStage
        observedVisible = hostVisible
        if (start) {
            try {
                for (frame in 0 until MichiHatchMotion.frameCount) {
                    hatchFrame = frame
                    delay(MichiHatchMotion.frameMillis)
                }
            } finally { hatchFrame = -1 }
        } else hatchFrame = -1
    }
    val eligible = !showHatch && uiState.isOwner && hatchPet?.let {
        it.petType == PetType.GATO && it.stage != PetStage.HUEVO
    } == true
    LaunchedEffect(eligible) { onImmersiveAvailability(eligible) }
    val snakeFactory = remember(repository, ownerId) {
        MiauSnakeSesionViewModelFactory(MichiPlayBridgeLocal(repository, ownerId))
    }
    val snakeVm: MiauSnakeSesionViewModel = viewModel(key = "snake_$ownerId", factory = snakeFactory)
    val ahorcadoFactory = remember(repository, ownerId) {
        AhorcadoSesionViewModelFactory(AhorcadoPlayBridgeLocal(repository, ownerId))
    }
    val ahorcadoVm: AhorcadoSesionViewModel = viewModel(key = "ahorcado_$ownerId", factory = ahorcadoFactory)
    var refrescando by remember { mutableStateOf(false) }

    if (showHatch) {
        SideEffect { onWindowSurfaceChanged(MichiPetSurface.SECONDARY) }
        BackHandler(enabled = hostVisible) { onAtras() }
        PetGameTheme {
            MichiHatchPresentation(hatchFrame.coerceAtLeast(0), modifier)
        }
        return
    }

    val contenido: @Composable () -> Unit = {
        PetGameTheme {
            PetScreenContent(
                ui = uiState,
                onAtras = onAtras,
                vm = vm,
                modifier = Modifier.fillMaxSize(),
                ownerId = ownerId,
                repositorioUsuarios = repositorioUsuarios,
                coordinadorSnake = snakeVm.coordinator,
                coordinadorAhorcado = ahorcadoVm.coordinator,
                onEstadoCambiado = onEstadoCambiado,
                inmersivo = inmersivo,
                onWindowSurfaceChanged = onWindowSurfaceChanged,
                hostVisible = hostVisible,
                interrumpirPorLlamada = interrumpirPorLlamada
            )
        }
    }
    if (inmersivo) {
        Box(modifier) { contenido() }
    } else {
        PullToRefreshBox(
            isRefreshing = refrescando,
            onRefresh = { refrescando = true; vm.recargar(); refrescando = false },
            modifier = modifier
        ) { contenido() }
    }
}

@Composable
private fun MichiHatchPresentation(frame: Int, modifier: Modifier = Modifier) {
    val sprite = ImageBitmap.imageResource(when (frame) {
        0 -> R.drawable.michi_huevo_hatch_00
        1 -> R.drawable.michi_huevo_hatch_01
        2 -> R.drawable.michi_huevo_hatch_02
        3 -> R.drawable.michi_huevo_hatch_03
        4 -> R.drawable.michi_huevo_hatch_04
        5 -> R.drawable.michi_huevo_hatch_05
        else -> R.drawable.michi_huevo_hatch_06
    })
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Canvas(Modifier.size(224.dp).semantics { contentDescription = "Apertura de la cápsula del Michi" }) {
            val side = size.minDimension.toInt().coerceAtLeast(1)
            drawImage(sprite, dstOffset = IntOffset(((size.width - side) / 2).toInt(),
                ((size.height - side) / 2).toInt()), dstSize = IntSize(side, side), filterQuality = FilterQuality.None)
        }
        Text("El Michi está naciendo", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun PetScreenContent(
    ui: PetUiState,
    onAtras: () -> Unit,
    vm: PetViewModel,
    modifier: Modifier,
    ownerId: String,
    repositorioUsuarios: RepositorioUsuarios?,
    coordinadorSnake: SnakeSessionCoordinator,
    coordinadorAhorcado: AhorcadoSessionCoordinator,
    onEstadoCambiado: ((String?, Long?) -> Unit)? = null,
    inmersivo: Boolean = false,
    onWindowSurfaceChanged: (MichiPetSurface) -> Unit = {},
    hostVisible: Boolean = true,
    interrumpirPorLlamada: Boolean = false
) {
    val scopeParche = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    val pet = ui.pet

    var tabActual by remember { mutableStateOf(PetTab.COMPANERO) }
    var vistaEspacio by remember { mutableStateOf<VistaEspacio?>(null) }

    var dialogoComida by remember { mutableStateOf(false) }
    var dialogoNombre by remember { mutableStateOf(false) }
    var dialogoEstadoParche by remember { mutableStateOf(false) }
    var chatMichiAbierto by remember { mutableStateOf(false) }
    var activeGame by remember { mutableStateOf<PetGame?>(null) }
    var snakeDesdeTunel by remember { mutableStateOf(false) }
    val snakeAbierto = activeGame == PetGame.SNAKE
    val ahorcadoAbierto = activeGame == PetGame.HANGMAN
    val gameOpen = activeGame != null
    val surface = when {
        gameOpen -> MichiPetSurface.GAME
        tabActual != PetTab.COMPANERO || vistaEspacio != null -> MichiPetSurface.SECONDARY
        else -> MichiPetSurface.COMPANION
    }
    SideEffect { onWindowSurfaceChanged(surface) }
    val portraitReady = MichiOrientationReady(MichiOrientationMode.GAME_PORTRAIT, enabled = gameOpen)
    val habitatReady = MichiOrientationReady(MichiOrientationMode.HABITAT_LANDSCAPE,
        enabled = inmersivo && hostVisible && !gameOpen && surface == MichiPetSurface.COMPANION)
    // Latch: una vez montado, el juego no se desmonta por cambios de configuración.
    var gameMounted by remember { mutableStateOf(false) }
    LaunchedEffect(gameOpen, portraitReady) {
        if (!gameOpen) gameMounted = false
        else if (portraitReady) gameMounted = true
    }

    fun abrirJuego(juego: PetGame, desdeTunel: Boolean = false) {
        if (activeGame != null) return
        snakeDesdeTunel = juego == PetGame.SNAKE && desdeTunel
        gameMounted = false
        activeGame = juego
        onWindowSurfaceChanged(MichiPetSurface.GAME)
    }
    fun cerrarJuego() {
        activeGame = null
        snakeDesdeTunel = false
        gameMounted = false
        onWindowSurfaceChanged(if (tabActual == PetTab.COMPANERO && vistaEspacio == null)
            MichiPetSurface.COMPANION else MichiPetSurface.SECONDARY)
    }
    LaunchedEffect(interrumpirPorLlamada, gameOpen, gameMounted) {
        // Si aún se espera el giro, no se ha iniciado ninguna sesión que cerrar.
        if (interrumpirPorLlamada && gameOpen && !gameMounted) cerrarJuego()
    }
    fun seleccionarTab(tab: PetTab) {
        tabActual = tab
        onWindowSurfaceChanged(if (activeGame != null) MichiPetSurface.GAME
            else if (tab == PetTab.COMPANERO) MichiPetSurface.COMPANION else MichiPetSurface.SECONDARY)
    }

    var estadoParche by remember { mutableStateOf(AjustesParche.estado(context) ?: "") }
    var parcheActivo by remember { mutableStateOf(AjustesParche.activado(context)) }
    var revisionParche by remember { mutableIntStateOf(0) }

    val mensajesMichi by vm.historialMensajes.collectAsState()
    val selectorAnalizar = remember(vm) {
        SelectorAnalizar(
            desinfectar = vm::clean,
            desfragmentar = { abrirJuego(PetGame.HANGMAN) }
        )
    }

    val repoCasa = remember(context) { RepositorioCasaLocal(context) }
    val casaActual = remember(ownerId, pet?.personajeId, vistaEspacio) {
        if (pet != null) repoCasa.obtenerCasa(ownerId, pet.personajeId) else null
    }

    // Subpantallas de Espacios (Casa, Visitas, Ambientes) en pantalla completa sin Dialog anidado
    val vistaActiva = vistaEspacio
    if (vistaActiva != null && pet != null) {
        BackHandler(enabled = hostVisible) { vistaEspacio = null }
        when (vistaActiva) {
            is VistaEspacio.Casa -> {
                val snapshot = casaActual ?: repoCasa.obtenerCasa(ownerId, pet.personajeId)
                CasaScreen(
                    pet = pet,
                    casaInicial = snapshot,
                    onGuardarCasa = { repoCasa.guardarCasa(it) },
                    onActualizarPet = { vm.actualizarPet(it) },
                    onRegresar = { vistaEspacio = null },
                    modifier = modifier
                )
            }
            is VistaEspacio.Visitas -> {
                val repoPersonajes = remember(context) { RepositorioPersonajesLocal(context) }
                val amigosMeshIds by com.renea.arete_social.feature.auth.GestorAmistades.amigosIds.collectAsState()
                var revisionVisitas by remember { mutableIntStateOf(0) }
                val relaciones = remember(revisionVisitas) { repoPersonajes.obtenerRelaciones() }
                val recuerdos = remember(revisionVisitas) { repoPersonajes.obtenerRecuerdos() }
                val amigosIds = remember(amigosMeshIds, relaciones) {
                    (amigosMeshIds.toList() + relaciones.map { it.otroOwnerId }).distinct()
                }
                val gestorVisitas = remember(context) {
                    (context as? com.renea.arete_social.AreteApp)?.contenedor?.gestorVisitasMesh
                }
                VisitasScreen(
                    amigosIds = amigosIds,
                    relaciones = relaciones,
                    recuerdos = recuerdos,
                    onSolicitarVisita = { amigoId ->
                        scopeParche.launch {
                            val res = gestorVisitas?.solicitarVisita(amigoId)
                            when (res) {
                                is com.renea.arete_social.feature.personajes.logic.ResultadoVisitaSolicitud.Concedida -> {
                                    gestorVisitas.completarVisita(
                                        resultado = res.resultado,
                                        accion = com.renea.arete_social.feature.personajes.model.escena.AccionObjeto.ADMIRAR
                                    )
                                    revisionVisitas++
                                    android.widget.Toast.makeText(
                                        context,
                                        "Visita completada en la casa de ${res.resultado.anfitrionNombre}",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                                is com.renea.arete_social.feature.personajes.logic.ResultadoVisitaSolicitud.RechazadaOInvisible -> {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Tu amigo no está disponible para visitas en este momento",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                                is com.renea.arete_social.feature.personajes.logic.ResultadoVisitaSolicitud.SinRespuesta -> {
                                    android.widget.Toast.makeText(
                                        context,
                                        "Sin respuesta por Bluetooth/Wi-Fi ahora mismo",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                                is com.renea.arete_social.feature.personajes.logic.ResultadoVisitaSolicitud.Error -> {
                                    android.widget.Toast.makeText(
                                        context,
                                        res.motivo,
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                                null -> Unit
                            }
                        }
                    },
                    onRegresar = { vistaEspacio = null },
                    modifier = modifier
                )
            }
            is VistaEspacio.Ambiente -> {
                val motor = remember(ownerId, pet.personajeId, vistaActiva.tipo) {
                    MotorAmbiente(
                        definicion = CatalogoAmbientes.obtener(vistaActiva.tipo),
                        instanciaId = "${vistaActiva.tipo.name.lowercase()}-local",
                        miPersonaje = PersonajeEnAmbiente(
                            ownerId = ownerId,
                            personajeId = pet.personajeId,
                            nombre = pet.name,
                            temperamento = pet.temperamento,
                            posicion = CoordenadaTile(0, 0)
                        )
                    )
                }
                AmbienteScreen(
                    motor = motor,
                    onVolver = { vistaEspacio = null },
                    onCambiarAmbiente = { nuevoTipo -> vistaEspacio = VistaEspacio.Ambiente(nuevoTipo) }
                )
            }
        }
        return
    }

    // Hojas modales y minijuego
    val radarReport = ui.radarReport
    if (radarReport != null) {
        PetReportDialog(radarReport, vm::dismissRadarReport)
    }
    if (chatMichiAbierto && pet != null) {
        DialogoChatMichi(
            nombreMascota = pet.name,
            mensajes = mensajesMichi,
            onCerrar = { chatMichiAbierto = false }
        )
    }
    if (dialogoComida && pet != null) {
        FoodSelectorDialog(
            chispasDisponibles = pet.chispas,
            onSelectFood = { dialogoComida = false; vm.feed(it) },
            onSelectSnake = { dialogoComida = false; abrirJuego(PetGame.SNAKE) },
            onDismiss = { dialogoComida = false }
        )
    }
    if (dialogoNombre && pet != null) {
        RenombrarMascotaDialog(
            nombreActual = pet.name,
            onGuardar = { nuevo -> vm.renombrar(nuevo) { guardado -> if (guardado) dialogoNombre = false } },
            onDismiss = { dialogoNombre = false }
        )
    }
    if (dialogoEstadoParche) {
        EstadoPublicoMichiSheet(
            estadoInicial = estadoParche,
            onGuardar = { nuevoTexto ->
                estadoParche = nuevoTexto
                AjustesParche.guardarEstado(context, nuevoTexto)
                val texto = AjustesParche.estado(context)
                val vence = AjustesParche.venceEstado(context).takeIf { texto != null }
                scopeParche.launch { runCatching { repositorioUsuarios?.actualizarEstadoMichi(ownerId, texto, vence) } }
                onEstadoCambiado?.invoke(texto, vence)
                revisionParche++
                dialogoEstadoParche = false
            },
            onBorrar = {
                estadoParche = ""
                AjustesParche.guardarEstado(context, "")
                scopeParche.launch { runCatching { repositorioUsuarios?.actualizarEstadoMichi(ownerId, null, null) } }
                onEstadoCambiado?.invoke(null, null)
                revisionParche++
                dialogoEstadoParche = false
            },
            onDismiss = { dialogoEstadoParche = false }
        )
    }
    if (pet != null) ModalidadAnalizarDialog(selector = selectorAnalizar, nombreMascota = pet.name)
    if (snakeAbierto && gameMounted && pet != null) {
        MiauSnakeEnMichi(
            coordinator = coordinadorSnake,
            nombreMascota = pet.name,
            iniciarDirecto = snakeDesdeTunel,
            interrumpirPorLlamada = interrumpirPorLlamada,
            onCerrar = { cierre ->
                cerrarJuego()
                if (cierre is CierreSnake.Recompensado) vm.celebrarJuegoExterno(cierre.texto(pet.name), PetActionType.FEED)
            }
        )
    }
    if (ahorcadoAbierto && gameMounted && pet != null) {
        AhorcadoEnMichi(
            coordinator = coordinadorAhorcado,
            nombreMascota = pet.name,
            interrumpirPorLlamada = interrumpirPorLlamada,
            onCerrar = { cierre ->
                cerrarJuego()
                if (cierre is CierreAhorcado.Recompensado) vm.celebrarJuegoExterno(cierre.texto(pet.name), PetActionType.CLEAN)
            }
        )
    }

    val mostrarCuidados = pet != null && ui.isOwner && !pet.isCorrupted && pet.stage != PetStage.HUEVO
    val estadoPublicoActual = remember(revisionParche) { AjustesParche.estado(context) }

    // El resto de las pantallas y las visitas conservan su interfaz original.
    BackHandler(enabled = hostVisible && inmersivo && !gameOpen) {
        if (tabActual != PetTab.COMPANERO) seleccionarTab(PetTab.COMPANERO) else onAtras()
    }
    // Retroceso durante la espera del giro: cancela antes de crear una sesión.
    BackHandler(enabled = hostVisible && gameOpen && !gameMounted) {
        cerrarJuego()
    }
    if (inmersivo && pet != null && pet.petType == com.renea.arete_social.feature.tamagotchi.model.PetType.GATO &&
        pet.stage != PetStage.HUEVO && ui.isOwner && tabActual == PetTab.COMPANERO) {
        MichiImmersiveScene(
            pet = pet, ui = ui, vm = vm, onExit = onAtras,
            onSpaces = { seleccionarTab(PetTab.ESPACIOS) },
            onProgress = { seleccionarTab(PetTab.PROGRESO) },
            onRename = { dialogoNombre = true },
            onPublicStatus = { dialogoEstadoParche = true },
            onMessages = { chatMichiAbierto = true },
            parcheActivo = parcheActivo,
            onParche = {
                parcheActivo = !parcheActivo
                AjustesParche.definirActivado(context, parcheActivo)
                scopeParche.launch { runCatching { repositorioUsuarios?.actualizarParcheMichi(ownerId, parcheActivo) } }
                revisionParche++
            },
            onSnake = { abrirJuego(PetGame.SNAKE) }, onHangman = { abrirJuego(PetGame.HANGMAN) },
            snakeOpen = snakeAbierto, hangmanOpen = ahorcadoAbierto,
            windowReady = habitatReady,
            externalOverlay = !hostVisible || radarReport != null || chatMichiAbierto || dialogoNombre || dialogoEstadoParche || dialogoComida,
            onTunnelEnter = { abrirJuego(PetGame.SNAKE, desdeTunel = true) },
            modifier = modifier
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        PetHeader(
            pet = pet,
            ui = ui,
            estadoPublico = estadoPublicoActual,
            onAtras = { if (inmersivo && tabActual != PetTab.COMPANERO) seleccionarTab(PetTab.COMPANERO) else onAtras() },
            onEditarNombre = { dialogoNombre = true },
            onEstado = { dialogoEstadoParche = true },
            onMensajes = { chatMichiAbierto = true },
            numMensajesMichi = mensajesMichi.size,
            parcheActivo = parcheActivo,
            onParche = {
                parcheActivo = !parcheActivo
                AjustesParche.definirActivado(context, parcheActivo)
                scopeParche.launch { runCatching { repositorioUsuarios?.actualizarParcheMichi(ownerId, parcheActivo) } }
                revisionParche++
            }
        )

        if (pet == null) {
            PetCargando()
        } else {
            // Navegación por pestañas para el dueño con mascota ya nacida
            if (ui.isOwner && pet.stage != PetStage.HUEVO) {
                PetSegmentedTabs(
                    opciones = PetTab.entries.map { it to it.titulo },
                    seleccionada = tabActual,
                    onSeleccionar = { seleccionarTab(it) },
                    modifier = Modifier.padding(horizontal = AreteDimens.space4, vertical = AreteDimens.space2)
                )
            }

            when (if (ui.isOwner && pet.stage != PetStage.HUEVO) tabActual else PetTab.COMPANERO) {
                PetTab.COMPANERO -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = AreteDimens.space4)
                            .padding(top = AreteDimens.space1, bottom = AreteDimens.space3),
                        verticalArrangement = Arrangement.spacedBy(AreteDimens.space3)
                    ) {
                        PetScene(
                            pet = pet,
                            mood = ui.mood,
                            mensaje = ui.alertMessage,
                            activeAnimation = ui.activeAnimation,
                            onAnimationEnd = vm::clearAnimation,
                            onCuddle = vm::cuddle,
                            habitatOwner = ui.isOwner,
                            onHabitatAction = { id ->
                                if (mostrarCuidados && ui.activeAnimation == null && !pet.isSleeping) {
                                    when (id) {
                                        "bed" -> if (pet.energy < PetBalance.NOT_SLEEPY_THRESHOLD) vm.toggleSleep()
                                        "scratch" -> if (pet.canPlay() && ui.cooldownJugarSecs == 0) vm.play()
                                        "terminal" -> if (pet.hygiene < 95 && ui.cooldownLimpiarSecs == 0) selectorAnalizar.abrir()
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            accionEstado = {
                                PetStatusButton(
                                    mood = ui.mood,
                                    corrupta = pet.isCorrupted,
                                    abierto = false,
                                    onClick = {
                                        if (ui.isOwner && pet.stage != PetStage.HUEVO) {
                                            seleccionarTab(PetTab.PROGRESO)
                                        }
                                    }
                                )
                            },
                            barraNivel = { BarraNivel(pet, ui) }
                        )

                        when {
                            !ui.isOwner -> {
                                TarjetaAvisoCompacta(
                                    texto = "Estás de visita. Puedes mirarla, pero solo ${ui.ownerNombre} puede cuidarla."
                                )
                            }
                            pet.isCorrupted -> {
                                TarjetaFueraDeLinea(onReiniciar = vm::reboot)
                            }
                            pet.stage == PetStage.HUEVO -> {
                                Text(
                                    text = "Los cuidados se activan cuando nazca.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = AreteDimens.space2)
                                )
                            }
                            mostrarCuidados -> {
                                DockCuidados(
                                    pet = pet,
                                    ui = ui,
                                    vm = vm,
                                    onComer = { dialogoComida = true },
                                    onAnalizar = selectorAnalizar::abrir
                                )
                                Text(
                                    text = if (parcheActivo) {
                                        "Parche activo · ${pet.name} comparte en red y sus necesidades bajan más rápido."
                                    } else {
                                        "Desliza en el escenario para caminar; toca a ${pet.name} para interactuar."
                                    },
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                PetTab.ESPACIOS -> {
                    MundoSocialContent(
                        objetosEnCasa = casaActual?.objetos?.size ?: 0,
                        onAbrirCasa = { vistaEspacio = VistaEspacio.Casa },
                        onAbrirVisitas = { vistaEspacio = VistaEspacio.Visitas },
                        onAbrirAmbiente = { tipo -> vistaEspacio = VistaEspacio.Ambiente(tipo) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }

                PetTab.PROGRESO -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = AreteDimens.space4, vertical = AreteDimens.space2),
                        verticalArrangement = Arrangement.spacedBy(AreteDimens.space3)
                    ) {
                        EstadoMascota(pet, ui, vm, abierto = true)
                        PetSuperPanel(pet)
                        Spacer(Modifier.height(AreteDimens.space2))
                    }
                }
            }
        }
    }
}

// ── Cabecera limpia ──────────────────────────────────────────────────────────

@Composable
private fun PetHeader(
    pet: PetEntity?,
    ui: PetUiState,
    estadoPublico: String?,
    onAtras: () -> Unit,
    onEditarNombre: () -> Unit,
    onEstado: () -> Unit,
    onMensajes: () -> Unit,
    numMensajesMichi: Int,
    parcheActivo: Boolean,
    onParche: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.surface)
            .border(AreteDimens.borderHairline, scheme.outline.copy(alpha = 0.2f))
            .padding(horizontal = AreteDimens.space4, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(scheme.primary.copy(alpha = 0.10f))
                .clickable(role = Role.Button, onClick = onAtras),
            contentAlignment = Alignment.Center
        ) {
            PetIcons.Back(Modifier.size(16.dp), scheme.primary)
        }

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(enabled = pet != null && ui.isOwner, onClick = onEditarNombre)
            ) {
                Text(
                    text = pet?.name ?: "Mascota",
                    color = scheme.onBackground,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (pet != null && ui.isOwner) {
                    Spacer(Modifier.width(6.dp))
                    PetIcons.Edit(Modifier.size(13.dp), scheme.onSurfaceVariant)
                }
            }

            if (pet != null) {
                val subtitulo = when {
                    !ui.isOwner -> "Mascota de ${ui.ownerNombre}"
                    !estadoPublico.isNullOrBlank() -> "“$estadoPublico”"
                    pet.stage == PetStage.HUEVO -> "Publicar estado en el mapa…"
                    else -> "Nivel ${pet.nivel} · Tocar para estado 24h"
                }
                Text(
                    text = subtitulo,
                    color = if (!estadoPublico.isNullOrBlank()) scheme.primary else scheme.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(enabled = ui.isOwner, onClick = onEstado)
                )
            }
        }

        if (pet != null && ui.isOwner) {
            Spacer(Modifier.width(8.dp))
            BotonNotasHeader(numMensajes = numMensajesMichi, onClick = onMensajes)
            Spacer(Modifier.width(8.dp))
            BotonParcheLimpio(activo = parcheActivo, onClick = onParche)
        }
    }
}

@Composable
private fun BotonNotasHeader(numMensajes: Int, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(scheme.background)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.35f), RoundedCornerShape(50))
            .semantics { contentDescription = "Notas de Michi ($numMensajes)" }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        PetIcons.Chat(Modifier.size(14.dp), scheme.onSurfaceVariant)
        if (numMensajes > 0) {
            Text(
                text = numMensajes.toString(),
                color = scheme.onSurface,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** Pill limpia de Parche: punto pulsante verde cuando está activo, borde sutil cuando está apagado. */
@Composable
private fun BotonParcheLimpio(activo: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val color = if (activo) SuccessGreen else scheme.onSurfaceVariant
    val pulso = if (activo) {
        val transicion = rememberInfiniteTransition(label = "parche")
        val alfa by transicion.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "parche-alfa"
        )
        alfa
    } else 0.6f

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (activo) SuccessGreen.copy(alpha = 0.14f) else scheme.background)
            .border(
                width = if (activo) 1.dp else 0.75.dp,
                color = if (activo) SuccessGreen.copy(alpha = 0.65f) else scheme.outline.copy(alpha = 0.35f),
                shape = RoundedCornerShape(50)
            )
            .semantics {
                contentDescription = "Parche"
                stateDescription = if (activo) "Activo" else "Inactivo"
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (activo) SuccessGreen.copy(alpha = pulso) else scheme.outline)
        )
        Text(
            text = "Parche",
            color = if (activo) color else scheme.onSurface,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.PetCargando() {
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

// ── Dock inferior de cuidados ────────────────────────────────────────────────

@Composable
private fun DockCuidados(
    pet: PetEntity,
    ui: PetUiState,
    vm: PetViewModel,
    onComer: () -> Unit,
    onAnalizar: () -> Unit
) {
    val dormida = pet.isSleeping
    val urgente = PetBalance.URGENT_THRESHOLD
    fun espera(s: Int) = if (s > 0) formatearEspera(s.toLong()) else null

    val scheme = MaterialTheme.colorScheme
    val dockShape = RoundedCornerShape(AreteDimens.radiusLarge)
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(dockShape)
            .background(scheme.surface)
            .border(1.dp, scheme.outlineVariant, dockShape)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        PetDockAction(
            label = "Comer",
            hint = espera(ui.cooldownAlimentarSecs)
                ?: if (pet.hunger >= PetBalance.FULL_THRESHOLD) "Llena"
                else if (pet.hunger <= urgente) "Hambre" else null,
            disponible = !dormida && ui.cooldownAlimentarSecs == 0 && pet.hunger < PetBalance.FULL_THRESHOLD,
            destacado = pet.hunger <= urgente,
            acentoBase = PetPalette.Hunger,
            onClick = onComer,
            modifier = Modifier.weight(1f)
        ) { PetIcons.Feed(Modifier.size(17.dp), it) }

        PetDockAction(
            label = "Jugar",
            hint = espera(ui.cooldownJugarSecs)
                ?: if (dormida) "Duerme" else if (!pet.canPlay()) "Cansada" else null,
            disponible = pet.canPlay() && ui.cooldownJugarSecs == 0,
            acentoBase = PetPalette.NeonCyan,
            onClick = vm::play,
            modifier = Modifier.weight(1f)
        ) { PetIcons.Play(Modifier.size(17.dp), it) }

        PetDockAction(
            label = "Analizar",
            hint = espera(ui.cooldownLimpiarSecs)
                ?: if (pet.hygiene >= 95) "Limpia" else if (pet.hygiene <= urgente) "Sucia" else null,
            disponible = !dormida && ui.cooldownLimpiarSecs == 0 && pet.hygiene < 95,
            destacado = pet.hygiene <= urgente,
            acentoBase = PetPalette.Hygiene,
            onClick = onAnalizar,
            modifier = Modifier.weight(1f)
        ) { PetIcons.Clean(Modifier.size(17.dp), it) }

        PetDockAction(
            label = if (dormida) "Despertar" else "Dormir",
            hint = if (!dormida && pet.energy <= urgente) "Sueño" else null,
            disponible = dormida || pet.energy < PetBalance.NOT_SLEEPY_THRESHOLD,
            destacado = !dormida && pet.energy <= urgente,
            acentoBase = PetPalette.Energy,
            onClick = vm::toggleSleep,
            modifier = Modifier.weight(1f)
        ) { if (dormida) PetIcons.Wake(Modifier.size(17.dp), it) else PetIcons.Sleep(Modifier.size(17.dp), it) }

        PetDockAction(
            label = "Curar",
            hint = when {
                !pet.isSick -> "Sana"
                pet.medicinas > 0 -> "${pet.medicinas} med."
                else -> "Sin med."
            },
            disponible = pet.isSick,
            destacado = pet.isSick,
            acentoBase = DangerRed,
            onClick = vm::heal,
            modifier = Modifier.weight(1f)
        ) { PetIcons.Heal(Modifier.size(17.dp), it) }
    }
}

@Composable
private fun TarjetaFueraDeLinea(onReiniciar: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(RADIO_TARJETA)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(scheme.surface)
            .border(1.dp, DangerRed.copy(alpha = 0.55f), forma)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Tu mascota quedó fuera de línea",
            color = scheme.onSurface,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Su salud llegó a cero. Reiníciala para traerla de vuelta.",
            color = scheme.onSurfaceVariant,
            fontSize = 13.sp
        )
        RadarButton(
            texto = "Reiniciar mascota",
            onClick = onReiniciar,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun TarjetaAvisoCompacta(texto: String) {
    val scheme = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(14.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(forma)
            .background(scheme.surface)
            .border(0.75.dp, scheme.outline.copy(alpha = 0.35f), forma)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(texto, color = scheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

// ── Nivel y estado ───────────────────────────────────────────────────────────

@Composable
private fun BarraNivel(pet: PetEntity, ui: PetUiState) {
    val scheme = MaterialTheme.colorScheme
    val huevo = pet.stage == PetStage.HUEVO
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (huevo) "Huevo" else "Nivel ${pet.nivel} · ${pet.stage.displayName}",
                color = scheme.onSurface,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (!huevo) {
                if (pet.modoTurbo) {
                    PetPill("Turbo", PetPalette.NeonGold) {
                        PetIcons.Train(Modifier.size(11.dp), PetPalette.NeonGold)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = "${pet.experiencia} / ${xpParaSubir(pet.nivel)} XP",
                    color = scheme.onSurfaceVariant,
                    fontSize = 10.5.sp
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        if (huevo) {
            val total = PetStage.BEBE.minAgeMillis / 1000f
            val faltan = ui.segundosParaCrecer ?: 0L
            PetThinBar(1f - (faltan / total), PetPalette.Energy)
        } else {
            PetThinBar(pet.experiencia / xpParaSubir(pet.nivel).toFloat(), scheme.primary)
        }
    }
}

@Composable
private fun EstadoMascota(pet: PetEntity, ui: PetUiState, vm: PetViewModel, abierto: Boolean) {
    val mood = ui.mood
    val corrupta = pet.isCorrupted
    val (titulo, texto) = when {
        corrupta -> "Fuera de línea" to
            (if (ui.isOwner) "Quedó fuera de línea. Reiníciala para que vuelva."
            else "Quedó fuera de línea. Su dueño debe reiniciarla.")
        pet.stage == PetStage.HUEVO -> "Incubando" to
            "Está por nacer. Cuando nazca podrás cuidarla."
        pet.isSick -> "Enferma" to when {
            !ui.isOwner -> "Está enferma y necesita una medicina."
            pet.medicinas > 0 -> "Está enferma. Tienes ${pet.medicinas} medicina(s) guardada(s)."
            else -> "Está enferma y no tienes medicina. Pídele una a un amigo desde el mapa."
        }
        pet.isSleeping -> "Durmiendo" to
            "Descansa y recupera energía. Déjala dormir toda la noche (7-8 h): despierta sola, de buen humor y con XP doble."
        else -> mood.label to when (mood) {
            PetMood.HAMBRIENTO -> "Tiene hambre. Dale de comer."
            PetMood.SUCIO -> "Está sucia. Un baño le vendría bien."
            PetMood.CANSADO -> "Está cansada. Déjala dormir un rato."
            PetMood.TRISTE -> "Está triste. Juega con ella o desliza sobre la mascota para darle mimos."
            PetMood.FELIZ -> "Está feliz y con ganas de jugar. Desliza sobre la mascota para mimarla."
            else -> "Está tranquila y se encuentra bien."
        }
    }
    val accion = when {
        !ui.isOwner -> null
        corrupta -> "Reiniciar"
        else -> null
    }
    val rasgos = if (ui.isOwner && pet.stage != PetStage.HUEVO) {
        pet.rasgos().map { it.nombre to it.descripcion }
    } else emptyList()
    val sinRasgos = ui.isOwner && pet.stage != PetStage.HUEVO && rasgos.isEmpty()

    val conVisitas = if (ui.isOwner && pet.stage != PetStage.HUEVO && !corrupta) {
        "$texto\n\n${pet.resumenAtencionHoy()}"
    } else texto

    PetEstadoPanel(
        visible = abierto,
        titulo = titulo,
        texto = if (sinRasgos) "$conVisitas\n\nTodavía no tiene rasgos. Se desbloquean solos si la cuidas cada día." else conVisitas,
        mood = mood,
        corrupta = corrupta,
        rasgos = rasgos,
        accion = accion,
        onAccion = vm::reboot
    )
}
