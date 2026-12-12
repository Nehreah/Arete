package com.renea.arete_social.gui.tamagotchi

import androidx.compose.foundation.background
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
import com.renea.arete_social.feature.tamagotchi.logic.canPlay
import com.renea.arete_social.feature.tamagotchi.logic.xpParaSubir
import com.renea.arete_social.feature.tamagotchi.model.FoodType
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
    externalOverlay: Boolean = false, onTunnelEnter: () -> Unit = onSnake
) {
    var menu by remember { mutableStateOf(false) }
    var games by remember { mutableStateOf(false) }
    var habitatBusy by remember { mutableStateOf(false) }
    var exploring by remember { mutableStateOf(false) }
    var petGesture by remember { mutableStateOf(0) }
    var petting by remember { mutableStateOf(false) }
    val lifecycle = (LocalContext.current.hostActivity() as? LifecycleOwner)?.lifecycle
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            foreground = lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    val available = foreground && !externalOverlay && !pet.isCorrupted && ui.activeAnimation == null && !snakeOpen && !hangmanOpen
    val awake = available && !pet.isSleeping
    val feed = awake && ui.cooldownAlimentarSecs == 0 && pet.hunger < PetBalance.FULL_THRESHOLD
    val play = awake && pet.canPlay() && ui.cooldownJugarSecs == 0
    val drink = awake && pet.hydration < PetBalance.HYDRATED_THRESHOLD
    val analyze = awake && pet.hygiene < 95 && ui.cooldownLimpiarSecs == 0
    val sleep = available && (pet.isSleeping || pet.energy < PetBalance.NOT_SLEEPY_THRESHOLD)
    val heal = awake && pet.isSick && pet.medicinas > 0
    val free = !habitatBusy
    val initialRoom = remember(pet.ownerId) {
        if (pet.isSleeping) pet.habitatRestRoom.takeIf { it in setOf("sanctuary", "lounge", "arcade", "laboratory", "studio") } ?: "lounge" else "sanctuary"
    }
    val night = LocalCicloDia.current == CicloDia.NOCHE
    val panel = Color(0xE61B132B)
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.fillMaxSize().background(Color(0xFF21182F))) {
        PixelHabitatBackground(
            habitat = initialRoom,
            sleeping = pet.isSleeping, canWake = sleep && pet.isSleeping && !menu && !games,
            onBedSleep = vm::confirmHabitatSleep,
            modifier = Modifier.fillMaxSize(), night = night, movable = awake && !menu && !games,
            animateEnvironment = foreground && !externalOverlay && !snakeOpen && !hangmanOpen,
            snakeOpen = snakeOpen, onTunnelEnter = onTunnelEnter, onTerminalGame = onHangman,
            timedInteractions = true,
            autonomyEnabled = awake && !menu && !games && !petting,
            autonomyPauseToken = petGesture,
            onExploring = { exploring = it },
            thought = HabitatAutonomy.thought(pet.hunger, pet.hydration, pet.energy, pet.happiness, pet.hygiene, pet.isSick),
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
            onTimedAction = { id -> when (id) {
                "bowl" -> if (feed) vm.confirmHabitatFeed(FoodType.RACION_SOLAR) else false
                "sun_food" -> if (feed && pet.chispas > 0) vm.confirmHabitatFeed(FoodType.CHISPA_SOCIAL) else false
                "scratch" -> if (play) vm.confirmHabitatPlay() else false
                "fountain" -> if (drink) vm.confirmHabitatDrink() else false
                "terminal" -> if (analyze) vm.confirmHabitatAnalyze() else false
                "medical_station" -> if (heal) vm.confirmHabitatHeal() else false
                else -> false
            } },
            specialFoodAvailable = pet.chispas > 0,
            onPropAction = {}
        ) { facing, walk, action, frame ->
            PetView(pet = pet, mood = ui.mood, activeAnimation = ui.activeAnimation,
                onAnimationEnd = vm::clearAnimation, onTap = { if (awake && free && !menu && !games) vm.cuddle() },
                pettingEnabled = awake && free && !menu && !games,
                onPettingChanged = { active -> petting = active; if (active) petGesture++ },
                habitatFacing = facing, habitatWalkFrame = walk,
                habitatAction = action, habitatActionFrame = frame)
        }
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                .padding(8.dp).background(panel, shape).padding(horizontal = 4.dp, vertical = 2.dp),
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
                    MichiMenuItem(onDismiss = { menu = false }, label = "Notas de Michi", action = onMessages)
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
                exploring -> "Explorando"
                else -> ui.mood.label
            }
        }
        Text(status, color = Color.White, fontSize = 12.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(12.dp).widthIn(max = 260.dp).background(panel, shape).padding(8.dp))
        Box(Modifier.align(Alignment.BottomEnd)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(12.dp)) {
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
