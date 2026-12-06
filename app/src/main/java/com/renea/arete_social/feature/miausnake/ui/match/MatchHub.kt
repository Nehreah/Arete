package com.renea.arete_social.feature.miausnake.ui.match

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.renea.arete_social.feature.miausnake.core.Challenge
import com.renea.arete_social.feature.miausnake.core.RULES_VERSION
import com.renea.arete_social.feature.miausnake.levels.GameMode
import com.renea.arete_social.feature.miausnake.levels.formatTime
import com.renea.arete_social.feature.miausnake.match.CloseReason
import com.renea.arete_social.feature.miausnake.match.MatchCoordinator
import com.renea.arete_social.feature.miausnake.match.MatchLinkPreference
import com.renea.arete_social.feature.miausnake.match.MatchPhase
import com.renea.arete_social.feature.miausnake.match.MatchRole
import com.renea.arete_social.feature.miausnake.match.MatchVerdict
import com.renea.arete_social.feature.miausnake.match.MatchView
import com.renea.arete_social.feature.miausnake.match.NearbyPeer
import com.renea.arete_social.feature.miausnake.match.SpikeState
import com.renea.arete_social.feature.miausnake.social.LevelResolver
import com.renea.arete_social.feature.miausnake.ui.challenge.ChallengeText
import com.renea.arete_social.feature.miausnake.ui.play.MenuChoice
import com.renea.arete_social.feature.miausnake.ui.play.MenuSection
import com.renea.arete_social.feature.miausnake.ui.play.MiauSnakeCompetitiveScreen
import com.renea.arete_social.feature.miausnake.ui.play.MiauSnakeLiveGuestScreen
import com.renea.arete_social.feature.miausnake.ui.play.MiauSnakePlayScreen
import com.renea.arete_social.feature.miausnake.ui.play.PlaySettings
import com.renea.arete_social.feature.miausnake.ui.play.SnakeBadge
import com.renea.arete_social.feature.miausnake.ui.play.SnakeButton
import com.renea.arete_social.feature.miausnake.ui.play.SnakeCard
import com.renea.arete_social.feature.miausnake.ui.play.SnakeIconButton
import com.renea.arete_social.feature.miausnake.ui.play.SnakeIcons
import com.renea.arete_social.feature.miausnake.ui.play.SnakeText
import com.renea.arete_social.feature.miausnake.ui.theme.GamePalette
import com.renea.arete_social.feature.miausnake.ui.theme.GameTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Duelo cercano por Bluetooth, Wi‑Fi o ambos.
 * - Competitivo en el mismo mapa (`GameMode.COMPETITIVE`): ambos en vivo sobre el mismo tablero.
 * - Meta / Infinito: duelo paralelo con la misma semilla compartida.
 */
