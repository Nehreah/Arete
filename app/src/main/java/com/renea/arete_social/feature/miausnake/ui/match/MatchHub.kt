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
import androidx.compose.runtime.LaunchedEffect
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
import com.renea.arete_social.feature.miausnake.match.MatchView
import com.renea.arete_social.feature.miausnake.match.MatchVerdict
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
import com.renea.arete_social.feature.miausnake.ui.play.SnakeText
import com.renea.arete_social.feature.miausnake.ui.theme.GamePalette
import com.renea.arete_social.feature.miausnake.ui.theme.GameTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Retar a un amigo / Partida cercana por Bluetooth, Wi‑Fi o ambos.
 * - Modo Competitivo en mismo mapa (`GameMode.COMPETITIVE`): ambos en vivo sobre el mismo tablero con
 *   una sola fruta compartida, regla de Chocar entre sí vs Atravesarse, y penalización de -1 bocado.
 * - Modo Meta / Infinito: duelo paralelo con la misma semilla compartida y verificación por repetición.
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
                        onResult = { r -> coordinator.playerFinished(r.score, r.replay.inputs) },
                        resultFooter = { SnakeText("Enviando tu resultado a ${v.peerName}…", palette, size = 13, dim = true) },
                        theme = theme
                    )
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                notice?.let { Caja(it, palette) }
                when {
                    v == null -> Inicio(
                        palette = palette,
                        coordinator = coordinator,
                        peers = visiblePeers,
                        offlineFriends = amigosFueraDeAlcance,
                        linked = linked,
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
                        onRefreshNetwork = onRefreshNetwork,
                        onClose = onClose
                    )
                    else -> Sesion(palette, v, coordinator)
                }
            }
        }
    }
}

@Composable
private fun Caja(texto: String, palette: GamePalette) {
    Box(Modifier.fillMaxWidth().background(palette.panel).padding(12.dp), contentAlignment = Alignment.CenterStart) {
        SnakeText(texto, palette, size = 13)
    }
}

