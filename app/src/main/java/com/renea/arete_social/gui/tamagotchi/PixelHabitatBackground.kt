package com.renea.arete_social.gui.tamagotchi

import androidx.compose.foundation.layout.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.renea.arete_social.feature.tamagotchi.brain.*
import com.renea.arete_social.feature.tamagotchi.model.HabitatCareKind
import com.renea.arete_social.feature.tamagotchi.model.HabitatCareTicket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import kotlin.math.roundToInt

enum class HabitatFacing { NORTH, SOUTH, EAST, WEST }

private data class HabitatProp(val id: String, val frames: List<ImageBitmap>, val x: Int, val y: Int, val light: Color?, val frameMs: Int, val pulseMs: Int, val footprintWidth: Int, val preferVertical: Boolean) { val image get() = frames.first() }

private data class ArchitecturePiece(val id: String, val image: ImageBitmap, val x: Int, val y: Int)

private data class HabitatPortal(val target: String, val doorX: Int, val entry: HabitatCell)

private data class HabitatPropCatalogEntry(val id: String, val frames: List<ImageBitmap>, val light: Color?, val frameMs: Int, val pulseMs: Int, val footprintWidth: Int, val preferVertical: Boolean)

private data class HabitatMap(val atlas: ImageBitmap, val tile: Int, val columns: Int,
    val width: Int, val height: Int, val cells: IntArray, val collision: IntArray, val baseCollision: IntArray, val architectureCollision: IntArray,
    val props: List<HabitatProp>, val defaultProps: List<HabitatPropSpec>, val propCatalog: Map<String, HabitatPropCatalogEntry>,
    val dayTint: Color, val nightTint: Color, val architecture: List<ArchitecturePiece>, val portals: List<HabitatPortal>)

private fun parseTint(value: String): Color {
    require(value.matches(Regex("[0-9A-Fa-f]{6}")))
    return Color(0xFF000000L or value.toLong(16))
}

private class HabitatImages {
    private val cache = object : android.util.LruCache<String, ImageBitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }
    // Cache immutable source text, not a mutable JSONObject shared across IO coroutines.
    private var manifest: String? = null
    @Synchronized fun manifest(context: Context): String = manifest ?: context.assets
        .open("michi/habitats/maps.json").bufferedReader().use { it.readText() }.also { manifest = it }
    override fun toString() = "HabitatImages"
    @Synchronized fun get(context: Context, path: String): ImageBitmap {
        cache.get(path)?.let { return it }
        val image = context.assets.open(path).use { BitmapFactory.decodeStream(it) } ?: error("Imagen no disponible")
        return image.asImageBitmap().also { cache.put(path, it) }
    }
}

private fun loadHabitat(
    context: Context,
    name: String,
    images: HabitatImages,
    customProps: List<HabitatPropSpec>? = null,
    singleElevator: Boolean = true
): HabitatMap {
    val path = "michi/habitats/"
    val data = JSONObject(images.manifest(context))
    val map = data.getJSONObject("maps").getJSONObject(name)
    val tile = data.getInt("tileSize")
    val columns = data.getInt("columns")
    val count = data.getInt("tileCount")
    val w = map.getInt("width")
    val h = map.getInt("height")
    require(w in 1..128 && h in 1..128 && tile in 1..128 && columns > 0 && count > 0)
    val rows = map.getJSONArray("tiles")
    require(rows.length() == h)
    val cells = IntArray(w * h)
    for (y in 0 until h) {
        val row = rows.getJSONArray(y)
        require(row.length() == w)
        for (x in 0 until w) cells[y*w+x] = row.getInt(x).also { require(it in 0 until count) }
    }
    val bitmap = images.get(context, path + "atlas.png")
    val effectiveTile = (bitmap.width / columns).coerceAtLeast(tile)
    require(bitmap.width >= columns * effectiveTile && bitmap.height >= ((count + columns - 1) / columns) * effectiveTile)
    val collision = IntArray(w*h)
    val mask = map.getJSONArray("collision")
    require(mask.length() == h)
    for (y in 0 until h) {
        val row = mask.getJSONArray(y)
        require(row.length() == w)
        for (x in 0 until w) collision[y*w+x] = row.getInt(x).also { require(it in 0..1) }
    }
    val baseCollision = collision.copyOf()
    val library = data.getJSONObject("propLibrary")
    val propCatalog = mutableMapOf<String, HabitatPropCatalogEntry>()
    val libKeys = library.keys()
    while (libKeys.hasNext()) {
        val id = libKeys.next()
        val spec = library.getJSONObject(id)
        val frameCount = spec.getInt("frames").also { require(it in 1..12) }
        val frames = List(frameCount) { frame ->
            val suffix = if (frame == 0) "" else "_$frame"
            images.get(context, path + "props/" + id + suffix + ".png")
        }
        val light = spec.optString("light", "").takeIf { it.isNotEmpty() }?.let(::parseTint)
        val footprintWidth = spec.optInt("footprintWidth", 2).coerceIn(1, 2)
        propCatalog[id] = HabitatPropCatalogEntry(
            id = id,
            frames = frames,
            light = light,
            frameMs = spec.optInt("frameMs", 180).coerceIn(60, 2000),
            pulseMs = spec.optInt("pulseMs", 0).coerceIn(0, 10000),
            footprintWidth = footprintWidth,
            preferVertical = spec.optBoolean("preferVertical", false)
        )
    }
    val defaultProps = mutableListOf<HabitatPropSpec>()
    val objects = map.optJSONArray("props")
    if (objects != null) for (i in 0 until objects.length()) {
        val obj = objects.getJSONObject(i)
        val id = obj.getString("id")
        require(id.matches(Regex("[a-z_]+")))
        val x = obj.getInt("x"); val y = obj.getInt("y")
        require(x in 0 until w && y in 0 until h)
        defaultProps.add(HabitatPropSpec(id, x, y))
    }
    val effectiveSpecs = customProps ?: defaultProps
    val props = mutableListOf<HabitatProp>()
    for (specItem in effectiveSpecs) {
        val entry = propCatalog[specItem.id] ?: continue
        if (specItem.x !in 0 until w || specItem.y !in 0 until h || specItem.x + entry.footprintWidth > w) continue
        props.add(
            HabitatProp(
                id = entry.id,
                frames = entry.frames,
                x = specItem.x,
                y = specItem.y,
                light = entry.light,
                frameMs = entry.frameMs,
                pulseMs = entry.pulseMs,
                footprintWidth = entry.footprintWidth,
                preferVertical = entry.preferVertical
            )
        )
        for (cx in specItem.x until specItem.x + entry.footprintWidth) collision[specItem.y * w + cx] = 1
    }
    val architecture = mutableListOf<ArchitecturePiece>()
    val architectureCollision = IntArray(w * h)
    val allowed = data.getJSONArray("architectureLibrary")
    val ids = (0 until allowed.length()).map { allowed.getString(it) }.toSet()
    val architectureCache = mutableMapOf<String, ImageBitmap>()
    val pieces = map.optJSONArray("architecture")
    if (pieces != null) for (i in 0 until pieces.length()) {
        val piece = pieces.getJSONObject(i)
        val rawId = piece.getString("id")
        require(rawId in ids && rawId.matches(Regex("[a-z_]+")))
        val x = piece.getInt("x"); val y = piece.getInt("y")
        require(x >= 0 && x + 1 < w && y in 0 until h)
        val id = if (singleElevator && rawId == "door_closed" && x != 8) "wall_neon" else rawId
        val image = architectureCache.getOrPut(id) {
            images.get(context, path + "architecture/" + id + ".png")
        }
        architecture.add(ArchitecturePiece(id, image, x, y))
        collision[y*w+x] = 1; collision[y*w+x+1] = 1
        architectureCollision[y*w+x] = 1; architectureCollision[y*w+x+1] = 1
    }
    val lighting = map.optJSONObject("lighting")
    val links = map.getJSONArray("portals")
    val portals = if (singleElevator) {
        if (8 in 0 until w && 1 in 0 until h) collision[1 * w + 8] = 0
        listOf(HabitatPortal(target = name, doorX = 8, entry = HabitatCell(8, 1)))
    } else List(links.length()) { i ->
        val portal = links.getJSONObject(i)
        val target = portal.getString("target")
        require(data.getJSONObject("maps").has(target))
        val entry = HabitatCell(portal.getInt("x"), portal.getInt("y"))
        require(entry.x in 0 until w && entry.y in 0 until h && collision[entry.y*w+entry.x] == 0)
        HabitatPortal(target, portal.getInt("doorX"), entry)
    }
    return HabitatMap(bitmap, effectiveTile, columns, w, h, cells, collision, baseCollision, architectureCollision, props, defaultProps, propCatalog,
        parseTint(lighting?.optString("day", "FFFFFF") ?: "FFFFFF"),
        parseTint(lighting?.optString("night", "9298B9") ?: "9298B9"), architecture, portals)
}

private fun loadedDoorX(map: HabitatMap?, source: String): Int =
    map?.portals?.firstOrNull { it.target == source }?.doorX ?: -1

