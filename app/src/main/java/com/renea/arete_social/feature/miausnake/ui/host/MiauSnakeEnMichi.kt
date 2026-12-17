package com.renea.arete_social.feature.miausnake.ui.host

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.renea.arete_social.AreteApp
import com.renea.arete_social.BuildConfig
import com.renea.arete_social.domain.model.FeatureFlags
import com.renea.arete_social.feature.miausnake.core.Level
import com.renea.arete_social.feature.miausnake.core.resimulate
import com.renea.arete_social.feature.miausnake.core.verify
import com.renea.arete_social.feature.miausnake.data.SharedPrefsSnakeStore
import com.renea.arete_social.feature.miausnake.data.SharedPrefsSocialStore
import com.renea.arete_social.feature.miausnake.data.SnakePrefs
import com.renea.arete_social.feature.miausnake.integration.CierreSnake
import com.renea.arete_social.feature.miausnake.integration.ResultadoSnake
import com.renea.arete_social.feature.miausnake.integration.SnakeSesionUi
import com.renea.arete_social.feature.miausnake.integration.SnakeSessionCoordinator
import com.renea.arete_social.feature.miausnake.integration.texto
import com.renea.arete_social.feature.miausnake.levels.AssetLevels
import com.renea.arete_social.feature.miausnake.levels.GameMode
import com.renea.arete_social.feature.miausnake.levels.LevelCatalog
import com.renea.arete_social.feature.miausnake.levels.LevelSpec
import com.renea.arete_social.feature.miausnake.levels.Medal
import com.renea.arete_social.feature.miausnake.levels.ProgressBook
import com.renea.arete_social.feature.miausnake.levels.RecordUpdate
import com.renea.arete_social.feature.miausnake.levels.formatTime
import com.renea.arete_social.feature.miausnake.levels.summary
import com.renea.arete_social.feature.miausnake.match.MatchCoordinator
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.feature.miausnake.social.LevelResolver
import com.renea.arete_social.feature.miausnake.ui.challenge.ChallengeHub
import com.renea.arete_social.feature.miausnake.ui.maps.LevelThumbnail
import com.renea.arete_social.feature.miausnake.ui.maps.MapSelector
import com.renea.arete_social.feature.miausnake.ui.maps.detail
import com.renea.arete_social.feature.miausnake.ui.match.MatchHub
import com.renea.arete_social.feature.miausnake.ui.play.ControlMode
import com.renea.arete_social.feature.miausnake.ui.play.MenuChoice
import com.renea.arete_social.feature.miausnake.ui.play.MenuSection
import com.renea.arete_social.feature.miausnake.ui.play.MenuToggle
import com.renea.arete_social.feature.miausnake.ui.play.MiauSnakeCompetitiveScreen
import com.renea.arete_social.feature.miausnake.ui.play.MiauSnakePlayScreen
import com.renea.arete_social.feature.miausnake.ui.play.PlaySettings
import com.renea.arete_social.feature.miausnake.ui.play.SnakeBadge
import com.renea.arete_social.feature.miausnake.ui.play.SnakeButton
import com.renea.arete_social.feature.miausnake.ui.play.SnakeCard
import com.renea.arete_social.feature.miausnake.ui.play.SnakeIconButton
import com.renea.arete_social.feature.miausnake.ui.play.SnakeIcons
import com.renea.arete_social.feature.miausnake.ui.play.SnakeProgressBar
import com.renea.arete_social.feature.miausnake.ui.play.SnakeText
import com.renea.arete_social.feature.miausnake.ui.spike.CellSizeSpike
import com.renea.arete_social.feature.miausnake.ui.theme.GamePalette
import com.renea.arete_social.feature.miausnake.ui.theme.PixelArtTheme
import com.renea.arete_social.feature.miausnake.ui.theme.ProgrammaticTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Miau Snake dentro de Michi: pantalla completa abierta desde COMER → «Miau Snake».
 *
 *  - Menú previo con 4 pestañas claras: Jugar (modos + nivel activo), Mapas (20 niveles por packs),
 *    Retos (duelo cercano BT/Wi‑Fi y retos asíncronos/QR) y Ajustes (controles, ritmo, accesibilidad).
 *  - «Jugar con Michi»: abre una sesión (si Michi puede jugar) y al terminar la partida el puente
 *    aplica como mucho una recompensa.
 *  - «Práctica»: sin recompensa; no toca a Michi.
 *  - «Partida cercana» (Fase 6, tras el flag MIAUSNAKE_CERCANIA): duelo con un teléfono cercano.
 *  - «Retos» (Fase 5): retos por código/QR/archivo y reto del día.
 */