@Composable
fun MatchHub(
    palette: GamePalette,
    theme: GameTheme,
    settings: PlaySettings,
    coordinator: MatchCoordinator,
    nearby: Flow<List<NearbyPeer>>,
    offlineFriends: (List<NearbyPeer>) -> Flow<List<NearbyPeer>> = { emptyFlow() },
    resolver: LevelResolver,
    selectedMapNo: Int,
    selectedMode: GameMode,
    totalMaps: Int = 20,
    initialCollision: Boolean = settings.competitiveCollision,
    onRefreshNetwork: () -> Unit = {},
    onClose: () -> Unit
) {
    DisposableEffect(coordinator) {
        coordinator.start()
        onRefreshNetwork()
        onDispose { coordinator.stop() }
    }

    val view by coordinator.session.collectAsState()
    val linked by coordinator.linkedPeers.collectAsState()
    val linkPref by coordinator.linkPreference.collectAsState()
    val spike by coordinator.spike.collectAsState()
    val notice by coordinator.notice.collectAsState()
    val ledger by coordinator.ledger.collectAsState()
    val liveSnapshot by coordinator.liveSnapshots.collectAsState()

    var mapNoChoice by remember(selectedMapNo) { mutableIntStateOf(selectedMapNo.coerceIn(1, totalMaps.coerceAtLeast(1))) }
    var modeChoice by remember(selectedMode) { mutableStateOf(selectedMode) }
    var collisionChoice by remember(initialCollision) { mutableStateOf(initialCollision) }

    val buscando = view == null && spike !is SpikeState.Running
    val fuente = remember(buscando) { if (buscando) nearby else emptyFlow() }
    val allPeers by fuente.collectAsState(initial = emptyList())
    val visiblePeers = remember(allPeers, linkPref) {
        when (linkPref) {
            MatchLinkPreference.AUTO -> allPeers.filter { it.viaBluetooth || it.viaWifi }
            MatchLinkPreference.BLUETOOTH -> allPeers.filter { it.viaBluetooth }
            MatchLinkPreference.WIFI -> allPeers.filter { it.viaWifi }
        }
    }
    val amigosFueraDeAlcance by remember(buscando, allPeers) {
        if (buscando) offlineFriends(allPeers) else emptyFlow()
    }.collectAsState(initial = emptyList())

    val v = view
    BackHandler(enabled = true) {
        when {
            v == null -> if (spike is SpikeState.Done) coordinator.closeSpike() else onClose()
            v.phase == MatchPhase.INVITED -> coordinator.decline()
            v.phase == MatchPhase.CLOSED || v.phase == MatchPhase.FINISHED -> coordinator.dismiss()
            else -> coordinator.leave()
        }
    }

    Box(Modifier.fillMaxSize().background(palette.background)) {
        val level = if (v != null) {
            val modeCode = if (v.liveCompetitive) 'M' else v.challenge.mode
            remember(v.challenge, v.liveCompetitive) { runCatching { resolver.resolve(v.challenge.mapNo, modeCode) }.getOrNull() }
        } else null

        if (v != null && v.phase == MatchPhase.PLAYING && v.myRun == null && level != null) {
            if (v.liveCompetitive) {
                key(v.sessionId) {
                    val title = "Mapa ${v.challenge.mapNo} · Vs ${v.peerName}"
                    if (v.role == MatchRole.HOST) {
                        MiauSnakeCompetitiveScreen(
                            level = level,
                            settings = settings.copy(competitiveCollision = v.snakeCollision),
                            onExit = { coordinator.leave() },
                            onResult = { r ->
                                coordinator.liveMatchFinished(r.won, r.bites, r.rivalBites, r.elapsedMs)
                            },
                            theme = theme,
                            levelTitle = title,
                            fixedSeed = v.challenge.seed,
                            rivalLabel = v.peerName,
                            snakeCollisionOverride = v.snakeCollision,
                            remoteControlledRival = true,
                            remoteRivalTurns = coordinator.liveTurns,
                            onLocalTurn = { dir -> coordinator.sendLiveTurn(dir) },
                            onPublishSnapshot = { snap, imp -> coordinator.broadcastLiveState(snap, imp) },
                            allowPause = false
                        )
                    } else {
                        MiauSnakeLiveGuestScreen(
                            level = level,
                            settings = settings,
                            snakeCollision = v.snakeCollision,
                            seed = v.challenge.seed,
                            hostName = v.peerName,
                            snapshot = liveSnapshot,
                            onSendTurn = { dir -> coordinator.sendLiveTurn(dir) },
                            onFinished = { wonByGuest, guestBites, hostBites, elapsedMs ->
                                coordinator.liveMatchFinished(wonByGuest, guestBites, hostBites, elapsedMs)
                            },
                            onExit = { coordinator.leave() },
                            theme = theme,
                            levelTitle = title,
                            remoteHostTurns = coordinator.liveTurns
                        )
                    }
                }
            } else {
                key(v.sessionId) {
                    MiauSnakePlayScreen(
                        level = level,
                        settings = settings,
                        onExit = { coordinator.leave() },
                        seed = v.challenge.seed,
                        levelTitle = "Mapa ${v.challenge.mapNo} · Vs ${v.peerName}",
                        modeLabel = ChallengeText.modeName(v.challenge.mode).uppercase(),
                        onResult = { r -> coordinator.playerFinished(r.score, r.replay.inputs) },
                        resultFooter = { SnakeText("Enviando tu resultado a ${v.peerName}…", palette, size = 13, dim = true) },
                        theme = theme
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SnakeIconButton(
                            onClick = {
                                when {
                                    v == null -> onClose()
                                    v.phase == MatchPhase.INVITED -> coordinator.decline()
                                    v.phase == MatchPhase.CLOSED || v.phase == MatchPhase.FINISHED -> coordinator.dismiss()
                                    else -> coordinator.leave()
                                }
                            },
                            label = "Volver",
                            palette = palette
                        ) {
                            SnakeIcons.Back(palette.text)
                        }
                        Column {
                            SnakeText("Duelo cercano", palette, size = 20, bold = true)
                            SnakeText(
                                if (linked > 0) "$linked enlace(s) activo(s)" else "Bluetooth y Wi‑Fi local",
                                palette,
                                size = 12,
                                dim = true
                            )
                        }
                    }
                    if (v == null && ledger.entries.isNotEmpty()) {
                        SnakeBadge("${ledger.wins()}V · ${ledger.losses()}D", palette)
                    }
                }

                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    notice?.let { Caja(it, palette) }
                    when {
                        v == null -> Inicio(
                            palette = palette,
                            coordinator = coordinator,
                            peers = visiblePeers,
                            offlineFriends = amigosFueraDeAlcance,
                            linkPref = linkPref,
                            spike = spike,
                            jugados = ledger.entries.size,
                            ganados = ledger.wins(),
                            perdidos = ledger.losses(),
                            empates = ledger.ties(),
                            mapNo = mapNoChoice,
                            totalMaps = totalMaps,
                            onMapNo = { mapNoChoice = it },
                            mode = modeChoice,
                            onMode = { modeChoice = it },
                            collision = collisionChoice,
                            onCollision = { collisionChoice = it },
                            onRefreshNetwork = onRefreshNetwork
                        )
                        else -> Sesion(palette, v, coordinator)
                    }
                }
            }
        }
    }
}