@Composable
internal fun PixelHabitatBackground(habitat: String, modifier: Modifier = Modifier,
    night: Boolean = false, movable: Boolean = true, onPropAction: (String) -> Unit = {},
    timedInteractions: Boolean = false, canInteract: (String) -> Boolean = { true },
    onInteractionBusy: (Boolean) -> Unit = {},
    createCareTicket: (HabitatCareKind, String) -> HabitatCareTicket? = { _, _ -> null },
    onCareConfirm: suspend (HabitatCareTicket) -> Boolean = { false },
    specialFoodAvailable: Boolean = true,
    snakeOpen: Boolean = false, onTunnelEnter: () -> Unit = {},
    onTerminalGame: () -> Unit = {},
    sleeping: Boolean = false, canWake: Boolean = false,
    autonomyEnabled: Boolean = false, autonomyPauseToken: Int = 0,
    onExploring: (Boolean) -> Unit = {}, brainNeeds: MichiNeeds? = null,
    brainStyle: MichiStyle? = null, brainPreferences: MichiPreferences = MichiPreferences(),
    brainRoutine: MichiRoutineState? = null,
    brainHabits: MichiHabitSummary = MichiHabitSummary(),
    initiativeEnabled: Boolean = false,
    initiativeCandidate: suspend (Long) -> MichiInitiativeComment? = { null },
    onInitiativeShown: (MichiInitiativeComment, Long) -> Boolean = { _, _ -> false },
    thoughtFrequency: MichiThoughtFrequency = MichiThoughtFrequency.NORMAL, lastThoughtAt: Long? = null,
    onThoughtShown: (Long) -> Unit = {}, onEmotion: (MichiEmotion?) -> Unit = {},
    animateEnvironment: Boolean = true,
    careStage: String? = null,
    ambientMinute: Int? = null, dynamicAmbientLight: Boolean = false,
    smoothAmbientLight: Boolean = true, ambientParticles: Boolean = false,
    onSuggestionIdle: (Boolean) -> Unit = {},
    audioSettings: MichiAudioSettings = MichiAudioSettings(), audioVisible: Boolean = false, audioPetting: Boolean = false,
    fullRoomView: Boolean = false,
    terminalCleanAvailable: Boolean = true,
    currentFurPalette: MichiFurPalette = MichiFurPalette.VIOLET,
    onSelectFurPalette: ((MichiFurPalette) -> Unit)? = null,
    rejectionReason: (String) -> String? = { null },
    editMode: Boolean = false,
    onExitEditMode: () -> Unit = {},
    customLayoutForRoom: (String) -> List<HabitatPropSpec>? = { null },
    onSaveLayout: (String, List<HabitatPropSpec>) -> Unit = { _, _ -> },
    onResetLayout: (String) -> Unit = {},
    content: @Composable (HabitatFacing, Int?, String?, Int) -> Unit) {
    val context = LocalContext.current.applicationContext
    val images = remember(context) { HabitatImages() }
    val positions = remember(habitat) { mutableMapOf<String, HabitatCell>() }
    var previousHabitat by remember(habitat) { mutableStateOf<String?>(null) }
    var activeHabitat by remember(habitat) { mutableStateOf(habitat) }
    val layoutRevision = HabitatLayoutBus.revision.intValue
    val transition = remember { Animatable(0f) }
    val doorOpening = remember { Animatable(0f) }
    var animatedDoorX by remember { mutableStateOf(-1) }
    var switching by remember { mutableStateOf(false) }
    var elevatorSelectorOpen by remember { mutableStateOf(false) }
    var pendingElevatorTarget by remember { mutableStateOf<String?>(null) }
    val prepared = remember { mutableMapOf<String, HabitatMap>() }
    val map by produceState<HabitatMap?>(null, context, activeHabitat, layoutRevision) {
        value = null
        val ready = prepared.remove(activeHabitat)
        value = ready ?: withContext(Dispatchers.IO) {
            try { loadHabitat(context, activeHabitat, images, customProps = customLayoutForRoom(activeHabitat), singleElevator = timedInteractions) } catch (_: java.io.IOException) { null }
            catch (_: org.json.JSONException) { null }
            catch (_: IllegalArgumentException) { null }
            catch (_: IllegalStateException) { null }
        }
    }
    val m = map
    if (m == null) { Box(modifier, contentAlignment = Alignment.Center) { if (switching) Canvas(Modifier.matchParentSize()) { drawRect(Color.Black) } else if (!timedInteractions || !sleeping) content(HabitatFacing.SOUTH, null, null, 0) }; return }
    LaunchedEffect(m) {
        if (switching) {
            transition.animateTo(0f, tween(220))
            doorOpening.animateTo(0f, tween(180))
            animatedDoorX = -1
            switching = false
        }
    }
    val targetDarkness = MichiAmbientPolicy.target(ambientMinute, dynamicAmbientLight, night, sleeping)
    val darkness by androidx.compose.animation.core.animateFloatAsState(targetDarkness,
        tween(if (smoothAmbientLight) 650 else 0))
    val tint = androidx.compose.ui.graphics.lerp(m.dayTint, m.nightTint, darkness)
    val nav = remember(m) { HabitatNavigation(m.width, m.height, m.collision) }
    val spawn = remember(m) { (0 until m.width*m.height).map { HabitatCell(it%m.width,it/m.width) }
        .filter { nav.walkable(it) }.minByOrNull { kotlin.math.abs(it.x-m.width/2)+kotlin.math.abs(it.y-m.height/2) } }
    if (spawn == null) { Box(modifier, contentAlignment = Alignment.Center) { content(HabitatFacing.SOUTH, null, null, 0) }; return }
    val savedBed = m.props.firstOrNull { it.id == "bed" }
    val sleepStart = remember(m, sleeping, timedInteractions) {
        if (timedInteractions && sleeping && savedBed != null)
            nav.approachBed(spawn, savedBed.x, savedBed.y, savedBed.footprintWidth)?.lastOrNull() else null
    }
    val start = sleepStart ?: positions[activeHabitat]?.takeIf { nav.walkable(it) }
        ?: m.portals.firstOrNull { previousHabitat != null && (timedInteractions || it.target == previousHabitat) }?.entry ?: spawn
    var position by remember(m) { mutableStateOf<HabitatCell>(start) }
    var destination by remember(m) { mutableStateOf<HabitatCell>(start) }
    val progress = remember(m) { Animatable(0f) }
    var facing by remember(m) { mutableStateOf(HabitatFacing.SOUTH) }
    var gait by remember(m) { mutableStateOf(0) }
    var next by remember(m) { mutableStateOf(start) }
    var pending by remember(m) { mutableStateOf<HabitatProp?>(null) }
    var pendingPortal by remember(m) { mutableStateOf<HabitatPortal?>(null) }
    var careTicket by remember(m) { mutableStateOf<HabitatCareTicket?>(null) }
    var bedTicket by remember(m) { mutableStateOf<HabitatCareTicket?>(null) }
    var wakeCareTicket by remember(m) { mutableStateOf<HabitatCareTicket?>(null) }
    var bedConfirming by remember(m) { mutableStateOf(false) }
    var bedAccepted by remember(m) { mutableStateOf(sleeping) }
    var contextAction by remember(m) { mutableStateOf<String?>(null) }
    var terminalChoice by remember(m) { mutableStateOf<HabitatProp?>(null) }
    var contextFrame by remember(m) { mutableStateOf(0) }
    var terminalProgress by remember(m) { mutableStateOf(0f) }
    var medicalProgress by remember(m) { mutableStateOf(0f) }
    var contextProp by remember(m) { mutableStateOf<HabitatProp?>(null) }
    var foodLevel by remember(m) { mutableStateOf(0) }
    var spentFood by remember(m) { mutableStateOf<HabitatProp?>(null) }
    val tunnelProgress = remember(m) { Animatable(0f) }
    var tunnelProp by remember(m) { mutableStateOf<HabitatProp?>(null) }
    var tunnelOpened by remember(m) { mutableStateOf(false) }
    var tunnelCancelled by remember(m) { mutableStateOf(false) }
    var bedProp by remember(m) { mutableStateOf(if (sleeping && sleepStart != null) savedBed else null) }
    var bedEntering by remember(m) { mutableStateOf(false) }
    var wakeSequence by remember(m) { mutableStateOf(if (sleeping && timedInteractions) HabitatWakeSequence.resting() else HabitatWakeSequence.awake()) }
    var wakeRequestId by remember(m) { mutableStateOf(0) }
    var wakeFrame by remember(m) { mutableStateOf(4) }
    val latestSleeping by rememberUpdatedState(sleeping)
    val bedProgress = remember(m) { Animatable(if (sleeping && sleepStart != null) 1f else 0f) }
    val ticketFactory by rememberUpdatedState(createCareTicket)
    val confirmCare by rememberUpdatedState(onCareConfirm)
    val wakeAllowed by rememberUpdatedState(canWake)
    val enterSnake by rememberUpdatedState(onTunnelEnter)
    val openTerminalGame by rememberUpdatedState(onTerminalGame)
    val foodReady = canInteract("bowl")
    LaunchedEffect(foodReady, spentFood) {
        if (foodReady && spentFood != null) {
            // Allow repository state to propagate before restoring food.
            kotlinx.coroutines.delay(500)
            spentFood = null
        }
    }
    val action by rememberUpdatedState(onPropAction)
    val allowed by rememberUpdatedState(canInteract)
    val movementAllowed by rememberUpdatedState(movable)
    val busyCallback by rememberUpdatedState(onInteractionBusy)
    var autonomousWalking by remember(m) { mutableStateOf(false) }
    var movementRevision by remember(m) { mutableStateOf(0) }
    var movementRunning by remember(m) { mutableStateOf(false) }
    var manualGesture by remember(m) { mutableStateOf(false) }
    var multiTouch by remember(m) { mutableStateOf(false) }
    var activeTouches by remember(m) { mutableStateOf(0) }
    val collision = remember(m) { MichiCollisionResolver(nav) }
    val manualController = remember(m) { MichiMovementController(collision) }
    var joystickActive by remember(m) { mutableStateOf(false) }
    var joystickVector by remember(m) { mutableStateOf(MichiPoint.ZERO) }
    var freePoint by remember(m) { mutableStateOf<MichiPoint?>(null) }
    var aligning by remember(m) { mutableStateOf(false) }
    var manualFrame by remember(m) { mutableStateOf<Int?>(null) }
    var manualCooldown by remember(m) { mutableStateOf(false) }
    fun renderedPoint(): MichiPoint {
        val base = freePoint ?: MichiPoint.center(position)
        return if (joystickActive || (freePoint != null && !aligning)) base
        else base.toward(MichiPoint.center(next), progress.value)
    }
    fun endJoystick() {
        joystickVector = MichiPoint.ZERO
        manualFrame = null
        joystickActive = false
    }
    // Retarget without cancelling Animatable mid-cell. The route loop reads the latest goal
    // at the end of each 140 ms step. A stationary object still needs an explicit wake-up.
    fun requestMovement(goal: HabitatCell) {
        destination = goal
        if (!movementRunning && (goal != position || pending != null || pendingPortal != null)) movementRevision++
    }
    val exploringCallback by rememberUpdatedState(onExploring)
    val latestAutonomy by rememberUpdatedState(autonomyEnabled)
    val latestNeeds by rememberUpdatedState(brainNeeds)
    val latestNight by rememberUpdatedState(night)
    val latestStyle by rememberUpdatedState(brainStyle)
    val latestPreferences by rememberUpdatedState(brainPreferences)
    val latestRoutine by rememberUpdatedState(brainRoutine)
    val latestHabits by rememberUpdatedState(brainHabits)
    val latestInitiative by rememberUpdatedState(initiativeEnabled)
    val initiativeReader by rememberUpdatedState(initiativeCandidate)
    val initiativeShown by rememberUpdatedState(onInitiativeShown)
    var followUpPending by remember(m) { mutableStateOf(false) }
    val latestFrequency by rememberUpdatedState(thoughtFrequency)
    val latestThought by rememberUpdatedState(lastThoughtAt)
    val thoughtCallback by rememberUpdatedState(onThoughtShown)
    val emotionCallback by rememberUpdatedState(onEmotion)
    var brainMemory by remember(m) { mutableStateOf(MichiBrainMemory()) }
    var brainDecision by remember(m) { mutableStateOf<MichiDecision?>(null) }
    var brainRevision by remember(m) { mutableStateOf(0) }
    var thoughtVisible by remember(m) { mutableStateOf<String?>(null) }
    fun interruptApproach() {
        followUpPending = false
        brainDecision = null
        emotionCallback(null)
        autonomousWalking = false
        pending = null
        pendingPortal = null
        thoughtVisible = null
        // Complete the current step rather than snapping to its origin.
        destination = if (movementRunning) next else position
    }
    fun wakeActive() = timedInteractions && (latestSleeping || wakeSequence.active)
    fun wakeInputAvailable() = wakeActive() && wakeAllowed && !bedEntering && !switching &&
        contextAction == null && terminalChoice == null && tunnelProp == null
    fun wakeFrom(candidate: HabitatCell? = null, allowNewRequest: Boolean = true) {
        if (!wakeInputAvailable()) return
        if (!wakeSequence.active && latestSleeping) wakeSequence = HabitatWakeSequence.resting()
        val wasResting = wakeSequence.phase == HabitatWakePhase.RESTING
        if (wasResting && !allowNewRequest) return
        wakeSequence = wakeSequence.request(candidate, nav, position)
        if (wasResting && wakeSequence.phase == HabitatWakePhase.REQUESTED) {
            interruptApproach()
            wakeCareTicket = ticketFactory(HabitatCareKind.WAKE, activeHabitat)
            if (wakeCareTicket == null) {
                wakeSequence = HabitatWakeSequence.resting()
            } else wakeRequestId++
        }
    }
    fun floorAvailable() = movementAllowed && !wakeActive() && !switching && contextAction == null &&
        terminalChoice == null && tunnelProp == null && bedProp == null && !bedEntering

    fun updateJoystick(vector: MichiPoint) {
        if (!floorAvailable() || multiTouch) { endJoystick(); return }
        if (!joystickActive && vector != MichiPoint.ZERO) {
            val current = renderedPoint()
            interruptApproach()
            freePoint = if (collision.valid(current)) current else MichiPoint.center(position)
            position = checkNotNull(freePoint).cell()
            next = position
            destination = position
            aligning = false
            joystickActive = true
            manualCooldown = true
            movementRevision++ // cancela el único ejecutor de rutas antes de entrar en modo manual
        }
        joystickVector = vector
        if (vector == MichiPoint.ZERO) manualFrame = null
    }
    var cameraAnchor by remember(m) { mutableStateOf(MichiPoint.center(start)) }
    LaunchedEffect(m, timedInteractions) {
        if (!timedInteractions) return@LaunchedEffect
        while (true) {
            snapshotFlow { MichiCameraFollow.needsFollow(cameraAnchor, renderedPoint()) }.first { it }
            var last = withFrameNanos { it }
            while (MichiCameraFollow.needsFollow(cameraAnchor, renderedPoint())) {
                val now = withFrameNanos { it }
                cameraAnchor = MichiCameraFollow.step(cameraAnchor, renderedPoint(), (now-last)/1_000_000_000f)
                last = now
            }
        }
    }
    LaunchedEffect(m, manualCooldown, joystickActive) {
        if (manualCooldown && !joystickActive) {
            kotlinx.coroutines.delay(900)
            manualCooldown = false
        }
    }
    fun stopExploration() {
        followUpPending = false
        brainDecision = null
        emotionCallback(null)
        if (autonomousWalking) {
            autonomousWalking = false
            destination = if (movementRunning) next else position
        }
        thoughtVisible = null
    }
    val busy = joystickActive || manualGesture || pending != null || pendingPortal != null || contextAction != null || terminalChoice != null || tunnelProp != null || switching || (!autonomousWalking && position != destination) || bedEntering || (wakeSequence.active && wakeSequence.phase != HabitatWakePhase.RESTING) || (bedProp != null && !sleeping)
    SideEffect { busyCallback(busy); exploringCallback(autonomousWalking) }
    DisposableEffect(m) { onDispose { busyCallback(false); exploringCallback(false); emotionCallback(null) } }
    LaunchedEffect(m, autonomyEnabled, movable, autonomyPauseToken) {
        // Opening menus, pausing or petting cancels only autonomous movement.
        stopExploration()
    }
    val suggestionIdleCallback by rememberUpdatedState(onSuggestionIdle)
    val idleForAutonomy = !manualCooldown && !joystickActive && !busy && !autonomousWalking && position == destination && !sleeping && bedProp == null && activeTouches == 0
    SideEffect { suggestionIdleCallback(idleForAutonomy && movable && !wakeActive() && !movementRunning && thoughtVisible == null) }
    DisposableEffect(m) { onDispose { suggestionIdleCallback(false) } }
    LaunchedEffect(m, autonomyEnabled, movable, idleForAutonomy, autonomyPauseToken, movementRevision, brainRevision) {
        if (!autonomyEnabled || !movable || !idleForAutonomy) return@LaunchedEffect
        fun ready() = latestAutonomy && floorAvailable() && !manualCooldown && !joystickActive && !manualGesture && activeTouches == 0 &&
            position == destination && pending == null && pendingPortal == null
        fun now() = android.os.SystemClock.elapsedRealtime()
        val random = kotlin.random.Random.Default
        // After a walk the effect restarts at the actual destination. Never activate the prop.
        var decision = brainDecision
        if (decision == null) {
            kotlinx.coroutines.delay(latestStyle?.idleDelay(random) ?: MichiBrain.idleDelay(random))
            if (!ready()) return@LaunchedEffect
            val needs = latestNeeds ?: return@LaunchedEffect
            val excluded = m.portals.map { it.entry }.toSet()
            val targets = nav.brainTargets(position, excluded,
                m.props.map { BrainProp(it.id, it.x, it.y, it.footprintWidth) })
            val lastShown = listOfNotNull(latestThought, brainMemory.lastThoughtAt).maxOrNull()
            decision = MichiBrain.decide(MichiPerception(needs, targets, true, latestNight, now(),
                latestStyle, latestPreferences, System.currentTimeMillis(), latestFrequency,
                latestRoutine?.hint(currentRoutineTime(), latestStyle?.nocturnal == true),
                when (latestHabits.byRoom[activeHabitat]?.value) {
                    MichiHabitActivity.FOOD -> MichiObject.BOWL
                    MichiHabitActivity.WATER -> MichiObject.FOUNTAIN
                    MichiHabitActivity.REST -> MichiObject.BED
                    MichiHabitActivity.SCRATCH -> MichiObject.SCRATCH
                    MichiHabitActivity.TERMINAL -> MichiObject.TERMINAL
                    null -> null
                }),
                brainMemory.copy(lastThoughtAt = lastShown), random)
            if (decision == null) { brainRevision++; return@LaunchedEffect }
            if (followUpPending) {
                followUpPending = false
                decision = MichiInitiative.followUp(decision, needs, targets, brainMemory.recent, latestStyle)
            }
            val goal = decision.target?.let { HabitatCell(it.x, it.y) }
            if (!MichiActionExecutor.permits(decision, now(), ready(), goal == null ||
                    (goal !in excluded && nav.route(position, goal).isNotEmpty()))) {
                brainRevision++; return@LaunchedEffect
            }
            brainDecision = decision
            emotionCallback(decision.emotion)
            if (goal != null && goal != position) {
                autonomousWalking = true
                requestMovement(goal)
                return@LaunchedEffect
            }
        }
        val arrived = decision.target?.let { HabitatCell(it.x, it.y) } ?: position
        if (!MichiActionExecutor.permits(decision, now(), ready(), arrived == position)) {
            brainDecision = null; emotionCallback(null); brainRevision++; return@LaunchedEffect
        }
        // Face the observed object, without setting pending/contextAction or issuing a ticket.
        val target = decision.target
        val objectX = target?.objectX
        val objectY = target?.objectY
        if (objectX != null && objectY != null) facing = when {
            objectY < position.y -> HabitatFacing.NORTH
            objectY > position.y -> HabitatFacing.SOUTH
            objectX < position.x -> HabitatFacing.WEST
            else -> HabitatFacing.EAST
        }
        fun mayShow(at: Long) = latestFrequency.permits(at, listOfNotNull(latestThought, brainMemory.lastThoughtAt).maxOrNull())
        val comment = if (latestInitiative && decision.reason == null && latestNeeds?.let(MichiInitiative::calm) == true && mayShow(now()))
            initiativeReader(now()) else null
        val showAt = now()
        if (!MichiActionExecutor.permits(decision, showAt, ready(), arrived == position)) {
            brainDecision = null; emotionCallback(null); brainRevision++; return@LaunchedEffect
        }
        val proactive = comment != null && latestInitiative && latestNeeds?.let(MichiInitiative::calm) == true &&
            mayShow(showAt) && initiativeShown(comment, showAt)
        val text = if (proactive) comment?.text else decision.thought
        val shown = text != null && mayShow(showAt)
        thoughtVisible = if (shown) text else null
        // Record a shown thought immediately, so interruption cannot spam the same message.
        if (shown) { brainMemory = brainMemory.copy(lastThoughtAt = showAt); thoughtCallback(showAt) }
        try { kotlinx.coroutines.delay(if (proactive) maxOf(3500L, decision.pauseMs) else decision.pauseMs) } finally { thoughtVisible = null }
        if (ready()) {
            brainMemory = brainMemory.completed(decision, now(), false)
            followUpPending = decision.action == MichiAction.EXPLORE
        }
        brainDecision = null
        emotionCallback(null)
        brainRevision++
    }
    LaunchedEffect(m, movable) { if (!movable) terminalChoice = null }
    var colorPickerOpen by remember { mutableStateOf(false) }
    LaunchedEffect(m, movable) { if (!movable) colorPickerOpen = false }
    LaunchedEffect(m, movable) { if (!movable) elevatorSelectorOpen = false }
    LaunchedEffect(pendingElevatorTarget) {
        val targetRoom = pendingElevatorTarget ?: return@LaunchedEffect
        switching = true
        try {
            val loaded = withContext(Dispatchers.IO) {
                loadHabitat(context, targetRoom, images, customProps = customLayoutForRoom(targetRoom))
            }
            animatedDoorX = 8
            doorOpening.animateTo(1f, tween(180))
            transition.animateTo(1f, tween(220))
            prepared[targetRoom] = loaded
            previousHabitat = activeHabitat
            animatedDoorX = 8
            activeHabitat = targetRoom
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            withContext(kotlinx.coroutines.NonCancellable) {
                transition.snapTo(0f)
                doorOpening.snapTo(0f)
                animatedDoorX = -1
                switching = false
            }
            throw cancelled
        } catch (_: Exception) {
            transition.snapTo(0f)
            doorOpening.snapTo(0f)
            animatedDoorX = -1
            switching = false
        } finally {
            pendingElevatorTarget = null
        }
    }
    if (elevatorSelectorOpen) {
        AlertDialog(
            onDismissRequest = { elevatorSelectorOpen = false },
            title = { Text("Ascensor del Hábitat") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HabitatRoomCatalog.rooms.forEach { room ->
                        val isCurrent = room.id == activeHabitat
                        androidx.compose.material3.Surface(
                            onClick = {
                                elevatorSelectorOpen = false
                                if (!isCurrent) {
                                    pendingElevatorTarget = room.id
                                }
                            },
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                            color = if (isCurrent) Color(0xFF1F3B4D) else Color(0xFF141821),
                            border = androidx.compose.foundation.BorderStroke(
                                width = if (isCurrent) 2.dp else 1.dp,
                                color = if (isCurrent) Color(0xFF00E5FF) else Color(0xFF2B3444)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(
                                    text = if (isCurrent) "${room.title} (Actual)" else room.title,
                                    color = Color.White
                                )
                                Text(
                                    text = room.subtitle,
                                    color = Color(0xFFB5C4D6),
                                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { elevatorSelectorOpen = false }) { Text("Cerrar") }
            }
        )
    }
    terminalChoice?.let { terminal ->
        AlertDialog(
            onDismissRequest = { terminalChoice = null },
            title = { Text("Computador de Michi") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Desinfectar automáticamente, desfragmentar jugando Hangman o cambiar el color de Michi.")
                    if (onSelectFurPalette != null) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = {
                                terminalChoice = null
                                colorPickerOpen = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Cambiar color (${currentFurPalette.label})") }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = terminalCleanAvailable,
                    onClick = {
                        terminalChoice = null
                        if (movementAllowed && allowed("terminal")) {
                            val ticket = ticketFactory(HabitatCareKind.CLEAN, activeHabitat)
                            if (ticket != null) {
                                careTicket = ticket
                                contextFrame = 0
                                terminalProgress = 0f
                                contextProp = terminal
                                contextAction = "terminal"
                            }
                        }
                    }
                ) { Text(if (terminalCleanAvailable) "Desinfectar" else "Limpia") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { terminalChoice = null }) { Text("Cancelar") }
                    TextButton(onClick = {
                        terminalChoice = null
                        if (movementAllowed && allowed("terminal")) openTerminalGame()
                    }) { Text(if (terminalCleanAvailable) "Hangman" else "Hangman (práctica)") }
                }
            }
        )
    }
    if (colorPickerOpen && onSelectFurPalette != null) {
        AlertDialog(
            onDismissRequest = { colorPickerOpen = false },
            title = { Text("Color de Michi") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MichiFurPalette.entries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { palette ->
                                val selected = palette == currentFurPalette
                                androidx.compose.material3.Surface(
                                    onClick = {
                                        onSelectFurPalette(palette)
                                        colorPickerOpen = false
                                    },
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                                    color = if (selected) Color(0xFF1F3B4D) else Color(0xFF141821),
                                    border = androidx.compose.foundation.BorderStroke(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) Color(0xFF00E5FF) else Color(0xFF2B3444)
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .background(Color(palette.swatchHex), androidx.compose.foundation.shape.CircleShape)
                                        )
                                        Text(palette.label, color = Color.White, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { colorPickerOpen = false }) { Text("Cerrar") }
            }
        )
    }
    LaunchedEffect(m, movable, movementRevision) {
        val ownRevision = movementRevision
        progress.snapTo(0f)
        next = position
        if (!movable) {
            endJoystick()
            autonomousWalking = false
            pending = null
            pendingPortal = null
            destination = position
            return@LaunchedEffect
        }
        if (timedInteractions && joystickActive) {
            var last: Long? = null
            try {
                while (joystickActive && floorAvailable() && !multiTouch) {
                    if (joystickVector == MichiPoint.ZERO) {
                        manualFrame = null
                        last = null
                        snapshotFlow { !joystickActive || !floorAvailable() || multiTouch || joystickVector != MichiPoint.ZERO }.first { it }
                        continue
                    }
                    val time = withFrameNanos { it }
                    val dt = last?.let { (time - it) / 1_000_000_000f } ?: 0f
                    last = time
                    if (!joystickActive || !floorAvailable() || multiTouch) break
                    val current = checkNotNull(freePoint)
                    val input = joystickVector
                    val motion = manualController.step(current, input, dt, MichiHeading.valueOf(facing.name))
                    freePoint = motion.point
                    val cell = motion.point.cell()
                    position = cell
                    next = cell
                    destination = cell
                    facing = HabitatFacing.valueOf(motion.heading.name)
                    manualFrame = motion.walkFrame
                    // Solo al avanzar hacia una entrada existente; nunca por un toque de suelo.
                    val portal = m.portals.firstOrNull { it.entry == cell && input.y < -.25f &&
                        kotlin.math.abs(motion.point.x - (it.entry.x + .5f)) < .32f && motion.point.y < it.entry.y + .36f }
                    if (portal != null) {
                        endJoystick()
                        pendingPortal = portal
                        requestMovement(portal.entry)
                        break
                    }
                    if (dt > 0f && motion.point == current) {
                        // Bloqueado: esperar un cambio de vector sin gastar frames.
                        last = null
                        snapshotFlow { !joystickActive || !floorAvailable() || multiTouch || joystickVector != input }.first { it }
                    }
                }
            } finally { manualFrame = null }
            if (!floorAvailable() || multiTouch) endJoystick()
            return@LaunchedEffect
        }
        gait = 0
        movementRunning = true
        try {
            // El joystick deja la posición exacta; solo una nueva ruta explícita o autónoma
            // necesita alinear la huella al centro de su celda, sin salto visible al soltar.
            if (freePoint != null && (position != destination || pending != null || pendingPortal != null)) {
                val from = checkNotNull(freePoint)
                val center = MichiPoint.center(position)
                if ((center - from).length > .001f) {
                    aligning = true
                    val dx = center.x - from.x; val dy = center.y - from.y
                    facing = if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                        if (dx > 0) HabitatFacing.EAST else HabitatFacing.WEST
                    } else if (dy > 0) HabitatFacing.SOUTH else HabitatFacing.NORTH
                    progress.animateTo(1f, tween(((center-from).length * 250).toInt().coerceAtLeast(40), easing = LinearEasing))
                    if (joystickActive || movementRevision != ownRevision) return@LaunchedEffect
                    aligning = false
                }
                freePoint = null
                progress.snapTo(0f)
            }
            val cursor = HabitatRouteCursor(nav)
            while (position != destination) {
                val step = cursor.next(position, destination)
                if (step == null) {
                    destination = position
                    pending = null
                    pendingPortal = null
                    break
                }
                facing = when {
                    step.x > position.x -> HabitatFacing.EAST
                    step.x < position.x -> HabitatFacing.WEST
                    step.y < position.y -> HabitatFacing.NORTH
                    else -> HabitatFacing.SOUTH
                }
                next = step
                progress.animateTo(1f, tween(140, easing = LinearEasing))
                if (joystickActive || movementRevision != ownRevision) return@LaunchedEffect
                position = step
                next = step
                gait = (gait + 2) % 4
                progress.snapTo(0f)
            }
        } finally {
            if (aligning) {
                freePoint = renderedPoint()
                aligning = false
            }
            movementRunning = false
        }
        autonomousWalking = false
        val portal = pendingPortal
        if (portal != null && position == destination) {
            if (timedInteractions) {
                pendingPortal = null
                elevatorSelectorOpen = true
                return@LaunchedEffect
            }
            switching = true
            try {
                val loaded = withContext(Dispatchers.IO) { loadHabitat(context, portal.target, images, customProps = customLayoutForRoom(portal.target), singleElevator = false) }
                animatedDoorX = portal.doorX
                doorOpening.animateTo(1f, tween(180))
                transition.animateTo(1f, tween(220))
                prepared[portal.target] = loaded
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                // La cancelación puede ocurrir después de oscurecer la pantalla.
                withContext(kotlinx.coroutines.NonCancellable) {
                    transition.snapTo(0f)
                    doorOpening.snapTo(0f)
                    animatedDoorX = -1
                    switching = false
                }
                throw cancelled
            } catch (_: Exception) {
                transition.snapTo(0f)
                doorOpening.snapTo(0f)
                animatedDoorX = -1
                switching = false
                pendingPortal = null
                return@LaunchedEffect
            }
            positions[activeHabitat] = position
            previousHabitat = activeHabitat
            animatedDoorX = loadedDoorX(prepared[portal.target], activeHabitat)
            pendingPortal = null
            activeHabitat = portal.target
            return@LaunchedEffect
        }
        val prop = pending
        if (prop != null && position == destination) {
            facing = when {
                position.y > prop.y -> HabitatFacing.NORTH
                position.y < prop.y -> HabitatFacing.SOUTH
                position.x < prop.x -> HabitatFacing.EAST
                position.x >= prop.x + prop.footprintWidth -> HabitatFacing.WEST
                else -> facing
            }
            pending = null
            if (timedInteractions) {
                foodLevel = 0
                if (!allowed(prop.id)) return@LaunchedEffect
                if (prop.id == "bed") {
                    val ticket = ticketFactory(HabitatCareKind.SLEEP, activeHabitat) ?: return@LaunchedEffect
                    bedTicket = ticket
                    bedAccepted = false
                    bedProp = prop
                    bedEntering = true
                } else if (prop.id == "snake_tunnel") {
                    tunnelCancelled = false
                    tunnelProp = prop
                } else if (prop.id == "terminal") {
                    terminalChoice = prop
                } else if (HabitatInteractionTimeline.forProp(prop.id) != null) {
                    val kind = HabitatCareKind.timed(prop.id) ?: return@LaunchedEffect
                    careTicket = ticketFactory(kind, activeHabitat) ?: return@LaunchedEffect
                    contextFrame = 0
                    contextProp = prop
                    contextAction = prop.id
                } else {
                    action(prop.id)
                }
                return@LaunchedEffect
            }
            if (prop.id in setOf("bowl", "fountain", "scratch", "terminal")) {
                contextFrame = 0
                contextProp = prop
                contextAction = prop.id
            }
            action(prop.id)
        }
    }
    LaunchedEffect(m, contextAction, if (timedInteractions) movable else true, timedInteractions) {
        val id = contextAction ?: return@LaunchedEffect
        val ticket = careTicket
        val prop = contextProp
        try {
            if (timedInteractions && (!movable || ticket == null)) return@LaunchedEffect
            val timeline = if (timedInteractions) HabitatInteractionTimeline.forProp(id) else null
            val frames = timeline?.frames ?: (0..7).toList()
            for ((index, frame) in frames.withIndex()) {
                if (timedInteractions && (!movementAllowed || !allowed(id))) return@LaunchedEffect
                contextFrame = frame
                if (timeline != null && id == "terminal") terminalProgress = index.toFloat() / frames.lastIndex.coerceAtLeast(1)
                if (timeline != null && id == "medical_station") medicalProgress = ((index - 2).toFloat() / (frames.size - 5).coerceAtLeast(1)).coerceIn(0f, 1f)
                if (timeline != null && id in setOf("bowl", "sun_food")) foodLevel = timeline.foodLevel(index)
                kotlinx.coroutines.delay(timeline?.frameMs ?: 110L)
            }
            if (timeline != null && ticket != null && movementAllowed && allowed(id)) {
                if (confirmCare(ticket) && id in setOf("bowl", "sun_food")) spentFood = prop
            }
        } finally {
            // Incluye cancelación por overlay, cambio de habitación, fondo o salida.
            if (careTicket == ticket && contextAction == id) {
                contextAction = null
                contextProp = null
                careTicket = null
                contextFrame = 0
                foodLevel = 0
                terminalProgress = 0f
                medicalProgress = 0f
            }
        }
    }
    // Una interrupción durante la subida cancela la intención; después de enviar el
    // ticket, la confirmación termina y el estado persistido decide si sigue en cama.
    LaunchedEffect(m, movable) {
        if (!movable && bedEntering && !bedConfirming) bedEntering = false
    }
    LaunchedEffect(m, bedEntering) {
        if (!bedEntering) {
            if (bedProp != null && !bedAccepted && !latestSleeping && !wakeSequence.active) {
                bedProgress.animateTo(0f, tween(BedMotion.EXIT_MS))
                facing = HabitatFacing.SOUTH
                bedProp = null
            }
            return@LaunchedEffect
        }
        val ticket = bedTicket
        try {
            bedProgress.animateTo(1f, tween(BedMotion.ENTRY_MS))
            if (ticket != null && movementAllowed && allowed("bed")) {
                bedConfirming = true
                val confirmed = confirmCare(ticket)
                bedAccepted = confirmed
                if (!confirmed) {
                    bedProgress.animateTo(0f, tween(BedMotion.EXIT_MS))
                    facing = HabitatFacing.SOUTH
                    bedProp = null
                }
            } else {
                bedProgress.animateTo(0f, tween(BedMotion.EXIT_MS))
                facing = HabitatFacing.SOUTH
                bedProp = null
            }
        } finally {
            bedConfirming = false
            bedTicket = null
            bedEntering = false
        }
    }
    // Una solicitud por intención. No se reinicia al actualizar el destino del dedo.
    val wakeTicket = wakeRequestId
    LaunchedEffect(m, wakeTicket) {
        if (wakeTicket == 0 || wakeSequence.phase != HabitatWakePhase.REQUESTED) return@LaunchedEffect
        val ticket = wakeCareTicket
        val confirmed = ticket != null && wakeAllowed && confirmCare(ticket)
        wakeCareTicket = null
        // Si el tick automático ya inició la salida, una respuesta tardía no la revierte.
        wakeSequence = if (!latestSleeping) wakeSequence.observeAwake() else wakeSequence.confirmation(confirmed)
    }
    LaunchedEffect(m, canWake) {
        if (!canWake) wakeSequence = wakeSequence.clearGoal()
    }
    LaunchedEffect(m, sleeping) {
        if (!timedInteractions) return@LaunchedEffect
        if (sleeping) {
            bedAccepted = true
            if (!wakeSequence.active || wakeSequence.showingWakePose) wakeSequence = HabitatWakeSequence.resting()
            if (bedProp == null && sleepStart != null && savedBed != null) {
                endJoystick()
                freePoint = null
                aligning = false
                position = sleepStart
                destination = sleepStart
                next = sleepStart
                bedProp = savedBed
            }
            if (bedProp != null) bedProgress.snapTo(1f)
        } else if (wakeSequence.active) {
            // El repositorio (manual o energía completa) confirma el despertar antes de animar.
            wakeFrame = 4
            wakeSequence = wakeSequence.observeAwake()
            facing = HabitatFacing.SOUTH
            for (frame in 3 downTo 0) {
                kotlinx.coroutines.delay(BedMotion.WAKE_POSE_MS / 4)
                wakeFrame = frame
            }
            wakeSequence = wakeSequence.startExit()
            if (bedProp != null) bedProgress.animateTo(0f, tween(BedMotion.EXIT_MS))
            bedProp = null
            bedAccepted = false
            val goal = wakeSequence.finishGoal(nav, position, movementAllowed && wakeAllowed)
            wakeSequence = HabitatWakeSequence.awake()
            if (goal != null) requestMovement(goal)
        }
    }
    // Separate from care timelines: entering a tunnel never applies a feeding reward.
    LaunchedEffect(m, tunnelProp, movable) {
        if (tunnelProp == null || tunnelOpened) return@LaunchedEffect
        if (!movable) tunnelCancelled = true
        if (tunnelCancelled) {
            tunnelProgress.animateTo(0f, tween(TunnelMotion.EXIT_MS, easing = LinearEasing))
            tunnelProp = null
            return@LaunchedEffect
        }
        tunnelProgress.snapTo(0f)
        tunnelProgress.animateTo(1f, tween(TunnelMotion.ENTRY_MS, easing = LinearEasing))
        if (movementAllowed && allowed("snake_tunnel")) {
            tunnelOpened = true
            enterSnake()
        } else {
            tunnelProgress.animateTo(0f, tween(TunnelMotion.EXIT_MS, easing = LinearEasing))
            tunnelProp = null
        }
    }
    LaunchedEffect(m, snakeOpen, tunnelOpened) {
        if (tunnelOpened && !snakeOpen) {
            tunnelProgress.animateTo(0f, tween(TunnelMotion.EXIT_MS, easing = LinearEasing))
            tunnelOpened = false
            tunnelProp = null
        }
    }
    var animationTick by remember(m) { mutableStateOf(0) }
    val decorativeMotion = animateEnvironment && terminalChoice == null
    val ambientStep = if (timedInteractions) MichiAmbientPolicy.TICK_MS else 60L
    LaunchedEffect(m, decorativeMotion, ambientParticles) {
        if (decorativeMotion && (ambientParticles || m.props.any { it.frames.size > 1 || it.pulseMs > 0 })) while (true) {
            kotlinx.coroutines.delay(ambientStep)
            animationTick = MichiAmbientPolicy.nextTick(animationTick)
        }
    }
    BoxWithConstraints(modifier.clipToBounds().pointerInput(m, timedInteractions) {
        if (timedInteractions) awaitPointerEventScope {
            try { while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val before = event.changes.count { it.previousPressed }
                val after = event.changes.count { it.pressed }
                activeTouches = after
                if (before == 0 && after > 0) stopExploration()
                if (before == 0 && after == 1) multiTouch = false
                if (after > 1 || (before > 0 && event.changes.any { it.pressed && !it.previousPressed })) multiTouch = true
                if (after == 0 || multiTouch) endJoystick()
                // Mantener el latch hasta el próximo primer dedo: un último UP no es toque.
            } } finally { activeTouches = 0; endJoystick() }
        }
    }) {
        val viewW = minOf(12f, m.width.toFloat())
        val viewH = minOf(m.height.toFloat(), viewW * maxHeight.value / maxWidth.value.coerceAtLeast(1f)).coerceAtLeast(1f)
        val world = renderedPoint()
        val px = world.x - .5f
        val py = world.y - .5f
        val cameraCenter = if (timedInteractions) cameraAnchor else world
        val camera = when {
            fullRoomView || editMode -> HabitatCamera.fitRoom(m.width, m.height)
            timedInteractions && maxWidth.value > maxHeight.value && maxHeight.value > 0f ->
                HabitatCamera.immersive(cameraCenter.x, cameraCenter.y, m.width, m.height, maxWidth.value, maxHeight.value)
            else -> HabitatCamera((cameraCenter.x-viewW/2).coerceIn(0f,m.width-viewW),
                (cameraCenter.y-viewH/2).coerceIn(0f,m.height-viewH), viewW, viewH)
        }
        val scale = minOf(maxWidth.value / camera.width, maxHeight.value / camera.height)
        val ox = (maxWidth.value-camera.width*scale)/2f-camera.x*scale
        val oy = (maxHeight.value-camera.height*scale)/2f-camera.y*scale
        val density = LocalDensity.current.density
        val tapTransform by rememberUpdatedState(HabitatTouchTransform(scale, ox, oy, density))
        var draftSpecs by remember(m, editMode) {
            mutableStateOf(m.props.map { HabitatPropSpec(it.id, it.x, it.y) })
        }
        val undoStack = remember(m, editMode) { mutableStateListOf<List<HabitatPropSpec>>() }
        var selectedDraftIndex by remember(m, editMode) { mutableStateOf<Int?>(null) }
        var addPropDialogOpen by remember(m, editMode) { mutableStateOf(false) }
        var editorFeedback by remember(m, editMode) { mutableStateOf<String?>(null) }
        val requiredFunctional = remember(m) {
            m.defaultProps.map { it.id }.filter { it in HabitatLayoutPolicy.functionalIds }.toSet()
        }
        fun validateDraft(candidate: List<HabitatPropSpec>): HabitatValidationResult =
            HabitatLayoutValidator.validate(
                width = m.width,
                height = m.height,
                baseCollision = m.baseCollision,
                architectureCollision = m.architectureCollision,
                entryCell = HabitatCell(8, 1),
                requiredFunctionalIds = requiredFunctional,
                proposedProps = candidate,
                footprintOf = { id -> m.propCatalog[id]?.footprintWidth ?: 2 },
                preferVerticalOf = { id -> m.propCatalog[id]?.preferVertical ?: false },
                defaultProps = m.defaultProps.toSet()
            )
        fun commitDraft(candidate: List<HabitatPropSpec>, selectIdx: Int? = selectedDraftIndex): Boolean {
            val res = validateDraft(candidate)
            if (!res.valid) {
                editorFeedback = res.reason
                return false
            }
            undoStack.add(draftSpecs)
            draftSpecs = candidate
            selectedDraftIndex = selectIdx
            editorFeedback = null
            return true
        }
        val latestEditMode by rememberUpdatedState(editMode)
        // Screen-space coordinates use the current camera and density, not the transform
        // captured at pointer-down. The floor owns a drag even if the finger crosses a prop.
        Canvas(Modifier.matchParentSize().pointerInput(m, movable, timedInteractions, editMode, maxWidth, maxHeight, density) {
            fun cell(tap: Offset) = tapTransform.cell(tap.x, tap.y, size.width, size.height)
            fun portalAtScreen(tap: Offset): HabitatPortal? {
                val (scale, ox, oy, density) = tapTransform
                val tx = tap.x / density
                val ty = tap.y / density
                return m.portals.firstOrNull { portal ->
                    val piece = m.architecture.firstOrNull { it.x == portal.doorX }
                    val left = ox + portal.doorX * scale
                    val right = ox + (portal.doorX + 2) * scale
                    val widthDp = (right - left).coerceAtLeast(1f)
                    val heightDp = if (piece != null) (widthDp * piece.image.height / piece.image.width).coerceAtLeast(1f) else scale * 2f
                    val baseline = oy + ((piece?.y ?: 0) + 2) * scale
                    val top = baseline - heightDp
                    val hitW = maxOf(widthDp, 48f)
                    val hitH = maxOf(heightDp, 48f)
                    val hitLeft = left - (hitW - widthDp) / 2f
                    val hitTop = top - (hitH - heightDp) / 2f
                    tx in hitLeft..(hitLeft + hitW) && ty in hitTop..(hitTop + hitH)
                }
            }
            fun tapFloor(tap: Offset, startedDuringWake: Boolean = false) {
                if (latestEditMode) {
                    val target = cell(tap) ?: return
                    val idx = selectedDraftIndex
                    if (idx != null && idx in draftSpecs.indices) {
                        val moved = draftSpecs.toMutableList()
                        moved[idx] = moved[idx].copy(x = target.x, y = target.y)
                        commitDraft(moved, idx)
                    }
                    return
                }
                if (startedDuringWake || wakeActive()) {
                    val target = cell(tap) ?: return
                    if (target.x in 0 until m.width && target.y in 0 until m.height) wakeFrom(if (timedInteractions) null else target)
                    return
                }
                if (!floorAvailable()) return
                val target = cell(tap)
                if (!timedInteractions) interruptApproach()
                val origin = if (movementRunning) next else position
                val door = portalAtScreen(tap) ?: m.portals.firstOrNull {
                    target != null && target.y == 0 && target.x in it.doorX..it.doorX+1
                }
                if (door != null && nav.route(origin, door.entry).isNotEmpty()) {
                    if (timedInteractions) interruptApproach()
                    pendingPortal = door
                    requestMovement(door.entry)
                } else if (!timedInteractions && target != null && nav.route(origin, target).isNotEmpty()) requestMovement(target)
            }
            if (editMode || !timedInteractions) {
                detectTapGestures { tapFloor(it) }
            } else {
                var joystick: InvisibleJoystick? = null
                var startedDuringWake = false
                var wakeAttempted = false
                detectHabitatGesture(
                    cancelled = { multiTouch || (!floorAvailable() && !wakeInputAvailable()) },
                    onStart = { down ->
                        startedDuringWake = wakeActive()
                        wakeAttempted = false
                        if (!floorAvailable() && !wakeInputAvailable()) false else {
                            manualGesture = true
                            joystick = InvisibleJoystick(MichiPoint(down.x, down.y), density)
                            if (!startedDuringWake) stopExploration()
                            true
                        }
                    },
                    onTap = { tapFloor(it, startedDuringWake) },
                    onDrag = { point, _, flush ->
                        if (flush) endJoystick() // UP no se convierte en un destino residual
                        else if (startedDuringWake) {
                            if (wakeInputAvailable() && !wakeAttempted) {
                                wakeFrom()
                                wakeAttempted = true
                            }
                        } else if (floorAvailable()) {
                            joystick?.let { updateJoystick(it.vector(MichiPoint(point.x, point.y))) }
                        }
                    },
                    onEnd = { endJoystick(); joystick = null; manualGesture = false },
                    dragSlopPx = 8f * density
                )
            }
        }) {
            for (y in 0 until m.height) for (x in 0 until m.width) {
                val left = ((ox+x*scale)*density).roundToInt()
                val top = ((oy+y*scale)*density).roundToInt()
                val right = ((ox+(x+1)*scale)*density).roundToInt()
                val bottom = ((oy+(y+1)*scale)*density).roundToInt()
                if (right <= 0 || bottom <= 0 || left >= size.width || top >= size.height || right <= left || bottom <= top) continue
                val id = m.cells[y*m.width+x]
                drawImage(m.atlas, srcOffset = IntOffset(id%m.columns*m.tile,id/m.columns*m.tile),
                    srcSize = IntSize(m.tile,m.tile), dstOffset = IntOffset(left,top),
                    dstSize = IntSize(right-left,bottom-top), filterQuality = FilterQuality.Medium,
                    colorFilter = ColorFilter.tint(tint, BlendMode.Modulate))
            }
            for (piece in m.architecture) {
                val left = ((ox+piece.x*scale)*density).roundToInt()
                val right = ((ox+(piece.x+2)*scale)*density).roundToInt()
                val height = ((right-left).toFloat()*piece.image.height/piece.image.width).roundToInt().coerceAtLeast(1)
                val baseline = ((oy+(piece.y+2)*scale)*density).roundToInt()
                val top = baseline-height
                if (right > 0 && left < size.width && top < size.height && top+height > 0 && right > left)
                    if (piece.id == "door_closed" && piece.x == animatedDoorX && doorOpening.value > 0f) {
                        val width = right-left
                        drawRect(Color(0xFF171327), Offset(left.toFloat(), top.toFloat()), Size(width.toFloat(), height.toFloat()))
                        val remaining = (width * (1f-doorOpening.value)).roundToInt()
                        if (remaining > 0) drawImage(piece.image,
                            srcOffset = IntOffset(0, 0),
                            srcSize = IntSize((piece.image.width * (1f-doorOpening.value)).roundToInt().coerceIn(1, piece.image.width), piece.image.height),
                            dstOffset = IntOffset(left,top), dstSize = IntSize(remaining,height),
                            filterQuality = FilterQuality.Medium, colorFilter = ColorFilter.tint(tint, BlendMode.Modulate))
                    } else drawImage(piece.image, dstOffset = IntOffset(left,top), dstSize = IntSize(right-left,height),
                        filterQuality = FilterQuality.Medium, colorFilter = ColorFilter.tint(tint, BlendMode.Modulate))
            }
            // Contact shadows belong to the floor, not to the depth-sorted sprites.
            val unit = scale * density
            for (prop in m.props) {
                val center = Offset((ox+(prop.x+prop.footprintWidth/2f)*scale)*density,
                    (oy+(prop.y+.92f)*scale)*density)
                drawOval(Color.Black.copy(alpha = .16f + .08f*darkness),
                    Offset(center.x-unit*.39f*prop.footprintWidth, center.y-unit*.16f), Size(unit*.78f*prop.footprintWidth, unit*.32f))
            }
            for (piece in m.architecture) {
                if (piece.id == "door_closed") continue
                drawRect(Color.Black.copy(alpha = .12f + .06f*darkness),
                    Offset((ox+piece.x*scale)*density, (oy+(piece.y+2f)*scale)*density),
                    Size(unit*2f, unit*.18f))
            }
            for (prop in m.props) {
                val light = prop.light ?: continue
                val center = Offset((ox+(prop.x+prop.footprintWidth/2f)*scale)*density, (oy+(prop.y+.7f)*scale)*density)
                val radius = (scale*density*2.2f).coerceAtLeast(1f)
                val pulse = if (!decorativeMotion) 1f else MichiAmbientPolicy.pulse(animationTick, ambientStep, prop.pulseMs, prop.x * 137L + prop.y * 79L)
                drawCircle(Brush.radialGradient(listOf(light.copy(alpha = (.08f + .24f*darkness)*pulse), light.copy(alpha = 0f)), center, radius), radius, center)
            }
        }
        if (ambientParticles && decorativeMotion && timedInteractions) {
            val decorativeProps = remember(m) { m.props.filter { it.id in setOf("plant", "tropical", "planter", "hologram", "server_a", "kiosk_a") }.take(6) }
            Canvas(Modifier.matchParentSize()) {
                val unit = scale * density
                val pixel = (unit / 24f).coerceAtLeast(1f)
                decorativeProps.forEachIndexed { index, prop ->
                    val mote = MichiAmbientPolicy.particle(animationTick, index)
                    val x = ((ox + (prop.x + mote.x * prop.footprintWidth) * scale) * density).roundToInt().toFloat()
                    val y = ((oy + (prop.y - mote.y) * scale) * density).roundToInt().toFloat()
                    val color = if (prop.id in setOf("plant", "tropical", "planter")) Color(0xFFE7D8A0) else Color(0xFF9DE5F4)
                    drawRect(color.copy(alpha = mote.alpha), Offset(x, y), Size(pixel, pixel))
                }
            }
        }
        val latestPosition by rememberUpdatedState(position)
        val latestNext by rememberUpdatedState(next)
        val latestMovementRunning by rememberUpdatedState(movementRunning)
        val latestFloorAvailable by rememberUpdatedState(::floorAvailable)
        val latestWakeActive by rememberUpdatedState(::wakeActive)
        val latestWakeInputAvailable by rememberUpdatedState(::wakeInputAvailable)
        val latestAllowed by rememberUpdatedState(allowed)
        val latestRejectionReason by rememberUpdatedState(rejectionReason)
        var rejectedBubble by remember(m) { mutableStateOf<Triple<HabitatProp, String, Long>?>(null) }
        LaunchedEffect(rejectedBubble?.third) {
            if (rejectedBubble != null) {
                kotlinx.coroutines.delay(2000L)
                rejectedBubble = null
            }
        }
        fun triggerRejection(prop: HabitatProp, reason: String?) {
            if (reason.isNullOrBlank()) return
            val now = System.currentTimeMillis()
            val prev = rejectedBubble
            if (prev != null && prev.first == prop && prev.second == reason && now - prev.third < 500L) return
            rejectedBubble = Triple(prop, reason, now)
        }
        val renderedProps = if (editMode) {
            draftSpecs.mapNotNull { spec ->
                m.propCatalog[spec.id]?.let { entry ->
                    HabitatProp(entry.id, entry.frames, spec.x, spec.y, entry.light, entry.frameMs, entry.pulseMs, entry.footprintWidth, entry.preferVertical)
                }
            }
        } else m.props
        for ((propIndex, prop) in renderedProps.withIndex()) {
            val isSelectedInEdit = editMode && propIndex == selectedDraftIndex
            val width = scale * prop.footprintWidth
            val height = width * prop.image.height / prop.image.width
            val hitWidth = maxOf(width, 48f)
            val hitHeight = maxOf(height, 48f)
            val propLeft = ox + (prop.x + prop.footprintWidth / 2f) * scale - width / 2f
            val propTop = oy + (prop.y + 1f) * scale - height
            val hitLeft = propLeft - (hitWidth - width) / 2f
            val hitTop = propTop - (hitHeight - height) / 2f
            Box(
                modifier = Modifier
                    .offset(x = hitLeft.dp, y = hitTop.dp)
                    .size(hitWidth.dp, hitHeight.dp)
                    .zIndex(prop.y + 1f)
                    .then(
                        if (isSelectedInEdit) {
                            Modifier.background(Color(0x3300E5FF), RoundedCornerShape(6.dp))
                        } else Modifier
                    )
                    .pointerInput(m, prop, propIndex, editMode, if (timedInteractions) true else movable, timedInteractions, density) {
                        var startedDuringWake = false
                        fun tapProp() {
                            if (latestEditMode) {
                                selectedDraftIndex = propIndex
                                editorFeedback = null
                                return
                            }
                            if (startedDuringWake || latestWakeActive()) {
                                wakeFrom()
                            } else if (latestFloorAvailable()) {
                                if ((timedInteractions || prop.id != "snake_tunnel") && (!timedInteractions || latestAllowed(prop.id))) {
                                    val origin = if (latestMovementRunning) latestNext else latestPosition
                                    val route = if (timedInteractions && prop.id in setOf("terminal", "bed", "medical_station"))
                                        nav.approachTerminal(origin, prop.x, prop.y, prop.footprintWidth)
                                    else nav.approach(origin, prop.x, prop.y, prop.footprintWidth,
                                        prop.preferVertical && !(timedInteractions && prop.id == "scratch"))
                                    if (route != null) {
                                        interruptApproach()
                                        pending = prop
                                        requestMovement(route.last())
                                    } else if (timedInteractions) {
                                        triggerRejection(prop, "No puedo llegar")
                                    }
                                } else if (timedInteractions) {
                                    triggerRejection(prop, latestRejectionReason(prop.id))
                                }
                            }
                        }
                        if (editMode) detectTapGestures { tapProp() }
                        else if (timedInteractions) detectHabitatGesture(
                            cancelled = { multiTouch },
                            onStart = {
                                startedDuringWake = latestWakeActive()
                                if (!latestFloorAvailable() && !latestWakeInputAvailable()) false else {
                                    manualGesture = true
                                    if (!startedDuringWake) stopExploration()
                                    true
                                }
                            },
                            onTap = { tapProp() },
                            onEnd = { manualGesture = false },
                            dragSlopPx = 24f * density
                        ) else detectTapGestures { tapProp() }
                    },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(width.dp, height.dp)) {
                val food = prop.id == "bowl" || prop.id == "sun_food"
                val index = if (timedInteractions && food) {
                    when {
                        prop.id == "sun_food" && !specialFoodAvailable -> 3
                        contextProp == prop && contextAction != null -> foodLevel
                        spentFood == prop -> 3
                        prop.id == "sun_food" -> 4 + if (decorativeMotion) ((animationTick * ambientStep / 240L) % 2).toInt() else 0
                        else -> 0
                    }.coerceIn(0, prop.frames.lastIndex)
                } else if (timedInteractions && prop.id == "fountain" && contextProp == prop && contextAction == "fountain") {
                    when (contextFrame) { 2 -> 1; 3 -> 3; 4 -> 5; 5 -> 2; else -> 0 }.coerceIn(0, prop.frames.lastIndex)
                } else if (timedInteractions && prop.id == "terminal" && contextProp == prop && contextAction == "terminal") {
                    CareVisualMotion.terminalPose(contextFrame).coerceIn(0, prop.frames.lastIndex)
                } else if (food || !decorativeMotion) 0 else MichiAmbientPolicy.frame(animationTick, ambientStep, prop.frameMs, prop.frames.size, prop.x + prop.y)
                val scratching = timedInteractions && prop.id == "scratch" && contextProp == prop && contextAction == "scratch"
                val scratch = ScratchContact.at(if (scratching) contextFrame else 0)
                val swayX = if (facing == HabitatFacing.EAST || facing == HabitatFacing.WEST) scratch.sway * size.width * .025f else 0f
                val swayY = if (facing == HabitatFacing.NORTH || facing == HabitatFacing.SOUTH) scratch.sway * size.height * .012f else 0f
                drawImage(prop.frames[index], dstOffset = IntOffset(swayX.roundToInt(), swayY.roundToInt()),
                    dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1),
                    size.height.roundToInt().coerceAtLeast(1)), filterQuality = FilterQuality.Medium,
                    colorFilter = ColorFilter.tint(if (prop.light != null) androidx.compose.ui.graphics.lerp(tint, Color.White, .25f) else tint, BlendMode.Modulate))
                if (scratching && scratch.fibers > 0) {
                    val pixel = (size.width / 48f).coerceAtLeast(1f)
                    val contact = when (facing) {
                        HabitatFacing.EAST -> Offset(size.width * .32f, size.height * .60f)
                        HabitatFacing.WEST -> Offset(size.width * .64f, size.height * .60f)
                        HabitatFacing.NORTH -> Offset(size.width * .50f, size.height * .70f)
                        HabitatFacing.SOUTH -> Offset(size.width * .50f, size.height * .40f)
                    }
                    for (i in 0 until scratch.fibers) {
                        val spread = (i - 1) * pixel * 3f
                        val lift = (i + 1) * pixel * (if (contextFrame % 2 == 0) 2f else 4f)
                        drawRect(Color(0xFFEAC18A).copy(alpha = .85f),
                            Offset(contact.x + spread, contact.y - lift), Size(pixel * 2f, pixel))
                    }
                }
                // Display within the existing monitor, no additional texture or reward logic.
                if (timedInteractions && prop.id == "terminal" && contextProp == prop && contextAction == "terminal" && CareVisualMotion.contact(contextFrame)) {
                    val pixel = (size.width / 120f).coerceAtLeast(1f)
                    val left = size.width * .27f
                    val top = size.height * .28f
                    val w = size.width * .34f
                    val ink = Color(0xFF64E9E8)
                    for (line in 0..2) {
                        val lineWidth = w * (.38f + ((line + contextFrame) % 4) * .14f)
                        drawRect(ink.copy(alpha = .8f), Offset(left, top + line * pixel * 4), Size(lineWidth, pixel * 2))
                    }
                    drawRect(Color(0xFF143A58), Offset(left, top + pixel * 14), Size(w, pixel * 3))
                    drawRect(Color(0xFF79F0A8), Offset(left, top + pixel * 14), Size(w * terminalProgress, pixel * 3))
                    // Digital noise fades as analysis advances; strictly decorative.
                    for (i in 0..3) {
                        val alpha = (1f - terminalProgress) * .8f
                        val x = left + w * ((i * 3 + contextFrame) % 11) / 11f
                        val y = top + pixel * (i + 1)
                        drawRect(Color(0xFFF47CB8).copy(alpha = alpha), Offset(x, y), Size(pixel, pixel))
                    }
                }
            }
        }
        }
        // Contact profile follows the selected prop, not just its action name.
        // Coordinates remain visual; collision and depth use the original cell.
        val contactProp = contextProp
        val contactWeight = if (timedInteractions && contactProp?.id == "scratch") ScratchContact.at(contextFrame).pressure else when (contextFrame) {
            1, 6 -> .5f
            in 2..5 -> 1f
            else -> 0f
        }
        val approach = if (contactProp != null) {
            when (contactProp.id) {
                "bowl", "sun_food" -> if (facing == HabitatFacing.NORTH || facing == HabitatFacing.SOUTH) .22f else .18f
                "fountain" -> if (facing == HabitatFacing.NORTH) .12f else if (facing == HabitatFacing.SOUTH) .16f else .14f
                "terminal" -> .14f
                "scratch" -> if (!timedInteractions) 0f else if (facing == HabitatFacing.EAST || facing == HabitatFacing.WEST) .19f else .15f
                else -> 0f
            } * contactWeight
        } else 0f
        val calibrated = if (timedInteractions && contactProp != null && careStage != null &&
            contactProp.id in setOf("bowl", "sun_food", "fountain")) CareVisualMotion.recipientOffset(
                careStage, facing.name, contactProp.id, contextFrame, px + .5f, py + 1f,
                contactProp.x.toFloat(), contactProp.y.toFloat(), contactProp.footprintWidth.toFloat(),
                contactProp.image.height.toFloat() / contactProp.image.width) else null
        val targetX = calibrated?.x ?: when (facing) { HabitatFacing.EAST -> approach; HabitatFacing.WEST -> -approach; else -> 0f }
        val targetY = calibrated?.y ?: when (facing) { HabitatFacing.SOUTH -> approach; HabitatFacing.NORTH -> -approach; else -> 0f }
        val contactX by androidx.compose.animation.core.animateFloatAsState(targetX, tween(100))
        val contactY by androidx.compose.animation.core.animateFloatAsState(targetY, tween(100))
        val petSize = (scale*3f).coerceAtLeast(1f)
        val tunnel = tunnelProp
        val motion = TunnelMotion.at(tunnelProgress.value)
        val travelX = if (tunnel == null) 0f else (tunnel.x + .5f - (px + .5f)) * motion.travel
        val travelY = if (tunnel == null) 0f else (tunnel.y + .5f - (py + .5f)) * motion.travel
        val medical = contextProp?.takeIf { timedInteractions && contextAction == "medical_station" }
        val medicalWeight = MedicalScan.platformWeight(contextFrame)
        val medicalX = if (medical == null) 0f else (medical.x + medical.footprintWidth / 2f - (px + .5f)) * medicalWeight
        val medicalY = if (medical == null) 0f else (medical.y + .72f - (py + 1f)) * medicalWeight
        val smoothMedicalX by androidx.compose.animation.core.animateFloatAsState(medicalX, tween(150))
        val smoothMedicalY by androidx.compose.animation.core.animateFloatAsState(medicalY, tween(150))
        val bed = bedProp
        // Keep the walk north-facing until the cat is on the cushion, then turn.
        // A failed/cancelled entry returns south-facing instead of walking backwards.
        val preparingBed = bed != null && !sleeping && !wakeSequence.active
        val bedPose = if (preparingBed) MichiBodyMotion.bedPose(bedProgress.value,
            bedProgress.targetValue == 0f && bedProgress.value > 0f) else null
        val bedFacing = when (bedPose?.direction) {
            MichiBodyMotion.Direction.NORTH -> HabitatFacing.NORTH
            MichiBodyMotion.Direction.EAST -> HabitatFacing.EAST
            MichiBodyMotion.Direction.SOUTH -> HabitatFacing.SOUTH
            null -> null
        }
        val bx = if (bed == null) px+.5f else BedMotion.anchor(px+.5f, bed.x+bed.footprintWidth/2f, bedProgress.value)
        val bedY = if (bed == null) py+1f else BedMotion.anchor(py+1f, bed.y+BedMotion.CUSHION_Y, bedProgress.value)
        val tunnelPose = TunnelSpritePose.at(tunnelProgress.value)
        Box(Modifier.offset(x = (ox+(bx+contactX+travelX+smoothMedicalX)*scale-petSize/2).dp,
            y = (oy+(bedY+contactY+travelY+smoothMedicalY)*scale-petSize*.633f).dp).size(petSize.dp)
            .zIndex(if (bed != null && bedProgress.value > .55f) bed.y+1.1f else if (tunnel != null && motion.travel > .60f) tunnel.y + .99f else py+1f+.001f), contentAlignment = Alignment.Center) {
            val leavingBed = wakeSequence.phase == HabitatWakePhase.EXITING && bed != null
            val pose = wakeSequence.phase == HabitatWakePhase.RISING
            val walkFrame = if (leavingBed) ((1f - bedProgress.value) * 8).toInt() % 4
                else if (bedPose != null) bedPose.walkFrame
                else if (joystickActive) manualFrame
                else if (aligning || next != position) (gait + if (progress.value >= .5f) 1 else 0) % 4 else null
            MichiHabitatAudio(audioSettings, audioVisible && timedInteractions && !switching && terminalChoice == null && tunnelProp == null,
                activeHabitat, targetDarkness >= .5f,
                MichiAudioFrame(walkFrame, if (pose) "bed_wake" else contextAction, if (pose) wakeFrame else contextFrame, audioPetting))
            // Mantener PetView compuesto para no reiniciar sus relojes.
            Box(Modifier.matchParentSize().graphicsLayer {
                alpha = if (tunnel == null) 1f else if (tunnelPose.segmented) 0f else tunnelPose.opacity
            }) {
                content(bedFacing ?: if (leavingBed || (bed != null && bedProgress.value > .55f)) HabitatFacing.SOUTH else facing, walkFrame,
                    if (pose) "bed_wake" else if (preparingBed) "bed_turn" else if (contextAction == "sun_food") "bowl" else contextAction,
                    if (pose) wakeFrame else contextFrame)
            }
            if (tunnel != null && tunnelPose.segmented) TunnelSprite(facing, tunnelPose, Modifier.matchParentSize())
            // Capturar solo el cuerpo visible, no el canvas transparente de tres casillas.
            if (timedInteractions && (sleeping || wakeSequence.active)) {
                BoxWithConstraints(Modifier.matchParentSize()) {
                    Box(Modifier.offset(x = maxWidth * .24f, y = maxHeight * .12f)
                        .size(width = maxWidth * .52f, height = maxHeight * .55f)
                        .pointerInput(m) {
                            detectHabitatGesture(cancelled = { multiTouch }, onStart = { wakeInputAvailable() },
                                onTap = { wakeFrom() })
                        })
                }
            }
            if (medical != null && MedicalScan.active(contextFrame)) {
                Canvas(Modifier.matchParentSize()) {
                    val pixel = (size.width / 64f).coerceAtLeast(1f)
                    val left = size.width * .26f
                    val right = size.width * .74f
                    val top = size.height * .23f
                    val bottom = size.height * .70f
                    val y = top + (bottom - top) * MedicalScan.beamPosition(medicalProgress)
                    drawRect(Color(0xFF53F8AC).copy(alpha = .15f), Offset(left, top), Size(right-left, bottom-top))
                    drawRect(Color(0xFF5EFFB2).copy(alpha = .35f), Offset(left, y-pixel*2), Size(right-left, pixel*5))
                    drawRect(Color(0xFFD5FFDF), Offset(left, y), Size(right-left, pixel))
                    for (i in 0..4) {
                        val x = left + (right-left) * ((i*3+contextFrame)%11)/11f
                        val dy = bottom - (bottom-top)*((i*2+contextFrame)%9)/9f
                        drawRect(Color(0xFF9DFFD0), Offset(x, dy), Size(pixel*2, pixel*2))
                    }
                }
            }
        }
        if (thoughtVisible != null && idleForAutonomy && autonomyEnabled) {
            Text(thoughtVisible.orEmpty(), color = Color.White,
                fontSize = 11.sp, maxLines = 3,
                modifier = Modifier.offset(x = (ox+(px+.5f)*scale-60f).dp,
                    y = (oy+py*scale-petSize*.55f).dp)
                    .width(120.dp).zIndex(900f)
                    .background(Color(0xE621172F), RoundedCornerShape(8.dp)).padding(4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        // Dibujar el borde delantero de la cama por encima de Michi, usando el asset original.
        if (bed != null && bedProgress.value > .55f) {
            val width = scale * bed.footprintWidth
            val height = width * bed.image.height / bed.image.width
            val cut = (bed.image.height * BedMotion.FRONT_FRACTION).roundToInt().coerceIn(0, bed.image.height - 1)
            val fraction = cut.toFloat() / bed.image.height
            Canvas(Modifier.offset(x = (ox+bed.x*scale).dp, y = (oy+(bed.y+1f)*scale-height+height*fraction).dp)
                .size(width.dp, (height*(1f-fraction)).dp).zIndex(bed.y+1.2f)
                .pointerInput(m, timedInteractions) { if (timedInteractions) detectHabitatGesture(cancelled = { multiTouch },
                    onStart = { wakeInputAvailable() }, onTap = { wakeFrom() }) }) {
                drawImage(bed.image, srcOffset = IntOffset(0, cut), srcSize = IntSize(bed.image.width, bed.image.height-cut),
                    dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.None, colorFilter = ColorFilter.tint(tint, BlendMode.Modulate))
            }
        }
        rejectedBubble?.let { (prop, text, _) ->
            val propW = scale * prop.footprintWidth
            val propH = propW * prop.image.height / prop.image.width
            val centerX = ox + (prop.x + prop.footprintWidth / 2f) * scale
            val topY = oy + (prop.y + 1f) * scale - propH
            val bubbleW = 148f
            val bx = (centerX - bubbleW / 2f).coerceIn(8f, (maxWidth.value - bubbleW - 8f).coerceAtLeast(8f))
            val by = (topY - 34f).coerceAtLeast(8f)
            Text(
                text = text,
                color = Color(0xFFF3E8FF),
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                maxLines = 2,
                modifier = Modifier
                    .offset(x = bx.dp, y = by.dp)
                    .width(bubbleW.dp)
                    .zIndex(905f)
                    .background(Color(0xEE1A1228), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
        if (editMode) {
            val selectedSpec = selectedDraftIndex?.let { draftSpecs.getOrNull(it) }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp)
                    .zIndex(950f)
                    .background(Color(0xEE10141D), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = editorFeedback ?: if (selectedSpec != null) {
                        "Seleccionado: ${HabitatLayoutPolicy.labelFor(selectedSpec.id)} · Toca el suelo para mover (${draftSpecs.size}/${HabitatLayoutPolicy.MAX_PROPS_PER_ROOM})"
                    } else {
                        "Editar hábitat · Toca un mueble para seleccionarlo (${draftSpecs.size}/${HabitatLayoutPolicy.MAX_PROPS_PER_ROOM})"
                    },
                    color = if (editorFeedback != null) Color(0xFFFFB4A9) else Color(0xFFE2E8F0),
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextButton(onClick = { addPropDialogOpen = true }, modifier = Modifier.weight(1f)) {
                        Text("Añadir", maxLines = 1)
                    }
                    TextButton(
                        enabled = selectedDraftIndex != null,
                        onClick = {
                            val idx = selectedDraftIndex ?: return@TextButton
                            if (idx in draftSpecs.indices) {
                                val nextList = draftSpecs.toMutableList().apply { removeAt(idx) }
                                if (commitDraft(nextList, null)) selectedDraftIndex = null
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Quitar", maxLines = 1) }
                    TextButton(
                        enabled = undoStack.isNotEmpty(),
                        onClick = {
                            if (undoStack.isNotEmpty()) {
                                draftSpecs = undoStack.removeAt(undoStack.lastIndex)
                                selectedDraftIndex = null
                                editorFeedback = null
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Deshacer", maxLines = 1) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextButton(
                        onClick = {
                            undoStack.add(draftSpecs)
                            draftSpecs = m.defaultProps
                            selectedDraftIndex = null
                            editorFeedback = null
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Restaurar", maxLines = 1) }
                    TextButton(
                        onClick = { onExitEditMode() },
                        modifier = Modifier.weight(1f)
                    ) { Text("Cancelar", maxLines = 1) }
                    TextButton(
                        onClick = {
                            val res = validateDraft(draftSpecs)
                            if (draftSpecs == m.defaultProps) {
                                onResetLayout(activeHabitat)
                                onExitEditMode()
                            } else if (res.valid) {
                                onSaveLayout(activeHabitat, draftSpecs)
                                onExitEditMode()
                            } else {
                                editorFeedback = res.reason
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("Guardar", maxLines = 1) }
                }
            }
            if (addPropDialogOpen) {
                AlertDialog(
                    onDismissRequest = { addPropDialogOpen = false },
                    title = { Text("Añadir mueble") },
                    text = {
                        androidx.compose.foundation.lazy.LazyColumn(
                            modifier = Modifier.heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val itemsList = HabitatLayoutPolicy.labels.entries.toList()
                            items(itemsList.size) { idx ->
                                val (propId, propLabel) = itemsList[idx]
                                androidx.compose.material3.Surface(
                                    onClick = {
                                        addPropDialogOpen = false
                                        val fw = m.propCatalog[propId]?.footprintWidth ?: 2
                                        var placed = false
                                        outer@ for (cy in (m.height / 2 until m.height) + (1 until m.height / 2)) {
                                            for (cx in 0..m.width - fw) {
                                                val candidate = draftSpecs + HabitatPropSpec(propId, cx, cy)
                                                if (validateDraft(candidate).valid) {
                                                    commitDraft(candidate, candidate.lastIndex)
                                                    placed = true
                                                    break@outer
                                                }
                                            }
                                        }
                                        if (!placed) editorFeedback = "No hay espacio libre para $propLabel"
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFF171D29),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = propLabel,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { addPropDialogOpen = false }) { Text("Cerrar") }
                    }
                )
            }
        }
        if (switching || transition.value > 0f) {
            Canvas(Modifier.matchParentSize().zIndex(1000f).pointerInput(Unit) {
                awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } }
            }) { drawRect(Color.Black.copy(alpha = transition.value)) }
        }
    }
}
