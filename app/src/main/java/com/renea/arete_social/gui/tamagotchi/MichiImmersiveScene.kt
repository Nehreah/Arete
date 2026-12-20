package com.renea.arete_social.gui.tamagotchi

import com.renea.arete_social.gui.theme.pixelCorners
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.tamagotchi.brain.*
import com.renea.arete_social.feature.tamagotchi.model.PetMood
import com.renea.arete_social.feature.tamagotchi.logic.canPlay
import com.renea.arete_social.feature.tamagotchi.logic.xpParaSubir
import com.renea.arete_social.feature.tamagotchi.model.HabitatCareTicket
import com.renea.arete_social.feature.tamagotchi.model.PetBalance
import com.renea.arete_social.feature.tamagotchi.model.PetEntity
import com.renea.arete_social.feature.tamagotchi.viewmodel.PetUiState
import com.renea.arete_social.feature.tamagotchi.viewmodel.PetViewModel
import com.renea.arete_social.gui.tamagotchi.theme.PetPalette
import com.renea.arete_social.gui.theme.CicloDia
import com.renea.arete_social.gui.theme.LocalCicloDia

/** Primera entrega: escenario real a pantalla completa, HUD flotante y menú transitorio.
 * Los cuidados que aún no tienen objeto conservan acceso en el menú, sin dock permanente.
 */