@Composable
fun MiauSnakeEnMichi(
    coordinator: SnakeSessionCoordinator,
    nombreMascota: String,
    iniciarDirecto: Boolean = false,
    interrumpirPorLlamada: Boolean = false,
    invitacionInicial: PaqueteMesh? = null,
    onCerrar: (CierreSnake?) -> Unit
) {
    val estado by coordinator.estado.collectAsState()
    val contexto = LocalContext.current
    val usuarioScope = remember {
        runCatching { (contexto.applicationContext as? AreteApp)?.contenedor?.usuarioIdActual() }.getOrNull()
    }
    val store = remember(usuarioScope) { SharedPrefsSnakeStore(contexto, usuarioScope) }
    val socialStore = remember(usuarioScope) { SharedPrefsSocialStore(contexto, usuarioScope) }
    val prefsIniciales = remember { store.loadPrefs() }
    val catalogo: Result<LevelCatalog> = remember { runCatching { AssetLevels.load(contexto) } }

    var ajustes by remember { mutableStateOf(prefsIniciales.settings) }
    var modo by remember { mutableStateOf(prefsIniciales.mode) }
    var mapaId by remember { mutableStateOf(prefsIniciales.lastMapId) }
    var libro by remember { mutableStateOf(store.loadProgress()) }
    var ultima by remember { mutableStateOf<RecordUpdate?>(null) }
    var conMichi by remember { mutableStateOf(true) }
    var enRetos by remember { mutableStateOf(false) }
    var enCercania by remember(invitacionInicial) { mutableStateOf(invitacionInicial != null) }
    var tabActual by remember { mutableStateOf(SnakeNavTab.JUGAR) }
    var avanzarAlTerminar by remember { mutableStateOf(false) }
    var enTransicionNivel by remember { mutableStateOf(false) }
    var bannerTransicion by remember { mutableStateOf<String?>(null) }
    var ultimoCierreRecompensado by remember { mutableStateOf<CierreSnake.Recompensado?>(null) }

    val resolver = remember(catalogo) {
        LevelResolver { mapNo, modeChar ->
            val cat = catalogo.getOrNull() ?: return@LevelResolver null
            val spec = cat.byId("maze_%02d".format(java.util.Locale.ROOT, mapNo)) ?: return@LevelResolver null
            val gm = GameMode.fromCode(modeChar) ?: return@LevelResolver null
            runCatching { spec.toLevel(gm, false) }.getOrNull()
        }
    }

    val cercaniaScopeJob = remember(resolver, invitacionInicial) { SupervisorJob() }
    val cercania = remember(resolver, invitacionInicial) {
        val c = (contexto.applicationContext as? AreteApp)?.contenedor
        if (!FeatureFlags.MIAUSNAKE_CERCANIA || c == null) {
            null
        } else {
            val yo: () -> String? = { runCatching { c.usuarioIdActual() }.getOrNull() }
            Triple(
                MatchCoordinator(
                    transport = com.renea.arete_social.feature.miausnake.integration.mesh.AreteMatchTransport(
                        router = c.messageRouter,
                        miIdProveedor = yo,
                        forceBleConnect = { peerId -> c.gattMensajeria?.forzarConexionConPeer(peerId) },
                        refreshWifi = { runCatching { c.wifiLanMesh.start() } },
                        onRealtimeModeChanged = { peerId, enabled ->
                            c.gestorPerfilMediaBle.configurarModoTiempoReal(enabled)
                            c.gattMensajeria?.configurarModoTiempoReal(peerId, enabled)
                        },
                        invitacionInicial = invitacionInicial
                    ),
                    meProvider = yo,
                    nameProvider = { nombreMascota },
                    resolver = resolver,
                    store = socialStore,
                    scope = CoroutineScope(cercaniaScopeJob + Dispatchers.Default)
                ),
                com.renea.arete_social.feature.miausnake.integration.mesh.AreteNearby(
                    bleDevices = c.flujoBleDispositivos,
                    wifiDevices = c.flujoWifiDispositivos,
                    friendsIds = com.renea.arete_social.feature.auth.GestorAmistades.amigosIds,
                    nameResolver = { id -> c.nombreConocidoDe(id) },
                    miIdProveedor = yo,
                    router = c.messageRouter
                ),
                { runCatching { c.iniciarMesh() } }
            )
        }
    }
    DisposableEffect(cercaniaScopeJob) {
        onDispose {
            cercania?.first?.stop()
            CoroutineScope(Dispatchers.Default).launch {
                delay(450L)
                cercaniaScopeJob.cancel()
            }
        }
    }

    val palette = if (ajustes.highContrast) GamePalette.HighContrast else GamePalette.Olive
    val tema = remember(contexto, ajustes.highContrast) {
        if (ajustes.highContrast) ProgrammaticTheme(palette) else PixelArtTheme(contexto, palette)
    }
    val cat = catalogo.getOrNull()
    val specSel: LevelSpec? = cat?.let { it.byId(mapaId) ?: it.levels.firstOrNull() }
    val prevSpec: LevelSpec? = cat?.previousBefore(specSel?.id)
    val nextSpec: LevelSpec? = cat?.nextAfter(specSel?.id)
    val totalMapas = cat?.levels?.size ?: 20
    val nivel: Result<Level> = remember(specSel, modo, ajustes.relaxed) {
        if (specSel == null) {
            Result.failure(catalogo.exceptionOrNull() ?: IllegalStateException("No hay mapas disponibles"))
        } else {
            runCatching { specSel.toLevel(modo, ajustes.relaxed) }
        }
    }

    LaunchedEffect(ajustes, modo, specSel?.id) {
        store.savePrefs(SnakePrefs(ajustes, modo, specSel?.id))
    }

    LaunchedEffect(Unit) {
        coordinator.volver()
        if (iniciarDirecto) {
            nivel.fold(
                onSuccess = { coordinator.jugarConMichi() },
                onFailure = { coordinator.errorDeCarga(it) }
            )
        }
    }

    fun irANivel(destino: LevelSpec, desdeVictoria: Boolean, cambioPrevio: RecordUpdate?, cierrePrevio: CierreSnake?) {
        val anterior = specSel
        mapaId = destino.id
        ultima = null
        bannerTransicion = if (desdeVictoria && anterior != null) {
            buildString {
                append("✓ N.${anterior.number.toString().padStart(2, '0')} superado")
                cambioPrevio?.newMedal?.takeIf { it != Medal.NONE }?.let { append(" · ${it.label}") }
                if (cierrePrevio is CierreSnake.Recompensado && cierrePrevio.xpExtra > 0) {
                    append(" · +${cierrePrevio.xpExtra} XP")
                }
                append(" → N.${destino.number.toString().padStart(2, '0')}")
            }
        } else {
            "Nivel ${destino.number.toString().padStart(2, '0')}: ${destino.name}"
        }
        enTransicionNivel = true
        coordinator.avanzarNivel(preferirMichi = conMichi)
    }

    LaunchedEffect(estado, avanzarAlTerminar) {
        when (val e = estado) {
            is SnakeSesionUi.Terminada -> {
                if (e.cierre is CierreSnake.Recompensado) {
                    ultimoCierreRecompensado = e.cierre
                }
                if (avanzarAlTerminar) {
                    avanzarAlTerminar = false
                    if (e.cierre !is CierreSnake.Error) {
                        val siguiente = cat?.nextAfter(specSel?.id)
                        if (siguiente != null) {
                            irANivel(siguiente, desdeVictoria = true, cambioPrevio = ultima, cierrePrevio = e.cierre)
                        }
                    }
                }
            }
            is SnakeSesionUi.Jugando -> {
                enTransicionNivel = false
                if (conMichi && e.sesionId == null && bannerTransicion != null && "Modo libre" !in bannerTransicion.orEmpty()) {
                    bannerTransicion = "$bannerTransicion · Modo libre (Michi descansa)"
                }
            }
            SnakeSesionUi.Inactiva, is SnakeSesionUi.NoDisponible, is SnakeSesionUi.ErrorCarga -> {
                enTransicionNivel = false
                avanzarAlTerminar = false
            }
            SnakeSesionUi.Abriendo, is SnakeSesionUi.Cerrando -> Unit
        }
    }

    fun volverAlMenu(irAMapas: Boolean = false) {
        avanzarAlTerminar = false
        enTransicionNivel = false
        bannerTransicion = null
        if (irAMapas) tabActual = SnakeNavTab.MAPAS
        coordinator.volver()
    }

    fun salir() {
        avanzarAlTerminar = false
        enTransicionNivel = false
        val cierre = (coordinator.estado.value as? SnakeSesionUi.Terminada)?.cierre ?: ultimoCierreRecompensado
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
            if (tabActual != SnakeNavTab.JUGAR) {
                tabActual = SnakeNavTab.JUGAR
            } else {
                salir()
            }
        }
        val vista = LocalView.current
        DisposableEffect(vista) {
            vista.keepScreenOn = true
            onDispose { vista.keepScreenOn = false }
        }

        com.renea.arete_social.gui.tamagotchi.MichiPortraitGameFrame(palette.background) {
            val jugando = estado is SnakeSesionUi.Jugando ||
                estado is SnakeSesionUi.Cerrando ||
                estado is SnakeSesionUi.Terminada ||
                (enTransicionNivel && estado is SnakeSesionUi.Abriendo)
            val level = nivel.getOrNull()
            if (jugando && level != null && specSel != null) {
                if (estado is SnakeSesionUi.Abriendo && enTransicionNivel) {
                    BackHandler(enabled = true) { volverAlMenu() }
                    Box(Modifier.fillMaxSize().background(palette.background), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SnakeBadge("NIVEL ${specSel.number.toString().padStart(2, '0')}", palette, highlight = true)
                            SnakeText(specSel.name, palette, size = 22, bold = true)
                            SnakeText("Preparando siguiente nivel…", palette, size = 13, dim = true)
                        }
                    }
                } else {
                    val estadoActual = estado
                    val numPartida = when (estadoActual) {
                        is SnakeSesionUi.Jugando -> estadoActual.partida
                        is SnakeSesionUi.Cerrando -> estadoActual.partida
                        is SnakeSesionUi.Terminada -> estadoActual.partida
                        else -> 0
                    }
                    val sesionConMichi = (estadoActual as? SnakeSesionUi.Jugando)?.sesionId != null ||
                        estadoActual is SnakeSesionUi.Cerrando ||
                        (estadoActual is SnakeSesionUi.Terminada && estadoActual.cierre != null)
                    val etiquetaModo = when {
                        !conMichi -> "PRÁCTICA"
                        !sesionConMichi && estadoActual is SnakeSesionUi.Jugando -> "MODO LIBRE"
                        modo == GameMode.META -> "META"
                        modo == GameMode.COMPETITIVE -> "COMPETITIVO"
                        else -> "INFINITO"
                    }
                    val tituloNivel = "${specSel.number.toString().padStart(2, '0')}/$totalMapas · ${specSel.name}"
                    androidx.compose.runtime.key(numPartida, specSel.id, modo) {
                        if (modo == GameMode.COMPETITIVE) {
                            MiauSnakeCompetitiveScreen(
                                level = level,
                                settings = ajustes,
                                onResult = { r ->
                                    if (!ajustes.relaxed && com.renea.arete_social.feature.miausnake.core.CompetitiveEngine.verify(
                                            level, r.seed, r.snakeCollision, r.playerInputs, r.score, r.bites, r.won
                                        )
                                    ) {
                                        val (nuevo, cambio) = libro.record(specSel, GameMode.COMPETITIVE, r.score, r.won, r.elapsedMs)
                                        libro = nuevo
                                        store.saveProgress(nuevo)
                                        ultima = cambio
                                    }
                                    if (r.won && ajustes.autoNextLevel && nextSpec != null) {
                                        avanzarAlTerminar = true
                                    }
                                    coordinator.partidaTerminada(
                                        ResultadoSnake.Competitiva(
                                            level = level,
                                            seed = r.seed,
                                            snakeCollision = r.snakeCollision,
                                            playerInputs = r.playerInputs,
                                            score = r.score,
                                            bites = r.bites,
                                            won = r.won
                                        )
                                    )
                                },
                                onRestart = {
                                    ultima = null
                                    bannerTransicion = null
                                    avanzarAlTerminar = false
                                    coordinator.reiniciar(conMichi)
                                },
                                resultFooter = {
                                    PieDeResultado(
                                        estado, nombreMascota, palette, coordinator,
                                        resumen = ultima?.summary(GameMode.COMPETITIVE, specSel.parMs),
                                        relajado = ajustes.relaxed
                                    )
                                },
                                onExit = { volverAlMenu(irAMapas = false) },
                                theme = tema,
                                levelTitle = tituloNivel,
                                prevLevelTitle = prevSpec?.let { "${it.number.toString().padStart(2, '0')}. ${it.name}" },
                                nextLevelTitle = nextSpec?.let { "${it.number.toString().padStart(2, '0')}. ${it.name}" },
                                onPrevLevel = prevSpec?.let { prev ->
                                    {
                                        avanzarAlTerminar = false
                                        irANivel(prev, desdeVictoria = false, cambioPrevio = null, cierrePrevio = null)
                                    }
                                },
                                onNextLevel = nextSpec?.let { next ->
                                    {
                                        avanzarAlTerminar = false
                                        val wonNow = (estado as? SnakeSesionUi.Terminada) != null && ultima?.won == true
                                        irANivel(
                                            next,
                                            desdeVictoria = wonNow,
                                            cambioPrevio = if (wonNow) ultima else null,
                                            cierrePrevio = (estado as? SnakeSesionUi.Terminada)?.cierre
                                        )
                                    }
                                },
                                onOpenMaps = { volverAlMenu(irAMapas = true) },
                                autoAdvanceOnWin = ajustes.autoNextLevel,
                                holdAutoAdvance = (estado as? SnakeSesionUi.Terminada)?.cierre is CierreSnake.Error
                            )
                        } else {
                            MiauSnakePlayScreen(
                                level = level,
                                settings = ajustes,
                                bestScore = libro.get(specSel, modo)?.bestScore ?: 0,
                                onResult = { r ->
                                    val fin = if (!ajustes.relaxed && verify(r.replay, level, r.score)) {
                                        resimulate(r.replay, level)
                                    } else {
                                        null
                                    }
                                    if (fin != null) {
                                        val (nuevo, cambio) = libro.record(specSel, modo, r.score, r.won, fin.elapsedMs)
                                        libro = nuevo
                                        store.saveProgress(nuevo)
                                        ultima = cambio
                                    }
                                    if (r.won && ajustes.autoNextLevel && nextSpec != null) {
                                        avanzarAlTerminar = true
                                    }
                                    coordinator.partidaTerminada(
                                        ResultadoSnake.Terminada(level, r.replay, r.score, r.bites, r.won)
                                    )
                                },
                                onRestart = {
                                    ultima = null
                                    bannerTransicion = null
                                    avanzarAlTerminar = false
                                    coordinator.reiniciar(conMichi)
                                },
                                resultFooter = {
                                    PieDeResultado(
                                        estado, nombreMascota, palette, coordinator,
                                        resumen = ultima?.summary(modo, specSel.parMs),
                                        relajado = ajustes.relaxed
                                    )
                                },
                                onExit = { volverAlMenu(irAMapas = false) },
                                theme = tema,
                                levelTitle = tituloNivel,
                                modeLabel = etiquetaModo,
                                parMs = if (modo == GameMode.META) specSel.parMs else null,
                                prevLevelTitle = prevSpec?.let { "${it.number.toString().padStart(2, '0')}. ${it.name}" },
                                nextLevelTitle = nextSpec?.let { "${it.number.toString().padStart(2, '0')}. ${it.name}" },
                                onPrevLevel = prevSpec?.let { prev ->
                                    {
                                        avanzarAlTerminar = false
                                        irANivel(prev, desdeVictoria = false, cambioPrevio = null, cierrePrevio = null)
                                    }
                                },
                                onNextLevel = nextSpec?.let { next ->
                                    {
                                        avanzarAlTerminar = false
                                        val wonNow = (estado as? SnakeSesionUi.Terminada) != null && ultima?.won == true
                                        irANivel(
                                            next,
                                            desdeVictoria = wonNow,
                                            cambioPrevio = if (wonNow) ultima else null,
                                            cierrePrevio = (estado as? SnakeSesionUi.Terminada)?.cierre
                                        )
                                    }
                                },
                                onOpenMaps = { volverAlMenu(irAMapas = true) },
                                autoAdvanceOnWin = ajustes.autoNextLevel,
                                holdAutoAdvance = (estado as? SnakeSesionUi.Terminada)?.cierre is CierreSnake.Error,
                                transitionBanner = bannerTransicion
                            )
                        }
                    }
                }
            } else if (enCercania && cercania != null) {
                val nearbyPeers = remember(cercania) { cercania.second.peers() }
                MatchHub(
                    palette = palette,
                    theme = tema,
                    settings = ajustes,
                    coordinator = cercania.first,
                    nearby = nearbyPeers,
                    offlineFriends = { visibles -> cercania.second.offlineFriends(visibles) },
                    resolver = resolver,
                    selectedMapNo = specSel?.id?.substringAfterLast('_')?.toIntOrNull() ?: 1,
                    totalMaps = totalMapas,
                    initialCollision = ajustes.competitiveCollision,
                    onRefreshNetwork = { cercania.third() },
                    soloInvitacion = invitacionInicial != null,
                    onClose = { if (invitacionInicial != null) onCerrar(null) else enCercania = false }
                )
            } else if (enRetos) {
                ChallengeHub(
                    palette = palette, theme = tema, settings = ajustes, resolver = resolver, store = socialStore,
                    playerName = nombreMascota,
                    selectedMapNo = specSel?.id?.substringAfterLast('_')?.toIntOrNull() ?: 1,
                    selectedMode = if (modo == GameMode.COMPETITIVE) 'M' else modo.code,
                    onClose = { enRetos = false }
                )
            } else {
                MenuSnake(
                    estado = estado,
                    nombre = nombreMascota,
                    palette = palette,
                    catalogo = catalogo,
                    libro = libro,
                    modo = modo, onModo = { modo = it },
                    specSel = specSel, onMapa = { mapaId = it.id },
                    prevSpec = prevSpec,
                    nextSpec = nextSpec,
                    tabActual = tabActual,
                    onTabSelect = { tabActual = it },
                    ajustes = ajustes, onAjustes = { ajustes = it },
                    onJugarConMichi = {
                        conMichi = true
                        ultima = null
                        bannerTransicion = null
                        avanzarAlTerminar = false
                        nivel.fold(
                            onSuccess = { coordinator.jugarConMichi() },
                            onFailure = { coordinator.errorDeCarga(it) }
                        )
                    },
                    onPractica = {
                        conMichi = false
                        ultima = null
                        bannerTransicion = null
                        avanzarAlTerminar = false
                        nivel.fold(
                            onSuccess = { coordinator.jugarPractica() },
                            onFailure = { coordinator.errorDeCarga(it) }
                        )
                    },
                    onRetos = { enRetos = true },
                    onCercania = if (cercania != null) ({ enCercania = true }) else null,
                    onVolver = { salir() }
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.PieDeResultado(
    estado: SnakeSesionUi,
    nombre: String,
    palette: GamePalette,
    coordinator: SnakeSessionCoordinator,
    resumen: String?,
    relajado: Boolean
) {
    if (resumen != null) {
        SnakeText(resumen, palette, size = 13, bold = true)
        Spacer(Modifier.height(6.dp))
    } else if (relajado && estado is SnakeSesionUi.Terminada) {
        SnakeText("Ritmo relajado: no cuenta para récords ni medallas.", palette, size = 12, dim = true)
        Spacer(Modifier.height(6.dp))
    }
    when (estado) {
        is SnakeSesionUi.Cerrando -> SnakeText("Guardando el resultado…", palette, size = 12, dim = true)
        is SnakeSesionUi.Terminada -> {
            val cierre = estado.cierre
            if (cierre == null) {
                SnakeText("Partida de práctica: sin recompensa para $nombre.", palette, size = 12, dim = true)
            } else {
                SnakeText(cierre.texto(nombre), palette, size = 13, bold = cierre.recompensado)
                if (cierre is CierreSnake.Error) {
                    Spacer(Modifier.height(8.dp))
                    SnakeButton("Reintentar", { coordinator.reintentarCierre() }, palette)
                }
            }
        }
        else -> Unit
    }
}

private enum class SnakeNavTab(val label: String) {
    JUGAR("Jugar"),
    MAPAS("Mapas"),
    CERCANO("Cercano"),
    AJUSTES("Ajustes")
}

@Composable
private fun MenuSnake(
    estado: SnakeSesionUi,
    nombre: String,
    palette: GamePalette,
    catalogo: Result<LevelCatalog>,
    libro: ProgressBook,
    modo: GameMode, onModo: (GameMode) -> Unit,
    specSel: LevelSpec?, onMapa: (LevelSpec) -> Unit,
    prevSpec: LevelSpec?,
    nextSpec: LevelSpec?,
    tabActual: SnakeNavTab,
    onTabSelect: (SnakeNavTab) -> Unit,
    ajustes: PlaySettings, onAjustes: (PlaySettings) -> Unit,
    onJugarConMichi: () -> Unit,
    onPractica: () -> Unit,
    onRetos: () -> Unit,
    onCercania: (() -> Unit)?,
    onVolver: () -> Unit
) {
    val abriendo = estado is SnakeSesionUi.Abriendo
    val cat = catalogo.getOrNull()
    val totalMapas = cat?.levels?.size ?: 20
    val modoMedalla = if (modo == GameMode.COMPETITIVE) GameMode.COMPETITIVE else GameMode.META
    val totalOros = cat?.levels?.count { libro.medal(it, modoMedalla) == Medal.GOLD } ?: 0
    val totalCompletados = cat?.levels?.count { libro.medal(it, modoMedalla) != Medal.NONE } ?: 0
    val nextPending = cat?.nextPending(libro, modo)

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .background(palette.background)
    ) {
        SnakeTopBar(
            nombre = nombre,
            palette = palette,
            oros = totalOros,
            completados = totalCompletados,
            total = totalMapas,
            onVolver = onVolver
        )

        when (estado) {
            is SnakeSesionUi.NoDisponible -> Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Aviso(
                    estado.motivo.texto(nombre) + " Puedes jugar en modo práctica sin recompensa.",
                    palette
                )
            }
            is SnakeSesionUi.ErrorCarga -> Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                Aviso(
                    "No se pudo abrir Miau Snake. Inténtalo de nuevo o vuelve a $nombre." +
                        (estado.causa.message?.takeIf { it.isNotBlank() }?.let { "\n($it)" } ?: ""),
                    palette
                )
            }
            is SnakeSesionUi.Abriendo -> Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                SnakeText("Preparando la partida…", palette, size = 13, dim = true)
            }
            else -> Unit
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (tabActual) {
                SnakeNavTab.JUGAR -> TabJugar(
                    nombre = nombre,
                    palette = palette,
                    modo = modo,
                    onModo = onModo,
                    competitiveCollision = ajustes.competitiveCollision,
                    onCompetitiveCollision = { onAjustes(ajustes.copy(competitiveCollision = it)) },
                    relaxed = ajustes.relaxed,
                    specSel = specSel,
                    prevSpec = prevSpec,
                    nextSpec = nextSpec,
                    nextPending = nextPending,
                    onMapa = onMapa,
                    libro = libro,
                    abriendo = abriendo,
                    totalOros = totalOros,
                    totalCompletados = totalCompletados,
                    totalMapas = totalMapas,
                    onJugarConMichi = onJugarConMichi,
                    onPractica = onPractica,
                    onCercania = onCercania,
                    onIrAMapas = { onTabSelect(SnakeNavTab.MAPAS) },
                    onIrAAjustes = { onTabSelect(SnakeNavTab.AJUSTES) }
                )
                SnakeNavTab.MAPAS -> TabMapas(
                    catalogo = catalogo,
                    libro = libro,
                    modo = modo,
                    onModo = onModo,
                    specSel = specSel,
                    nextPending = nextPending,
                    palette = palette,
                    onMapa = onMapa,
                    onJugarConMichi = onJugarConMichi,
                    onPractica = onPractica,
                    onCercania = onCercania,
                    abriendo = abriendo
                )
                SnakeNavTab.CERCANO -> TabCercano(
                    nombre = nombre,
                    palette = palette,
                    abriendo = abriendo,
                    onRetos = onRetos,
                    onCercania = onCercania
                )
                SnakeNavTab.AJUSTES -> TabAjustes(
                    ajustes = ajustes,
                    palette = palette,
                    onAjustes = onAjustes
                )
            }
        }

        SnakeBottomNav(
            tabActual = tabActual,
            tieneCercania = onCercania != null,
            palette = palette,
            onTabSelect = onTabSelect
        )
    }
}