@Composable
private fun Caja(texto: String, palette: GamePalette) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.accentSoft)
            .border(1.dp, palette.food.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        SnakeText(texto, palette, size = 13)
    }
}

@Composable
private fun Inicio(
    palette: GamePalette,
    coordinator: MatchCoordinator,
    peers: List<NearbyPeer>,
    offlineFriends: List<NearbyPeer>,
    linkPref: MatchLinkPreference,
    spike: SpikeState,
    jugados: Int,
    ganados: Int,
    perdidos: Int,
    empates: Int,
    mapNo: Int,
    totalMaps: Int,
    onMapNo: (Int) -> Unit,
    mode: GameMode,
    onMode: (GameMode) -> Unit,
    collision: Boolean,
    onCollision: (Boolean) -> Unit,
    onRefreshNetwork: () -> Unit
) {
    if (jugados > 0) {
        SnakeText("Historial: $ganados ganadas · $perdidos perdidas · $empates empates", palette, size = 12, dim = true)
    }

    if (spike is SpikeState.Running) {
        SnakeCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SnakeText("Midiendo latencia", palette, size = 16, bold = true)
                SnakeText("Enviando prueba ${spike.sent} de ${spike.total}…", palette, size = 13, dim = true)
            }
        }
    } else {
        if (spike is SpikeState.Done) {
            SnakeCard(palette = palette, highlight = true, modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SnakeText("Resultado de conexión", palette, size = 15, bold = true)
                    SnakeText(spike.report.summary(), palette, size = 13)
                    SnakeButton("Cerrar diagnóstico", { coordinator.closeSpike() }, palette, Modifier.fillMaxWidth(), compact = true)
                }
            }
        }

        SnakeCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MenuSection("Reglas del duelo", palette)
                MenuChoice(
                    options = listOf(GameMode.COMPETITIVE, GameMode.META, GameMode.INFINITE),
                    selected = mode,
                    label = {
                        when (it) {
                            GameMode.COMPETITIVE -> "Mismo mapa"
                            GameMode.META -> "Meta"
                            GameMode.INFINITE -> "Infinito"
                        }
                    },
                    palette = palette,
                    onSelect = onMode
                )

                if (mode == GameMode.COMPETITIVE) {
                    MenuChoice(
                        options = listOf(true, false),
                        selected = collision,
                        label = { if (it) "Chocar entre sí" else "Atravesarse" },
                        palette = palette,
                        onSelect = onCollision
                    )
                }

                MenuSection("Mapa y conexión", palette)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SnakeIconButton(
                        onClick = { if (mapNo > 1) onMapNo(mapNo - 1) },
                        label = "Mapa anterior",
                        palette = palette,
                        enabled = mapNo > 1
                    ) {
                        SnakeIcons.ChevronLeft(if (mapNo > 1) palette.text else palette.textDim.copy(alpha = 0.35f))
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        SnakeText("Mapa $mapNo de $totalMaps", palette, size = 14, bold = true)
                    }
                    SnakeIconButton(
                        onClick = { if (mapNo < totalMaps) onMapNo(mapNo + 1) },
                        label = "Mapa siguiente",
                        palette = palette,
                        enabled = mapNo < totalMaps
                    ) {
                        SnakeIcons.ChevronRight(if (mapNo < totalMaps) palette.text else palette.textDim.copy(alpha = 0.35f))
                    }
                }

                MenuChoice(
                    options = MatchLinkPreference.entries.toList(),
                    selected = linkPref,
                    label = {
                        when (it) {
                            MatchLinkPreference.AUTO -> "BT + Wi‑Fi"
                            MatchLinkPreference.BLUETOOTH -> "Bluetooth"
                            MatchLinkPreference.WIFI -> "Wi‑Fi"
                        }
                    },
                    palette = palette,
                    onSelect = { coordinator.setLinkPreference(it) }
                )
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MenuSection("Jugadores cercanos", palette)
            SnakeButton("Buscar", onRefreshNetwork, palette, compact = true)
        }

        if (peers.isEmpty()) {
            SnakeCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                SnakeText(
                    when (linkPref) {
                        MatchLinkPreference.AUTO -> "No hay amigos visibles por Bluetooth ni Wi‑Fi todavía. Pídele a tu amigo que abra «Duelo cercano» cerca de ti o en la misma red Wi‑Fi."
                        MatchLinkPreference.BLUETOOTH -> "Sin teléfonos visibles por Bluetooth. Revisa que ambos tengan Bluetooth activo y esta pantalla abierta."
                        MatchLinkPreference.WIFI -> "Sin teléfonos en el mismo Wi‑Fi. Conéctense a la misma red o zona portátil."
                    },
                    palette,
                    size = 13,
                    dim = true
                )
            }
        }

        for (p in peers) {
            SnakeCard(palette = palette, highlight = p.isFriend, modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            SnakeText(p.displayName, palette, size = 15, bold = true)
                            val detalle = buildList {
                                if (p.isFriend) add("Amigo")
                                if (p.viaWifi) add("Wi‑Fi")
                                if (p.viaBluetooth) add("Bluetooth")
                                p.rssi?.let { add("${it} dBm") }
                            }.joinToString(" · ")
                            if (detalle.isNotBlank()) SnakeText(detalle, palette, size = 12, dim = true)
                        }
                        if (p.isFriend) SnakeBadge("AMIGO", palette, highlight = true)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SnakeButton(
                            "Retar ahora",
                            {
                                val semilla = (System.nanoTime() xor System.currentTimeMillis()) and 0xFFFFFFL
                                val isLiveComp = mode == GameMode.COMPETITIVE
                                val challengeMode = if (isLiveComp) 'M' else mode.code
                                coordinator.invite(
                                    peer = p,
                                    challenge = Challenge(RULES_VERSION, mapNo, challengeMode, semilla),
                                    liveCompetitive = isLiveComp,
                                    snakeCollision = collision
                                )
                            },
                            palette,
                            Modifier.weight(1.4f),
                            primary = true,
                            compact = true
                        )
                        SnakeButton(
                            "Conectar",
                            { coordinator.ensurePeerLink(p.userId) },
                            palette,
                            Modifier.weight(0.8f),
                            compact = true
                        )
                    }
                }
            }
        }

        if (peers.isNotEmpty()) {
            SnakeButton(
                "Medir latencia con ${peers.first().displayName}",
                { coordinator.runSpike(peers.first()) },
                palette,
                Modifier.fillMaxWidth(),
                compact = true
            )
        }

        if (offlineFriends.isNotEmpty()) {
            MenuSection("Otros amigos sin señal cercana", palette)
            SnakeCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (amigo in offlineFriends.take(6)) {
                        SnakeText("${amigo.displayName} · sin señal BT/Wi‑Fi cercana", palette, size = 12, dim = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun Sesion(palette: GamePalette, v: MatchView, c: MatchCoordinator) {
    val rival = v.peerName
    val modoTxt = if (v.liveCompetitive) {
        val regla = if (v.snakeCollision) "Chocan entre sí" else "Atravesarse"
        "Competitivo en vivo ($regla)"
    } else {
        ChallengeText.modeName(v.challenge.mode)
    }
    val reto = "Mapa ${v.challenge.mapNo} · $modoTxt"

    SnakeCard(palette = palette, highlight = true, modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (v.phase) {
                MatchPhase.INVITING -> {
                    SnakeBadge("INVITACIÓN ENVIADA", palette, highlight = true)
                    SnakeText("Esperando a $rival", palette, size = 18, bold = true)
                    SnakeText(reto, palette, size = 13, dim = true)
                    SnakeText("Si no responde en un minuto, el reto se cancela solo.", palette, size = 12, dim = true)
                    SnakeButton("Cancelar", { c.leave() }, palette, Modifier.fillMaxWidth())
                }
                MatchPhase.INVITED -> {
                    SnakeBadge("TE RETAN", palette, highlight = true)
                    SnakeText("$rival quiere jugar", palette, size = 18, bold = true)
                    SnakeText(reto, palette, size = 14)
                    SnakeText(
                        if (v.liveCompetitive) {
                            "Competirán en tiempo real en el mismo tablero. Sin recompensa para Michi."
                        } else {
                            "Cada uno juega su tablero con la misma semilla. Sin recompensa para Michi."
                        },
                        palette, size = 12, dim = true
                    )
                    SnakeButton("Aceptar", { c.accept() }, palette, Modifier.fillMaxWidth(), primary = true)
                    SnakeButton("Rechazar", { c.decline() }, palette, Modifier.fillMaxWidth())
                }
                MatchPhase.LOBBY -> {
                    SnakeBadge("SALA LISTA", palette, highlight = true)
                    SnakeText(reto, palette, size = 16, bold = true)
                    if (v.role == MatchRole.GUEST) {
                        SnakeText(if (v.myReady) "Listo. Esperando a que $rival empiece…" else "$rival te espera.", palette, size = 14)
                        if (!v.myReady) SnakeButton("Estoy listo", { c.ready() }, palette, Modifier.fillMaxWidth(), primary = true)
                    } else {
                        SnakeText(if (v.peerReady) "$rival está listo." else "Esperando a que $rival esté listo…", palette, size = 14)
                        SnakeButton(
                            "Empezar", { if (v.canStart) c.ready() }, palette, Modifier.fillMaxWidth(), primary = v.canStart, enabled = v.canStart
                        )
                    }
                    SnakeButton("Salir", { c.leave() }, palette, Modifier.fillMaxWidth())
                }
                MatchPhase.COUNTDOWN -> {
                    val s = ((v.countdownLeftMs + 999) / 1000).coerceAtLeast(1)
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SnakeText("¡Prepárate!", palette, size = 18, bold = true)
                        SnakeText("$s", palette, size = 64, bold = true)
                        SnakeText("$reto · contra $rival", palette, size = 13, dim = true)
                    }
                }
                MatchPhase.PLAYING -> {
                    SnakeText("Preparando la partida…", palette, size = 14, dim = true)
                    SnakeButton("Salir", { c.leave() }, palette, Modifier.fillMaxWidth())
                }
                MatchPhase.WAITING_PEER -> {
                    val mine = v.myRun
                    SnakeText(if (v.liveCompetitive) "Sincronizando resultado" else "Terminaste", palette, size = 20, bold = true)
                    if (mine != null) {
                        SnakeText(
                            if (v.liveCompetitive) {
                                "Tú: ${mine.outcome.bites} bocados · ${formatTime(mine.outcome.elapsedMs)}"
                            } else {
                                ChallengeText.summary(v.challenge, mine.outcome)
                            },
                            palette, size = 14
                        )
                    }
                    SnakeText(
                        when {
                            v.liveCompetitive -> "Confirmando el resultado con $rival…"
                            v.resultTooLong -> "Tu partida es demasiado larga para enviarla por cercanía. Queda guardada en Retos para compartirla por texto o QR."
                            v.peerAcceptedMine == true -> "$rival recibió tu resultado. Esperando el suyo…"
                            else -> "Esperando el resultado de $rival…"
                        },
                        palette, size = 13, dim = true
                    )
                    SnakeButton("Salir", { c.leave() }, palette, Modifier.fillMaxWidth())
                }
                MatchPhase.FINISHED -> Final(palette, v, c)
                MatchPhase.CLOSED -> {
                    SnakeText("Sala cerrada", palette, size = 20, bold = true)
                    SnakeText(MatchTexts.closed(v.closeReason, rival), palette, size = 14)
                    v.myRun?.let {
                        if (!v.liveCompetitive) {
                            SnakeText("Tu resultado (${it.outcome.score} pts) quedó guardado en Retos.", palette, size = 13, dim = true)
                        }
                    }
                    SnakeButton("Volver", { c.dismiss() }, palette, Modifier.fillMaxWidth(), primary = true)
                }
            }
        }
    }
}

@Composable
private fun Final(palette: GamePalette, v: MatchView, c: MatchCoordinator) {
    val mine = v.myRun
    val theirs = v.peerRun
    SnakeBadge(
        when (v.verdict) {
            MatchVerdict.WON -> "VICTORIA"
            MatchVerdict.LOST -> "DERROTA"
            MatchVerdict.TIE -> "EMPATE"
            MatchVerdict.PEER_INVALID -> "RECHAZADO"
            MatchVerdict.PENDING -> "TERMINÓ"
        },
        palette,
        highlight = v.verdict == MatchVerdict.WON
    )
    SnakeText(
        when (v.verdict) {
            MatchVerdict.WON -> "¡Ganaste!"
            MatchVerdict.LOST -> "Perdiste"
            MatchVerdict.TIE -> "Empate"
            MatchVerdict.PEER_INVALID -> "Resultado rechazado"
            MatchVerdict.PENDING -> "Partida terminada"
        },
        palette, size = 24, bold = true
    )
    if (v.liveCompetitive) {
        if (mine != null) SnakeText("Tú: ${mine.outcome.bites} bocados · ${formatTime(mine.outcome.elapsedMs)}", palette, size = 15, bold = true)
        if (theirs != null) SnakeText("${v.peerName}: ${theirs.outcome.bites} bocados", palette, size = 14)
    } else {
        if (mine != null) SnakeText("Tú: " + ChallengeText.summary(v.challenge, mine.outcome), palette, size = 14)
        if (theirs != null) SnakeText("${v.peerName}: " + ChallengeText.summary(v.challenge, theirs.outcome), palette, size = 14)
        if (v.verdict == MatchVerdict.PEER_INVALID) {
            SnakeText("El resultado de ${v.peerName} no pasó la re-simulación en tu teléfono.", palette, size = 13)
        } else {
            SnakeText("Partida verificada paso a paso.", palette, size = 12, dim = true)
        }
    }
    SnakeText("Sin recompensa para Michi ni cambios en récords.", palette, size = 12, dim = true)
    Spacer(Modifier.height(4.dp))
    SnakeButton("Volver", { c.dismiss() }, palette, Modifier.fillMaxWidth(), primary = true)
}

internal object MatchTexts {
    fun closed(why: CloseReason?, rival: String): String = when (why) {
        CloseReason.DECLINED_BY_ME -> "Rechazaste la invitación."
        CloseReason.DECLINED_BY_PEER -> "$rival no quiso jugar ahora."
        CloseReason.CANCELLED_BY_ME -> "Saliste de la sala."
        CloseReason.CANCELLED_BY_PEER -> "$rival salió de la sala."
        CloseReason.BUSY -> "$rival ya está en otra partida."
        CloseReason.TIMEOUT -> "Nadie respondió a tiempo (o $rival no tiene abierta esta pantalla)."
        CloseReason.PROTOCOL -> "Algo no cuadró entre los dos teléfonos. Inténtalo de nuevo."
        null -> "La sala terminó."
    }
}