@Composable
internal fun MichiImmersiveScene(
    pet: PetEntity, ui: PetUiState, vm: PetViewModel,
    onExit: () -> Unit, onSpaces: () -> Unit, onProgress: () -> Unit,
    onRename: () -> Unit, onPublicStatus: () -> Unit, onMessages: () -> Unit,
    parcheActivo: Boolean, onParche: () -> Unit,
    onSnake: () -> Unit, onHangman: () -> Unit,
    modifier: Modifier = Modifier, snakeOpen: Boolean = false, hangmanOpen: Boolean = false,
    externalOverlay: Boolean = false, onTunnelEnter: () -> Unit = onSnake,
    windowReady: Boolean = true
) {
    var menu by remember { mutableStateOf(false) }
    var games by remember { mutableStateOf(false) }
    var habitatBusy by remember { mutableStateOf(false) }
    var exploring by remember { mutableStateOf(false) }
    var petGesture by remember { mutableStateOf(0) }
    var petting by remember { mutableStateOf(false) }
    val appContext = LocalContext.current.applicationContext
    val ambientStore = remember(appContext) { MichiAmbientStore(appContext) }
    var ambient by remember(ambientStore) { mutableStateOf(ambientStore.read()) }
    var ambientDialog by remember { mutableStateOf(false) }
    var ambientSample by remember(appContext) { mutableStateOf(sampleMichiAmbient(appContext)) }
    fun updateAmbient(next: MichiAmbientSettings) { ambientStore.write(next); ambient = next }
    val personalityStore = remember(appContext, pet.ownerId, pet.personajeId, pet.birthMillis) { MichiPersonalityStore(appContext, pet) }
    var personality by remember(personalityStore) { mutableStateOf(personalityStore.read()) }
    var personalityDialog by remember(personalityStore) { mutableStateOf(false) }
    var emotion by remember(personalityStore) { mutableStateOf<MichiEmotion?>(null) }
    var initiativeSession by remember(personalityStore) { mutableStateOf(MichiInitiativeSession(android.os.SystemClock.elapsedRealtime())) }
    var lastInitiativeRead by remember(personalityStore) { mutableStateOf<Long?>(null) }
    var lastThoughtAt by remember(personalityStore) { mutableStateOf<Long?>(null) }
    fun updatePersonality(next: MichiPersonalitySettings) {
        personalityStore.write(next)
        personality = next
    }
    val routineStore = remember(appContext, pet.ownerId, pet.personajeId, pet.birthMillis) { MichiRoutineStore(appContext, pet) }
    var routine by remember(routineStore) { mutableStateOf(routineStore.read()) }
    var routineDialog by remember(routineStore) { mutableStateOf(false) }
    var memoryDialog by remember(routineStore) { mutableStateOf(false) }
    var chatDialog by remember(routineStore) { mutableStateOf(false) }
    var routineTime by remember(routineStore) { mutableStateOf(currentRoutineTime()) }
    var absence by remember(routineStore) { mutableStateOf(routine.absence(routineTime)) }
    fun updateRoutine(next: MichiRoutineState) { routineStore.write(next); routine = next }
    val lifecycle = (LocalContext.current.hostActivity() as? LifecycleOwner)?.lifecycle
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            foreground = lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    // No service or scheduled work: checkpoints only during a visible session.
    LaunchedEffect(routineStore, foreground, routine.enabled) {
        if (!foreground || !routine.enabled) return@LaunchedEffect
        routine = routineStore.read()
        routineTime = currentRoutineTime()
        absence = routine.absence(routineTime)
        while (true) {
            routineTime = currentRoutineTime()
            updateRoutine(routine.checkpoint(routineTime))
            kotlinx.coroutines.delay(60_000L)
        }
    }
    DisposableEffect(routineStore, foreground) {
        onDispose { if (foreground) routineStore.checkpointOnExit() }
    }
    val ambientVisible = foreground && windowReady && !externalOverlay && !snakeOpen && !hangmanOpen &&
        !menu && !games && !personalityDialog && !routineDialog && !memoryDialog && !chatDialog && !ambientDialog
    LaunchedEffect(ambientVisible) {
        if (!ambientVisible) return@LaunchedEffect
        while (true) {
            ambientSample = sampleMichiAmbient(appContext)
            kotlinx.coroutines.delay(15_000L)
        }
    }
    val ambientMotion = MichiAmbientPolicy.running(ambientVisible, ambient.motion, ambientSample.systemMotion, ambientSample.batterySaver)
    val available = foreground && windowReady && !externalOverlay && !memoryDialog && !chatDialog && !ambientDialog && !pet.isCorrupted && ui.activeAnimation == null && !snakeOpen && !hangmanOpen
    val awake = available && !pet.isSleeping
    var habitRevision by remember(personalityStore) { mutableIntStateOf(0) }
    val habitsAllowed = awake && personality.learning && personality.autonomy && !menu && !games && !personalityDialog && !routineDialog
    // Read only on relevant state changes or after a committed care. No per-frame history access.
    var habits by remember(personalityStore, habitsAllowed, habitRevision) { mutableStateOf(MichiHabitSummary()) }
    LaunchedEffect(personalityStore, habitsAllowed, habitRevision) {
        if (habitsAllowed) {
            val memory = vm.michiMemory(pet)
            habits = MichiHabits.summarize(memory, System.currentTimeMillis(), java.time.ZoneId.systemDefault())
        }
    }
    val feed = awake && ui.cooldownAlimentarSecs == 0 && pet.hunger < PetBalance.FULL_THRESHOLD
    val play = awake && pet.canPlay() && ui.cooldownJugarSecs == 0
    val drink = awake && pet.hydration < PetBalance.HYDRATED_THRESHOLD
    val analyze = awake && pet.hygiene < 95 && ui.cooldownLimpiarSecs == 0
    val sleep = available && (pet.isSleeping || pet.energy < PetBalance.NOT_SLEEPY_THRESHOLD)
    val heal = awake && pet.isSick && pet.medicinas > 0
    val free = !habitatBusy
    // One optional proposal per mounted identity. No persistence, notification or automatic launch.
    var proposal by remember(personalityStore) { mutableStateOf<MichiSuggestion?>(null) }
    var proposalUsed by remember(personalityStore) { mutableStateOf(false) }
    var suggestionIdle by remember(personalityStore) { mutableStateOf(false) }
    val proposalEligible = MichiSuggestionPolicy.eligible(
        MichiNeeds(pet.hunger, pet.hydration, pet.energy, pet.happiness, pet.hygiene, pet.health, pet.isSick),
        personality.suggestions && personality.autonomy, awake,
        free && !petting && !menu && !games && !personalityDialog && !routineDialog && !memoryDialog && !chatDialog && !ambientDialog,
        feed, analyze)
    val latestProposalEligible by rememberUpdatedState(proposalEligible)
    val latestSuggestionIdle by rememberUpdatedState(suggestionIdle)
    val latestFeed by rememberUpdatedState(feed)
    val latestAnalyze by rememberUpdatedState(analyze)
    val latestSuggestionThought by rememberUpdatedState(lastThoughtAt)
    val latestSuggestionLearning by rememberUpdatedState(personality.learning)
    val latestSuggestionStyle by rememberUpdatedState(pet.brainStyle())
    LaunchedEffect(personalityStore, proposalEligible, proposalUsed) {
        if (!proposalEligible || proposalUsed) return@LaunchedEffect
        val start = android.os.SystemClock.elapsedRealtime()
        kotlinx.coroutines.delay(MichiSuggestionPolicy.WAIT_MS)
        // Bounded search for a free moment; no timer or queries outside the visible habitat.
        repeat(15) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (MichiSuggestionPolicy.ready(start, now, latestSuggestionIdle, latestProposalEligible, latestSuggestionThought)) {
                val memory = if (latestSuggestionLearning) vm.michiInitiativeMemory(pet) else null
                val current = android.os.SystemClock.elapsedRealtime()
                if (!MichiSuggestionPolicy.ready(start, current, latestSuggestionIdle, latestProposalEligible, latestSuggestionThought)) return@LaunchedEffect
                val evidence = memory?.takeIf { latestSuggestionLearning }
                val habitual = MichiHabits.summarize(evidence, System.currentTimeMillis(), java.time.ZoneId.systemDefault()).game?.value
                val game = MichiSuggestionPolicy.choose(latestFeed, latestAnalyze,
                    evidence?.favorite, habitual, latestSuggestionStyle)
                if (game != null && vm.canUseMichiSuggestion(pet, game)) {
                    proposal = MichiSuggestion(game, current)
                    proposalUsed = true
                }
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(2_000L)
        }
    }
    LaunchedEffect(proposal, proposalEligible, suggestionIdle, feed, analyze) {
        val current = proposal ?: return@LaunchedEffect
        val now = android.os.SystemClock.elapsedRealtime()
        if (MichiSuggestionPolicy.valid(current, now, proposalEligible, suggestionIdle, feed, analyze)) {
            kotlinx.coroutines.delay(MichiSuggestionPolicy.TTL_MS - (now - current.shownAt))
        }
        if (proposal == current) proposal = null
    }
    val visibleProposal = proposal?.takeIf { MichiSuggestionPolicy.valid(it, android.os.SystemClock.elapsedRealtime(),
        proposalEligible, suggestionIdle, feed, analyze) }
    val initialRoom = remember(pet.ownerId) {
        if (pet.isSleeping) pet.habitatRestRoom.takeIf { it in setOf("sanctuary", "lounge", "arcade", "laboratory", "studio") } ?: "lounge" else "sanctuary"
    }
    val night = LocalCicloDia.current == CicloDia.NOCHE
    val panel = Color(0xE61B132B)
    val shape = RoundedCornerShape(18.dp)
    Box(modifier.fillMaxSize().background(Color(0xFF21182F))) {
        PixelHabitatBackground(
            habitat = initialRoom,
            sleeping = pet.isSleeping, canWake = available && !menu && !games && !personalityDialog && !routineDialog && !memoryDialog && !chatDialog && !ambientDialog,
            createCareTicket = { kind, room -> HabitatCareTicket.create(pet, kind, room) },
            onCareConfirm = { ticket ->
                val confirmed = vm.confirmHabitatCare(ticket)
                val kind = ticket.kind.preferenceObject()
                if (confirmed && kind != null && personality.learning && ticket.characterId == pet.personajeId && ticket.birthMillis == pet.birthMillis) {
                    val learned = personality.preferences.record(kind, ticket.id, System.currentTimeMillis())
                    if (learned != personality.preferences) updatePersonality(personality.copy(preferences = learned))
                }
                if (confirmed && kind != null && ticket.characterId == pet.personajeId && ticket.birthMillis == pet.birthMillis) {
                    val learned = routine.record(kind, ticket.id, currentRoutineTime())
                    if (learned != routine) updateRoutine(learned)
                }
                if (confirmed) habitRevision++
                confirmed
            },
            modifier = Modifier.fillMaxSize(), night = night, movable = awake && !menu && !games && !personalityDialog && !routineDialog && !memoryDialog && !chatDialog && !ambientDialog,
            animateEnvironment = ambientMotion,
            ambientMinute = ambientSample.minute, dynamicAmbientLight = ambient.dynamicLight,
            smoothAmbientLight = ambientMotion, ambientParticles = ambientMotion,
            audioSettings = ambient.audio, audioVisible = ambientVisible && !pet.isCorrupted, audioPetting = petting,
            snakeOpen = snakeOpen || !windowReady, onTunnelEnter = onTunnelEnter, onTerminalGame = onHangman,
            timedInteractions = true, careStage = pet.stage.name,
            autonomyEnabled = awake && !menu && !games && !petting && !personalityDialog && !routineDialog && !memoryDialog && !chatDialog && !ambientDialog && personality.autonomy && visibleProposal == null,
            brainStyle = pet.brainStyle(), brainPreferences = if (personality.learning) personality.preferences else MichiPreferences(),
            brainRoutine = routine,
            brainHabits = if (habitsAllowed) habits else MichiHabitSummary(),
            initiativeEnabled = personality.initiative && personality.thoughts != MichiThoughtFrequency.OFF,
            initiativeCandidate = { now ->
                if (!personality.initiative || !initiativeSession.permits(now) ||
                    lastInitiativeRead?.let { now < it || now - it < 60_000L } == true) null
                else {
                    lastInitiativeRead = now
                    vm.michiInitiativeMemory(pet)?.let { memory ->
                        initiativeSession.candidate(memory, System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime())
                    }
                }
            },
            onInitiativeShown = { comment, now ->
                val next = initiativeSession.shown(comment, now)
                val accepted = personality.initiative && personality.thoughts != MichiThoughtFrequency.OFF && next != initiativeSession
                if (accepted) initiativeSession = next
                accepted
            },
            thoughtFrequency = personality.thoughts, lastThoughtAt = lastThoughtAt,
            onThoughtShown = { lastThoughtAt = it }, onEmotion = { emotion = it },
            autonomyPauseToken = petGesture,
            onExploring = { exploring = it },
            onSuggestionIdle = { idle -> suggestionIdle = idle; if (!idle && proposal != null) proposal = null },
            brainNeeds = MichiNeeds(pet.hunger, pet.hydration, pet.energy, pet.happiness, pet.hygiene, pet.health, pet.isSick),
            canInteract = { id -> when (id) {
                "bowl", "snake_tunnel" -> feed && !snakeOpen
                "sun_food" -> feed && pet.chispas > 0
                "bed" -> sleep && !pet.isSleeping
                "scratch" -> play
                "fountain" -> drink
                "terminal" -> analyze
                "medical_station" -> heal
                else -> false
            } },
            onInteractionBusy = { habitatBusy = it },
            specialFoodAvailable = pet.chispas > 0,
            onPropAction = {}
        ) { facing, walk, action, frame ->
            PetView(pet = pet, mood = ui.mood, activeAnimation = ui.activeAnimation,
                onAnimationEnd = vm::clearAnimation, onTap = { if (awake && free && !menu && !games && !personalityDialog && !routineDialog && !memoryDialog && !chatDialog && !ambientDialog) vm.cuddle() },
                pettingEnabled = awake && free && !menu && !games && !personalityDialog && !routineDialog && !memoryDialog && !chatDialog && !ambientDialog,
                compactHabitatTouch = true, ambientMotion = ambientMotion,
                visualIntent = if (!awake || habitatBusy || petting) null else when {
                    pet.isSick || pet.hydration <= PetBalance.CRITICAL_THRESHOLD -> MichiVisualIntent.NEED
                    ui.mood == PetMood.CANSADO -> MichiVisualIntent.TIRED
                    emotion == MichiEmotion.NEED -> MichiVisualIntent.NEED
                    emotion == MichiEmotion.TIRED -> MichiVisualIntent.TIRED
                    emotion == MichiEmotion.CURIOUS -> MichiVisualIntent.CURIOUS
                    emotion == MichiEmotion.BORED -> MichiVisualIntent.BORED
                    emotion == MichiEmotion.JOY || ui.mood == PetMood.FELIZ -> MichiVisualIntent.JOY
                    else -> MichiVisualIntent.CALM
                },
                onPettingChanged = { active -> petting = active; if (active) petGesture++ },
                habitatFacing = facing, habitatWalkFrame = walk,
                habitatAction = action, habitatActionFrame = frame)
        }
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                .padding(8.dp).background(panel, shape)
                .pixelCorners(Color(0xFFB58AE7).copy(alpha = 0.25f)).padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(onClick = onExit, modifier = Modifier.semantics { contentDescription = "Volver a Areté" }) {
                PetIcons.Back(Modifier.size(22.dp), Color.White)
            }
            Column(Modifier.weight(1f)) {
                Text(pet.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Nv. ${pet.nivel} · ${pet.stage.displayName}", color = Color(0xFFD5C3ED), fontSize = 10.sp, maxLines = 1)
                PetThinBar(pet.experiencia / xpParaSubir(pet.nivel).toFloat(), Color(0xFFB58AE7))
                Text("${pet.experiencia} / ${xpParaSubir(pet.nivel)} XP", color = Color(0xFFD5C3ED), fontSize = 9.sp, maxLines = 1)
            }
            Row(Modifier.weight(2f), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                HudStat("Comida", pet.hunger, PetPalette.Hunger) { PetIcons.Feed(Modifier.size(15.dp), it) }
                HudStat("Energía", pet.energy, PetPalette.Energy) { PetIcons.Battery(Modifier.size(15.dp), it) }
                HudStat("Ánimo", pet.happiness, PetPalette.Mood) { PetIcons.Heart(Modifier.size(15.dp), it) }
                HudStat("Agua", pet.hydration, Color(0xFF70D7FF)) { PetIcons.Clean(Modifier.size(15.dp), it) }
                HudStat("Limpieza", pet.hygiene, PetPalette.Hygiene) { PetIcons.Spark(Modifier.size(15.dp), it) }
                HudStat("Salud", pet.health, PetPalette.Health) { PetIcons.Heal(Modifier.size(15.dp), it) }
            }
            Box {
                IconButton(onClick = { menu = true }, enabled = free, modifier = Modifier.semantics { contentDescription = "Menú de Michi" }) {
                    Text("☰", color = Color.White, fontSize = 24.sp)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.heightIn(max = 260.dp)) {
                    MichiMenuItem(onDismiss = { menu = false }, label = "Espacios", action = onSpaces)
                    MichiMenuItem(onDismiss = { menu = false }, label = "Progreso · ${pet.experiencia} / ${xpParaSubir(pet.nivel)} XP", action = onProgress)
                    MichiMenuItem(onDismiss = { menu = false }, label = "Renombrar", action = onRename)
                    MichiMenuItem(onDismiss = { menu = false }, label = "Estado público", action = onPublicStatus)
                    MichiMenuItem(onDismiss = { menu = false }, label = "Conversar con Michi", action = { chatDialog = true })
                    MichiMenuItem(onDismiss = { menu = false }, label = "Notas de Michi", action = onMessages)
                    MichiMenuItem(onDismiss = { menu = false }, label = "Personalidad y autonomía", action = { personalityDialog = true })
                    MichiMenuItem(onDismiss = { menu = false }, label = "Rutinas y hábitos", action = { routineDialog = true })
                    MichiMenuItem(onDismiss = { menu = false }, label = "Recuerdos", action = { memoryDialog = true })
                    MichiMenuItem(onDismiss = { menu = false }, label = "Ambiente, movimiento y sonido", action = { ambientDialog = true })
                    MichiMenuItem(onDismiss = { menu = false }, label = if (parcheActivo) "Desactivar Parche" else "Activar Parche", action = onParche)
                    MichiMenuItem(onDismiss = { menu = false }, label = "Recargar", action = vm::recargar)
                    MichiMenuItem(onDismiss = { menu = false }, label = "Volver a Areté", action = onExit)
                }
            }
        }
        val status = when {
            pet.isCorrupted -> "Fuera de línea"
            pet.isSleeping -> "Durmiendo"
            habitatBusy -> "Interactuando…"
            else -> ui.alertMessage ?: when {
                pet.isSick && pet.medicinas == 0 -> "Necesita una medicina de un amigo (Mapa)"
                pet.isSick -> "Estación médica · ${pet.medicinas} medicina(s)"
                pet.hydration <= PetBalance.CRITICAL_THRESHOLD -> "${pet.name} tiene sed"
                ui.mood != PetMood.NORMAL && ui.mood != PetMood.FELIZ -> ui.mood.label
                emotion != null -> emotion!!.label
                exploring -> "Explorando"
                else -> ui.mood.label
            }
        }
        Surface(
            modifier = Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = 8.dp, vertical = 8.dp),
            shape = RoundedCornerShape(18.dp),
            color = panel,
            contentColor = Color.White,
            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF9170C2))
        ) {
            Row(
                Modifier.pixelCorners(Color(0xFFB58AE7).copy(alpha = 0.30f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Cuidados de Michi", color = Color(0xFFD5C3ED), fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold)
                    Text(status, color = Color.White, fontSize = 12.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                }
                Box {
                    if (pet.isCorrupted) {
                        Button(onClick = vm::reboot) { Text("Reiniciar") }
                    } else {
                        FilledTonalButton(onClick = { games = true }, enabled = free && awake) {
                            PetIcons.Play(Modifier.size(18.dp), LocalContentColor.current)
                            Spacer(Modifier.width(8.dp)); Text("Minijuegos")
                        }
                        DropdownMenu(expanded = games, onDismissRequest = { games = false }) {
                            DropdownMenuItem(text = { Text("Snake · Alimentación activa") }, enabled = free && feed, onClick = { games = false; onSnake() })
                            DropdownMenuItem(text = { Text("Hangman · Desfragmentación") }, enabled = free && analyze, onClick = { games = false; onHangman() })
                        }
                    }
                }
            }
        }
        if (visibleProposal != null) {
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(bottom = 90.dp, start = 12.dp, end = 12.dp).widthIn(max = 280.dp),
                shape = shape, color = panel, contentColor = Color.White
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Actividad opcional: ${visibleProposal.game.label}", fontWeight = FontWeight.Medium, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { proposal = null }) { Text("Ahora no", color = Color(0xFFD5C3ED)) }
                        TextButton(onClick = {
                            val selected = proposal
                            proposal = null // consume before navigation; repeated taps cannot launch twice
                            if (selected == visibleProposal && MichiSuggestionPolicy.valid(visibleProposal,
                                    android.os.SystemClock.elapsedRealtime(), latestProposalEligible, latestSuggestionIdle,
                                    latestFeed, latestAnalyze) && vm.canUseMichiSuggestion(pet, visibleProposal.game)) {
                                if (visibleProposal.game == MichiSuggestedGame.SNAKE) onSnake() else onHangman()
                            }
                        }) { Text("Abrir", color = Color(0xFFE4D6FF)) }
                    }
                }
            }
        }
        if (ambientDialog) AlertDialog(onDismissRequest = { ambientDialog = false },
            title = { Text("Ambiente, movimiento y sonido") },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Luz según hora local", Modifier.weight(1f)); Switch(ambient.dynamicLight, { updateAmbient(ambient.copy(dynamicLight = it)) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Movimiento decorativo", Modifier.weight(1f)); Switch(ambient.motion, { updateAmbient(ambient.copy(motion = it)) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sonido del hábitat", Modifier.weight(1f)); Switch(ambient.audio.enabled, { updateAmbient(ambient.copy(audio = ambient.audio.copy(enabled = it))) })
                    }
                    Text("Ambiente · ${ambient.audio.ambience}%")
                    Slider(value = ambient.audio.ambience.toFloat(), onValueChange = { updateAmbient(ambient.copy(audio = ambient.audio.copy(ambience = it.toInt()))) },
                        valueRange = 0f..100f, enabled = ambient.audio.enabled)
                    Text("Efectos · ${ambient.audio.effects}%")
                    Slider(value = ambient.audio.effects.toFloat(), onValueChange = { updateAmbient(ambient.copy(audio = ambient.audio.copy(effects = it.toInt()))) },
                        valueRange = 0f..100f, enabled = ambient.audio.enabled)
                    Text("El sonido se detiene al salir, durante llamadas, en modo silencioso y con ahorro de batería.", style = MaterialTheme.typography.bodySmall)
                    Text("Los efectos decorativos se pausan con el ahorro de batería, las animaciones del sistema desactivadas o al salir del escenario. Los cuidados conservan sus animaciones.", style = MaterialTheme.typography.bodySmall)
                }
            }, confirmButton = { TextButton(onClick = { ambientDialog = false }) { Text("Cerrar") } })
        if (personalityDialog) AlertDialog(onDismissRequest = { personalityDialog = false },
            title = { Text(pet.temperamento.nombreVisible) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(pet.temperamento.descripcion, style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Autonomía", Modifier.weight(1f)); Switch(personality.autonomy, { updatePersonality(personality.copy(autonomy = it)) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Aprender preferencias", Modifier.weight(1f)); Switch(personality.learning, { updatePersonality(personality.copy(learning = it)) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Comentarios de recuerdos", Modifier.weight(1f)); Switch(personality.initiative, { updatePersonality(personality.copy(initiative = it)) })
                    }
                    Text("Hasta dos por entrada al hábitat. Solo recuerdos locales.", style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Propuestas de minijuegos", Modifier.weight(1f)); Switch(personality.suggestions,
                            { updatePersonality(personality.copy(suggestions = it)) })
                    }
                    Text("Una propuesta opcional por entrada; desaparece sin consecuencias.", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        val all = MichiThoughtFrequency.entries
                        updatePersonality(personality.copy(thoughts = all[(personality.thoughts.ordinal + 1) % all.size]))
                    }) { Text("Pensamientos: ${personality.thoughts.label}") }
                    TextButton(onClick = { updatePersonality(personality.copy(preferences = MichiPreferences(recentReceipts = personality.preferences.recentReceipts))) }) {
                        Text("Borrar preferencias aprendidas")
                    }
                }
            }, confirmButton = { TextButton(onClick = { personalityDialog = false }) { Text("Cerrar") } })
        if (routineDialog) MichiRoutineDialog(routine, routineTime, absence, pet.brainStyle().nocturnal,
            onChange = ::updateRoutine, onClose = { routineDialog = false })
        if (memoryDialog) MichiMemoryDialog(pet, vm, onClose = { memoryDialog = false })
        if (chatDialog) MichiChatDialog(pet, vm, routine.hint(currentRoutineTime(), pet.brainStyle().nocturnal)?.goal?.label,
            onClose = { chatDialog = false }, onNotes = { chatDialog = false; onMessages() })
        if (!windowReady && !externalOverlay) MichiRotationCover(Modifier.matchParentSize())
    }
}

@Composable
private fun HudStat(label: String, value: Int, tint: Color, icon: @Composable (Color) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.semantics { contentDescription = "$label: $value por ciento" }) {
        icon(tint)
        Text("$value%", fontSize = 11.sp, color = Color.White, maxLines = 1)
    }
}

@Composable
private fun MichiMenuItem(onDismiss: () -> Unit, label: String, enabled: Boolean = true, action: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, enabled = enabled, onClick = { onDismiss(); action() })
}