@Composable
private fun SnakeTopBar(
    nombre: String,
    palette: GamePalette,
    oros: Int,
    completados: Int,
    total: Int,
    onVolver: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SnakeIconButton(
                onClick = onVolver,
                label = "Volver a $nombre",
                palette = palette
            ) {
                SnakeIcons.Close(palette.text)
            }
            Column {
                SnakeText("Miau Snake", palette, size = 20, bold = true)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    SnakeIcons.Cat(palette.textDim, Modifier.size(14.dp))
                    SnakeText("Con $nombre", palette, size = 12, dim = true)
                }
            }
        }

        Row(
            Modifier
                .clip(RoundedCornerShape(99.dp))
                .background(palette.panel)
                .border(1.dp, palette.borderSubtle, RoundedCornerShape(99.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SnakeIcons.Star(if (oros > 0) palette.food else palette.textDim, Modifier.size(14.dp))
            SnakeText(
                if (oros > 0) "$oros/$total oros" else "$completados/$total",
                palette,
                size = 12,
                bold = true
            )
        }
    }
}

@Composable
private fun TabJugar(
    nombre: String,
    palette: GamePalette,
    modo: GameMode,
    onModo: (GameMode) -> Unit,
    competitiveCollision: Boolean,
    onCompetitiveCollision: (Boolean) -> Unit,
    relaxed: Boolean,
    specSel: LevelSpec?,
    prevSpec: LevelSpec?,
    nextSpec: LevelSpec?,
    nextPending: LevelSpec?,
    onMapa: (LevelSpec) -> Unit,
    libro: ProgressBook,
    abriendo: Boolean,
    totalOros: Int,
    totalCompletados: Int,
    totalMapas: Int,
    onJugarConMichi: () -> Unit,
    onPractica: () -> Unit,
    onCercania: (() -> Unit)?,
    onIrAMapas: () -> Unit,
    onIrAAjustes: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Selección clara de Modo de Juego
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MenuSection("Modo de juego", palette)
                MenuChoice(
                    options = GameMode.entries.toList(),
                    selected = modo,
                    label = {
                        when (it) {
                            GameMode.META -> "Meta"
                            GameMode.INFINITE -> "Infinito"
                            GameMode.COMPETITIVE -> "Competitivo"
                        }
                    },
                    palette = palette,
                    onSelect = onModo
                )
                SnakeText(
                    when (modo) {
                        GameMode.META -> "Alcanza los bocados objetivo antes del tiempo par para ganar medallas."
                        GameMode.INFINITE -> "Sin límite de bocados: sobrevive, acelera y supera tu mejor puntuación."
                        GameMode.COMPETITIVE -> if (onCercania != null) {
                            "Duelo contra bot en el mismo tablero; usa Multijugador para jugar contra un amigo."
                        } else {
                            "Duelo contra rival en el mismo tablero por una fruta compartida."
                        }
                    },
                    palette,
                    size = 12,
                    dim = true
                )
                if (modo == GameMode.COMPETITIVE) {
                    SelectorColisionCompacto(competitiveCollision, palette, onCompetitiveCollision)
                }
            }

            // 2. Mapa / Nivel seleccionado (tarjeta limpia con acceso directo al explorador)
            if (specSel != null) {
                val record = libro.get(specSel, modo)
                val modoMedalla = if (modo == GameMode.COMPETITIVE) GameMode.COMPETITIVE else GameMode.META
                val medal = libro.medal(specSel, modoMedalla)

                SnakeCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SnakeBadge("NIVEL ${specSel.number.toString().padStart(2, '0')}/$totalMapas", palette, highlight = true)
                                SnakeText("★".repeat(specSel.difficulty), palette, size = 12, bold = true)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                SnakeIconButton(
                                    onClick = { prevSpec?.let(onMapa) },
                                    label = "Nivel anterior",
                                    palette = palette,
                                    enabled = prevSpec != null
                                ) {
                                    SnakeIcons.ChevronLeft(
                                        if (prevSpec != null) palette.text else palette.textDim.copy(alpha = 0.35f)
                                    )
                                }
                                SnakeIconButton(
                                    onClick = { nextSpec?.let(onMapa) },
                                    label = "Siguiente nivel",
                                    palette = palette,
                                    enabled = nextSpec != null
                                ) {
                                    SnakeIcons.ChevronRight(
                                        if (nextSpec != null) palette.text else palette.textDim.copy(alpha = 0.35f)
                                    )
                                }
                            }
                        }

                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier
                                    .size(88.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
                            ) {
                                LevelThumbnail(specSel, palette, Modifier.fillMaxSize())
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                SnakeText(specSel.name, palette, size = 18, bold = true)
                                SnakeText(specSel.detail(modo), palette, size = 12, dim = true)
                                val recordTxt = if (modo == GameMode.META || modo == GameMode.COMPETITIVE) {
                                    val timePart = record?.bestTimeMs?.let { " · ${formatTime(it)}" } ?: ""
                                    if (medal == Medal.NONE) {
                                        if (modo == GameMode.COMPETITIVE) "Sin victoria aún" else "Sin medalla aún"
                                    } else {
                                        "${medal.label}$timePart"
                                    }
                                } else {
                                    "Récord: ${record?.bestScore ?: 0} pts"
                                }
                                SnakeText(recordTxt, palette, size = 13, bold = medal != Medal.NONE || (record?.bestScore ?: 0) > 0)
                            }
                        }

                        if (totalMapas > 0) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    SnakeText("Progreso en campaña", palette, size = 12, dim = true)
                                    SnakeText("$totalCompletados/$totalMapas · ★ $totalOros", palette, size = 12, bold = true)
                                }
                                SnakeProgressBar(totalCompletados.toFloat() / totalMapas.toFloat(), palette)
                            }
                        }

                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (nextPending != null && nextPending.id != specSel.id) {
                                SnakeButton(
                                    "Ir a N.${nextPending.number.toString().padStart(2, '0')}",
                                    { onMapa(nextPending) },
                                    palette,
                                    Modifier.weight(1f),
                                    compact = true
                                )
                            }
                            SnakeButton(
                                "Cambiar mapa",
                                onIrAMapas,
                                palette,
                                Modifier.weight(1f),
                                compact = true
                            )
                        }
                    }
                }
            }

            if (relaxed) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accentSoft)
                        .border(1.dp, palette.food.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button) { onIrAAjustes() }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SnakeText("Ritmo relajado activo (sin récords)", palette, size = 12, bold = true)
                    SnakeText("Ajustes →", palette, size = 12, dim = true)
                }
            }
        }

        // 3. Zona fija de lanzamiento: distingue claramente jugar con Michi, práctica y multijugador
        Column(
            Modifier
                .fillMaxWidth()
                .background(palette.background)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SnakeButton(
                text = if (abriendo) "Preparando…" else "Jugar con $nombre",
                onClick = { if (!abriendo) onJugarConMichi() },
                palette = palette,
                modifier = Modifier.fillMaxWidth(),
                primary = true,
                leadingIcon = { color -> SnakeIcons.Play(color, Modifier.size(16.dp)) }
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SnakeButton(
                    text = if (onCercania != null) "Práctica" else "Práctica libre (sin recompensa)",
                    onClick = { if (!abriendo) onPractica() },
                    palette = palette,
                    modifier = Modifier.weight(1f),
                    compact = true
                )
                if (onCercania != null) {
                    SnakeButton(
                        text = "Multijugador",
                        onClick = { if (!abriendo) onCercania() },
                        palette = palette,
                        modifier = Modifier.weight(1.25f),
                        compact = true,
                        leadingIcon = { color -> SnakeIcons.Signal(color, Modifier.size(16.dp)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TabMapas(
    catalogo: Result<LevelCatalog>,
    libro: ProgressBook,
    modo: GameMode,
    onModo: (GameMode) -> Unit,
    specSel: LevelSpec?,
    nextPending: LevelSpec?,
    palette: GamePalette,
    onMapa: (LevelSpec) -> Unit,
    onJugarConMichi: () -> Unit,
    onPractica: () -> Unit,
    onCercania: (() -> Unit)?,
    abriendo: Boolean
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MenuChoice(
                options = GameMode.entries.toList(),
                selected = modo,
                label = {
                    when (it) {
                        GameMode.META -> "Meta"
                        GameMode.INFINITE -> "Infinito"
                        GameMode.COMPETITIVE -> "Competitivo"
                    }
                },
                palette = palette,
                onSelect = onModo
            )

            val cat = catalogo.getOrNull()
            if (cat == null) {
                Aviso(
                    "No se pudieron cargar los mapas." + (catalogo.exceptionOrNull()?.message?.let { "\n($it)" } ?: ""),
                    palette
                )
            } else {
                MapSelector(cat, libro, modo, specSel?.id, palette, onMapa, nextPendingId = nextPending?.id)
            }
        }

        if (specSel != null) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(palette.panel)
                    .border(1.dp, palette.borderSubtle)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicText(
                        "${specSel.number.toString().padStart(2, '0')}. ${specSel.name}",
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    )
                    SnakeText(specSel.detail(modo), palette, size = 12, dim = true)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SnakeButton(
                        "Práctica",
                        { if (!abriendo) onPractica() },
                        palette,
                        Modifier.weight(1f),
                        compact = true
                    )
                    if (onCercania != null) {
                        SnakeIconButton(
                            onClick = { if (!abriendo) onCercania() },
                            label = "Multijugador en nivel ${specSel.number}",
                            palette = palette
                        ) {
                            SnakeIcons.Signal(palette.food)
                        }
                    }
                    SnakeButton(
                        if (abriendo) "Preparando…" else "Jugar nivel ${specSel.number}",
                        { if (!abriendo) onJugarConMichi() },
                        palette,
                        Modifier.weight(1.4f),
                        primary = true,
                        compact = true
                    )
                }
            }
        }
    }
}

@Composable
private fun TabCercano(
    nombre: String,
    palette: GamePalette,
    abriendo: Boolean,
    onRetos: () -> Unit,
    onCercania: (() -> Unit)?
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MenuSection(
            "Multijugador cercano",
            palette,
            subtitle = "Juega con teléfonos cercanos por Bluetooth o Wi‑Fi, o comparte retos por QR. Solo por diversión: no alteran récords ni recompensas de $nombre."
        )

        if (onCercania != null) {
            SnakeCard(palette = palette, highlight = true, modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.accentSoft),
                                contentAlignment = Alignment.Center
                            ) {
                                SnakeIcons.Signal(palette.food)
                            }
                            Column {
                                SnakeText("Multijugador en vivo", palette, size = 16, bold = true)
                                SnakeText("Bluetooth o Wi‑Fi local", palette, size = 12, dim = true)
                            }
                        }
                        SnakeBadge("TIEMPO REAL", palette, highlight = true)
                    }
                    SnakeText(
                        "Retar a un amigo abre siempre el mismo tablero en vivo: las dos serpientes compiten por una sola fruta compartida.",
                        palette,
                        size = 13,
                        dim = true
                    )
                    SnakeButton(
                        "Buscar jugadores cercanos",
                        { if (!abriendo) onCercania() },
                        palette,
                        Modifier.fillMaxWidth(),
                        primary = true,
                        leadingIcon = { color -> SnakeIcons.Signal(color, Modifier.size(16.dp)) }
                    )
                }
            }
        }

        SnakeCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.surfaceSubtle),
                            contentAlignment = Alignment.Center
                        ) {
                            SnakeIcons.QrBadge(palette.text)
                        }
                        Column {
                            SnakeText("Reto del día y QR", palette, size = 16, bold = true)
                            SnakeText("Asíncrono · por semilla", palette, size = 12, dim = true)
                        }
                    }
                    SnakeBadge("OFFLINE", palette)
                }
                SnakeText(
                    "Juega el mapa diario global o comparte códigos QR y repeticiones para competir contra la sombra de tus amigos.",
                    palette,
                    size = 13,
                    dim = true
                )
                SnakeButton(
                    "Abrir Retos y Códigos QR",
                    { if (!abriendo) onRetos() },
                    palette,
                    Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun TabAjustes(
    ajustes: PlaySettings,
    palette: GamePalette,
    onAjustes: (PlaySettings) -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MenuSection("Controles", palette)
        MenuChoice(
            ControlMode.entries.toList(),
            ajustes.control,
            { if (it == ControlMode.SWIPE) "Deslizar (Swipe)" else "Cruceta táctil" },
            palette
        ) { onAjustes(ajustes.copy(control = it)) }
        MenuToggle(
            text = "Modo zurdo",
            value = ajustes.leftHanded,
            palette = palette,
            subtitle = "Invierte la posición del botón de pausa y la cruceta"
        ) { onAjustes(ajustes.copy(leftHanded = it)) }
        MenuToggle(
            text = "Vibración háptica",
            value = ajustes.vibration,
            palette = palette,
            subtitle = "Respuesta táctil al comer o chocar"
        ) { onAjustes(ajustes.copy(vibration = it)) }

        MenuSection("Reglas y ritmo", palette)
        MenuToggle(
            text = "Avanzar al siguiente nivel al ganar",
            value = ajustes.autoNextLevel,
            palette = palette,
            subtitle = "Salta automáticamente al próximo mapa tras una victoria"
        ) { onAjustes(ajustes.copy(autoNextLevel = it)) }
        SelectorColisionCompetitiva(ajustes.competitiveCollision, palette) {
            onAjustes(ajustes.copy(competitiveCollision = it))
        }
        MenuToggle(
            text = "Ritmo relajado",
            value = ajustes.relaxed,
            palette = palette,
            subtitle = "30 % más lento para practicar · no guarda récords ni medallas"
        ) { onAjustes(ajustes.copy(relaxed = it)) }

        MenuSection("Accesibilidad", palette)
        MenuToggle(
            text = "Contraste alto",
            value = ajustes.highContrast,
            palette = palette,
            subtitle = "Fondo negro puro y trazos de máximo contraste"
        ) { onAjustes(ajustes.copy(highContrast = it)) }

        if (BuildConfig.DEBUG) {
            MenuSection("Depuración (solo debug)", palette)
            MenuToggle("Interpolación entre ticks", ajustes.interpolate, palette) { onAjustes(ajustes.copy(interpolate = it)) }
            MenuToggle("Panel de FPS y tamaño de celda", ajustes.showDebug, palette) { onAjustes(ajustes.copy(showDebug = it)) }
            for (r in CellSizeSpike.table().filter { it.device.name.startsWith("Típico") }) {
                SnakeText(
                    "${r.spec.referencePx} px: celda ${"%.1f".format(r.cellDp)} dp · tablero ${"%.0f".format(r.boardWidthDp)}×${"%.0f".format(r.boardHeightDp)} dp",
                    palette, size = 12, dim = true
                )
            }
        }
    }
}