@Composable
private fun Inicio(
    palette: GamePalette,
    coordinator: MatchCoordinator,
    peers: List<NearbyPeer>,
    offlineFriends: List<NearbyPeer>,
    linked: Int,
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
    onRefreshNetwork: () -> Unit,
    onClose: () -> Unit
) {
    SnakeText("RETAR A UN AMIGO", palette, size = 24, bold = true)
    SnakeText(
        "Juega en directo por Bluetooth, por la misma red Wi‑Fi (o ambos a la vez) en un mismo tablero o por puntuación.",
        palette, size = 13, dim = true
    )
    SnakeText(
        if (linked > 0) "Enlaces activos ahora: $linked teléfono(s)." else "Buscando teléfonos cercanos por Bluetooth y Wi‑Fi…",
        palette, size = 13
    )
    if (jugados > 0) {
        SnakeText("Tu historial de duelos: $ganados ganadas · $perdidos perdidas · $empates empates", palette, size = 12, dim = true)
    }

    if (spike is SpikeState.Running) {
        MenuSection("Midiendo latencia", palette)
        SnakeText("Enviando prueba ${spike.sent} de ${spike.total}… no cierres esta pantalla.", palette, size = 13)
    } else {
        if (spike is SpikeState.Done) {
            MenuSection("Resultado de conexión", palette)
            Caja(spike.report.summary(), palette)
            SnakeButton("Cerrar diagnóstico", { coordinator.closeSpike() }, palette, Modifier.fillMaxWidth(), compact = true)
        }

        SnakeCard(palette = palette, modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MenuSection("Conexión", palette)
                MenuChoice(
                    options = MatchLinkPreference.entries.toList(),
                    selected = linkPref,
                    label = {
                        when (it) {
                            MatchLinkPreference.AUTO -> "Ambos (BT + Wi‑Fi)"
                            MatchLinkPreference.BLUETOOTH -> "Bluetooth"
                            MatchLinkPreference.WIFI -> "Wi‑Fi"
                        }
                    },
                    palette = palette,
                    onSelect = { coordinator.setLinkPreference(it) }
                )

                MenuSection("Modo del duelo", palette)
                MenuChoice(
                    options = listOf(GameMode.COMPETITIVE, GameMode.META, GameMode.INFINITE),
                    selected = mode,
                    label = {
                        when (it) {
                            GameMode.COMPETITIVE -> "Mismo mapa"
                            GameMode.META -> "Meta (semilla)"
                            GameMode.INFINITE -> "Infinito"
                        }
                    },
                    palette = palette,
                    onSelect = onMode
                )

                if (mode == GameMode.COMPETITIVE) {
                    MenuSection("Regla de choque", palette)
                    MenuChoice(
                        options = listOf(true, false),
                        selected = collision,
                        label = { if (it) "Chocar entre sí" else "Atravesarse" },
                        palette = palette,
                        onSelect = onCollision
                    )
                }

                MenuSection("Mapa elegido", palette)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SnakeButton(
                        "‹ Anterior",
                        { if (mapNo > 1) onMapNo(mapNo - 1) },
                        palette,
                        Modifier.weight(1f),
                        enabled = mapNo > 1,
                        compact = true
                    )
                    SnakeBadge("Mapa $mapNo/$totalMaps", palette, highlight = true)
                    SnakeButton(
                        "Siguiente ›",
                        { if (mapNo < totalMaps) onMapNo(mapNo + 1) },
                        palette,
                        Modifier.weight(1f),
                        enabled = mapNo < totalMaps,
                        compact = true
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MenuSection("Amigos y jugadores cerca", palette)
            SnakeButton("Buscar", onRefreshNetwork, palette, compact = true)
        }

        if (peers.isEmpty()) {
            Caja(
                when (linkPref) {
                    MatchLinkPreference.AUTO -> "No hay amigos visibles por Bluetooth ni Wi‑Fi todavía. Pídele a tu amigo que abra «Retar a un amigo» cerca de ti o conectado al mismo Wi‑Fi / zona portátil."
                    MatchLinkPreference.BLUETOOTH -> "No hay teléfonos visibles por Bluetooth todavía. Asegúrate de tener el Bluetooth encendido y que tu amigo abra esta pantalla cerca."
                    MatchLinkPreference.WIFI -> "No hay teléfonos en la misma red Wi‑Fi todavía. Conecta ambos teléfonos al mismo Wi‑Fi o comparte zona portátil desde uno."
                },
                palette
            )
        }

        for (p in peers) {
            SnakeCard(palette = palette, highlight = p.isFriend, modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            SnakeText(p.displayName, palette, size = 15, bold = true)
                            val detalle = buildList {
                                if (p.isFriend) add("Amigo")
                                if (p.viaWifi) add("Wi‑Fi listo")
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
                Modifier.fillMaxWidth()
            )
        }

        if (offlineFriends.isNotEmpty()) {
            MenuSection("Tus otros amigos", palette)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, palette.wallEdge.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .background(palette.panel.copy(alpha = 0.7f))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (amigo in offlineFriends.take(6)) {
                    SnakeText("${amigo.displayName} · sin señal BT/Wi‑Fi cercana", palette, size = 12, dim = true)
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    SnakeButton("Volver", onClose, palette, Modifier.fillMaxWidth())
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
    when (v.phase) {
        MatchPhase.INVITING -> {
            SnakeText("RETO ENVIADO", palette, size = 22, bold = true)
            SnakeText("Esperando a que $rival acepte · $reto", palette, size = 14)
            SnakeText("Si no responde en un minuto, el reto se cancela solo.", palette, size = 12, dim = true)
            SnakeButton("Cancelar", { c.leave() }, palette, Modifier.fillMaxWidth())
        }
        MatchPhase.INVITED -> {
            SnakeText("TE RETAN A JUGAR", palette, size = 22, bold = true)
            SnakeText("$rival te reta · $reto", palette, size = 14)
            SnakeText(
                if (v.liveCompetitive) {
                    "Competirán en tiempo real en el mismo tablero por una sola fruta. No toca a Michi ni tus récords."
                } else {
                    "Cada uno juega su tablero con la misma semilla. No gasta nada de Michi ni cambia tus récords."
                },
                palette, size = 12, dim = true
            )
            SnakeButton("Aceptar", { c.accept() }, palette, Modifier.fillMaxWidth(), primary = true)
            SnakeButton("Rechazar", { c.decline() }, palette, Modifier.fillMaxWidth())
        }
        MatchPhase.LOBBY -> {
            SnakeText("SALA · $reto", palette, size = 22, bold = true)
            if (v.role == MatchRole.GUEST) {
                SnakeText(if (v.myReady) "Listo. Esperando a que $rival empiece…" else "$rival te espera.", palette, size = 14)
                if (!v.myReady) SnakeButton("Estoy listo", { c.ready() }, palette, Modifier.fillMaxWidth(), primary = true)
            } else {
                SnakeText(if (v.peerReady) "$rival está listo." else "Esperando a que $rival esté listo…", palette, size = 14)
                SnakeButton(
                    "Empezar", { if (v.canStart) c.ready() }, palette, Modifier.fillMaxWidth(), primary = v.canStart
                )
            }
            SnakeButton("Salir", { c.leave() }, palette, Modifier.fillMaxWidth())
        }
        MatchPhase.COUNTDOWN -> {
            val s = ((v.countdownLeftMs + 999) / 1000).coerceAtLeast(1)
            SnakeText("¡PREPÁRATE!", palette, size = 22, bold = true)
            SnakeText("$s", palette, size = 64, bold = true)
            SnakeText("$reto · contra $rival", palette, size = 13, dim = true)
        }
        MatchPhase.PLAYING -> {
            SnakeText("Preparando la partida…", palette, size = 14, dim = true)
            SnakeButton("Salir", { c.leave() }, palette, Modifier.fillMaxWidth())
        }
        MatchPhase.WAITING_PEER -> {
            val mine = v.myRun
            SnakeText(if (v.liveCompetitive) "SINCRONIZANDO RESULTADO" else "TERMINASTE", palette, size = 22, bold = true)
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
                palette, size = 13
            )
            SnakeButton("Salir", { c.leave() }, palette, Modifier.fillMaxWidth())
        }
        MatchPhase.FINISHED -> Final(palette, v, c)
        MatchPhase.CLOSED -> {
            SnakeText("SE CERRÓ LA SALA", palette, size = 22, bold = true)
            SnakeText(MatchTexts.closed(v.closeReason, rival), palette, size = 14)
            v.myRun?.let {
                if (!v.liveCompetitive) {
                    SnakeText("Tu resultado (${it.outcome.score} pts) quedó guardado en Retos.", palette, size = 13)
                }
            }
            SnakeButton("Volver", { c.dismiss() }, palette, Modifier.fillMaxWidth(), primary = true)
        }
    }
}

@Composable
private fun Final(palette: GamePalette, v: MatchView, c: MatchCoordinator) {
    val mine = v.myRun
    val theirs = v.peerRun
    SnakeText(
        when (v.verdict) {
            MatchVerdict.WON -> "¡GANASTE!"
            MatchVerdict.LOST -> "PERDISTE"
            MatchVerdict.TIE -> "EMPATE"
            MatchVerdict.PEER_INVALID -> "RESULTADO RECHAZADO"
            MatchVerdict.PENDING -> "TERMINÓ"
        },
        palette, size = 26, bold = true
    )
    if (v.liveCompetitive) {
        if (mine != null) SnakeText("Tú: ${mine.outcome.bites} bocados · ${formatTime(mine.outcome.elapsedMs)}", palette, size = 15, bold = true)
        if (theirs != null) SnakeText("${v.peerName}: ${theirs.outcome.bites} bocados", palette, size = 14)
        SnakeText("Duelo en el mismo tablero por Bluetooth / Wi‑Fi.", palette, size = 12, dim = true)
    } else {
        if (mine != null) SnakeText("Tú: " + ChallengeText.summary(v.challenge, mine.outcome), palette, size = 14)
        if (theirs != null) SnakeText("${v.peerName}: " + ChallengeText.summary(v.challenge, theirs.outcome), palette, size = 14)
        if (v.verdict == MatchVerdict.PEER_INVALID) {
            SnakeText("El resultado de ${v.peerName} no pasó la re-simulación en tu teléfono (o era de otro reto): no cuenta.", palette, size = 13)
        } else {
            SnakeText("Tu teléfono repitió la partida de ${v.peerName} paso a paso.", palette, size = 12, dim = true)
        }
    }
    SnakeText("Sin recompensa para Michi ni cambios en los récords.", palette, size = 12, dim = true)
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
        CloseReason.PROTOCOL -> "Algo no cuadró entre los dos teléfonos (¿versiones distintas?). Inténtalo de nuevo."
        null -> "La sala terminó."
    }
}