@Composable
private fun SelectorColisionCompacto(
    chocanEntreSi: Boolean,
    palette: GamePalette,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.panel)
            .border(1.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
            .clickable(role = Role.Switch) { onChange(!chocanEntreSi) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            SnakeText("Regla de choque", palette, size = 13, bold = true)
            SnakeText(
                if (chocanEntreSi) "Las serpientes chocan entre sí (-1 bocado)" else "Las serpientes se atraviesan libremente",
                palette,
                size = 12,
                dim = true
            )
        }
        SnakeBadge(if (chocanEntreSi) "CHOCAN" else "ATRAVIESAN", palette, highlight = true)
    }
}

@Composable
private fun SelectorColisionCompetitiva(
    chocanEntreSi: Boolean,
    palette: GamePalette,
    onChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SnakeText("Colisión en modo competitivo", palette, size = 13, bold = true)
        MenuChoice(
            options = listOf(true, false),
            selected = chocanEntreSi,
            label = { if (it) "Chocar entre sí" else "Atravesarse" },
            palette = palette,
            onSelect = onChange
        )
        SnakeText(
            text = if (chocanEntreSi) {
                "Si tu cabeza toca el cuerpo rival pierdes 1 bocado, tamaño y velocidad."
            } else {
                "Las serpientes se atraviesan libremente; gana quien alcance antes la meta."
            },
            palette = palette,
            size = 12,
            dim = true
        )
    }
}

@Composable
private fun SnakeBottomNav(
    tabActual: SnakeNavTab,
    tieneCercania: Boolean,
    palette: GamePalette,
    onTabSelect: (SnakeNavTab) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(palette.panel)
            .border(1.dp, palette.borderSubtle)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (tab in SnakeNavTab.entries) {
            val activa = tab == tabActual
            val colorContenido = if (activa) palette.food else palette.textDim
            val tituloTab = if (tab == SnakeNavTab.CERCANO && !tieneCercania) "Retos" else tab.label
            Column(
                Modifier
                    .weight(1f)
                    .height(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Tab, onClickLabel = tituloTab) { onTabSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (activa) palette.accentSoft else Color.Transparent)
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when (tab) {
                        SnakeNavTab.JUGAR -> SnakeIcons.Play(colorContenido, Modifier.size(18.dp))
                        SnakeNavTab.MAPAS -> SnakeIcons.MapGrid(colorContenido, Modifier.size(18.dp))
                        SnakeNavTab.CERCANO -> if (tieneCercania) {
                            SnakeIcons.Signal(colorContenido, Modifier.size(18.dp))
                        } else {
                            SnakeIcons.Trophy(colorContenido, Modifier.size(18.dp))
                        }
                        SnakeNavTab.AJUSTES -> SnakeIcons.Sliders(colorContenido, Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(2.dp))
                BasicText(
                    tituloTab,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        color = colorContenido,
                        fontSize = 12.sp,
                        fontWeight = if (activa) FontWeight.Bold else FontWeight.Medium
                    )
                )
            }
        }
    }
}

@Composable
private fun Aviso(texto: String, palette: GamePalette) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, palette.food.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .background(palette.accentSoft)
            .padding(12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        SnakeText(texto, palette, size = 13)
    }
}
