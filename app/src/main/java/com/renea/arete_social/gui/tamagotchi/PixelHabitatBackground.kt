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
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToInt

enum class HabitatFacing { NORTH, SOUTH, EAST, WEST }

private data class HabitatProp(val id: String, val frames: List<ImageBitmap>, val x: Int, val y: Int, val light: Color?, val frameMs: Int, val pulseMs: Int, val footprintWidth: Int, val preferVertical: Boolean) { val image get() = frames.first() }

private data class ArchitecturePiece(val id: String, val image: ImageBitmap, val x: Int, val y: Int)

private data class HabitatPortal(val target: String, val doorX: Int, val entry: HabitatCell)

private data class HabitatMap(val atlas: ImageBitmap, val tile: Int, val columns: Int,
    val width: Int, val height: Int, val cells: IntArray, val collision: IntArray, val props: List<HabitatProp>, val dayTint: Color, val nightTint: Color, val architecture: List<ArchitecturePiece>, val portals: List<HabitatPortal>)

private fun parseTint(value: String): Color {
    require(value.matches(Regex("[0-9A-Fa-f]{6}")))
    return Color(0xFF000000L or value.toLong(16))
}

private class HabitatImages {
    private val cache = object : android.util.LruCache<String, ImageBitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }
    override fun toString() = "HabitatImages"
    @Synchronized fun get(context: Context, path: String): ImageBitmap {
        cache.get(path)?.let { return it }
        val image = context.assets.open(path).use { BitmapFactory.decodeStream(it) } ?: error("Imagen no disponible")
        return image.asImageBitmap().also { cache.put(path, it) }
    }
}

private fun loadHabitat(context: Context, name: String, images: HabitatImages): HabitatMap {
    val path = "michi/habitats/"
    val data = context.assets.open(path + "maps.json").bufferedReader().use { JSONObject(it.readText()) }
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
    require(bitmap.width >= columns * tile && bitmap.height >= ((count + columns - 1) / columns) * tile)
    val collision = IntArray(w*h)
    val mask = map.getJSONArray("collision")
    require(mask.length() == h)
    for (y in 0 until h) {
        val row = mask.getJSONArray(y)
        require(row.length() == w)
        for (x in 0 until w) collision[y*w+x] = row.getInt(x).also { require(it in 0..1) }
    }
    val props = mutableListOf<HabitatProp>()
    val library = data.getJSONObject("propLibrary")
    val decoded = mutableMapOf<String, List<ImageBitmap>>()
    val objects = map.optJSONArray("props")
    if (objects != null) for (i in 0 until objects.length()) {
        val obj = objects.getJSONObject(i)
        val id = obj.getString("id")
        require(id.matches(Regex("[a-z_]+")))
        val x = obj.getInt("x"); val y = obj.getInt("y")
        require(x in 0 until w && y in 0 until h)
        val frames = decoded.getOrPut(id) {
            List(library.getJSONObject(id).getInt("frames").also { require(it in 1..12) }) { frame ->
            val suffix = if (frame == 0) "" else "_$frame"
            images.get(context, path + "props/" + id + suffix + ".png")
            }
        }
        val light = library.getJSONObject(id).optString("light", "").takeIf { it.isNotEmpty() }?.let(::parseTint)
        val spec = library.getJSONObject(id)
        val footprintWidth = spec.optInt("footprintWidth", 2).also { require(it in 1..2 && x + it <= w) }
        props.add(HabitatProp(id, frames, x, y, light, spec.optInt("frameMs", 180).coerceIn(60, 2000), spec.optInt("pulseMs", 0).coerceIn(0, 10000), footprintWidth, spec.optBoolean("preferVertical", false)))
        for (cx in x until x + footprintWidth) collision[y*w+cx] = 1
    }
    val architecture = mutableListOf<ArchitecturePiece>()
    val allowed = data.getJSONArray("architectureLibrary")
    val ids = (0 until allowed.length()).map { allowed.getString(it) }.toSet()
    val architectureCache = mutableMapOf<String, ImageBitmap>()
    val pieces = map.optJSONArray("architecture")
    if (pieces != null) for (i in 0 until pieces.length()) {
        val piece = pieces.getJSONObject(i)
        val id = piece.getString("id")
        require(id in ids && id.matches(Regex("[a-z_]+")))
        val x = piece.getInt("x"); val y = piece.getInt("y")
        require(x >= 0 && x + 1 < w && y in 0 until h)
        val image = architectureCache.getOrPut(id) {
            images.get(context, path + "architecture/" + id + ".png")
        }
        architecture.add(ArchitecturePiece(id, image, x, y))
        collision[y*w+x] = 1; collision[y*w+x+1] = 1
    }
    val lighting = map.optJSONObject("lighting")
    val links = map.getJSONArray("portals")
    val portals = List(links.length()) { i ->
        val portal = links.getJSONObject(i)
        val target = portal.getString("target")
        require(data.getJSONObject("maps").has(target))
        val entry = HabitatCell(portal.getInt("x"), portal.getInt("y"))
        require(entry.x in 0 until w && entry.y in 0 until h && collision[entry.y*w+entry.x] == 0)
        HabitatPortal(target, portal.getInt("doorX"), entry)
    }
    return HabitatMap(bitmap, tile, columns, w, h, cells, collision, props,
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
    onTimedAction: suspend (String) -> Boolean = { onPropAction(it); true },
    specialFoodAvailable: Boolean = true,
    snakeOpen: Boolean = false, onTunnelEnter: () -> Unit = {},
    onTerminalGame: () -> Unit = {},
    sleeping: Boolean = false, canWake: Boolean = false,
    onBedSleep: suspend (Boolean, String) -> Boolean = { _, _ -> false },
    autonomyEnabled: Boolean = false, autonomyPauseToken: Int = 0,
    onExploring: (Boolean) -> Unit = {}, thought: String? = null,
    animateEnvironment: Boolean = true,
    content: @Composable (HabitatFacing, Int?, String?, Int) -> Unit) {
    val context = LocalContext.current.applicationContext
    val images = remember(context) { HabitatImages() }
    val positions = remember(habitat) { mutableMapOf<String, HabitatCell>() }
    var previousHabitat by remember(habitat) { mutableStateOf<String?>(null) }
    var activeHabitat by remember(habitat) { mutableStateOf(habitat) }
    val transition = remember { Animatable(0f) }
    val doorOpening = remember { Animatable(0f) }
    var animatedDoorX by remember { mutableStateOf(-1) }
    var switching by remember { mutableStateOf(false) }
    val prepared = remember { mutableMapOf<String, HabitatMap>() }
    val map by produceState<HabitatMap?>(null, context, activeHabitat) {
        value = null
        val ready = prepared.remove(activeHabitat)
        value = ready ?: withContext(Dispatchers.IO) {
            try { loadHabitat(context, activeHabitat, images) } catch (_: java.io.IOException) { null }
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
    val tint by animateColorAsState(if (night || sleeping) m.nightTint else m.dayTint, tween(650))
    val darkness by androidx.compose.animation.core.animateFloatAsState(if (night || sleeping) 1f else 0f, tween(650))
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
        ?: m.portals.firstOrNull { it.target == previousHabitat }?.entry ?: spawn
    var position by remember(m) { mutableStateOf<HabitatCell>(start) }
    var destination by remember(m) { mutableStateOf<HabitatCell>(start) }
    val progress = remember(m) { Animatable(0f) }
    var facing by remember(m) { mutableStateOf(HabitatFacing.SOUTH) }
    var gait by remember(m) { mutableStateOf(0) }
    var next by remember(m) { mutableStateOf(start) }
    var pending by remember(m) { mutableStateOf<HabitatProp?>(null) }
    var pendingPortal by remember(m) { mutableStateOf<HabitatPortal?>(null) }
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
    var bedProp by remember(m) { mutableStateOf(if (sleeping && sleepStart != null) savedBed else null) }
    var bedEntering by remember(m) { mutableStateOf(false) }
    var bedWaking by remember(m) { mutableStateOf(false) }
    var bedWasSleeping by remember(m) { mutableStateOf(sleeping) }
    val bedProgress = remember(m) { Animatable(if (sleeping && sleepStart != null) 1f else 0f) }
    val bedAction by rememberUpdatedState(onBedSleep)
    val wakeAllowed by rememberUpdatedState(canWake)
    val enterSnake by rememberUpdatedState(onTunnelEnter)
    val openTerminalGame by rememberUpdatedState(onTerminalGame)
    val timedAction by rememberUpdatedState(onTimedAction)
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
    val exploringCallback by rememberUpdatedState(onExploring)
    val latestAutonomy by rememberUpdatedState(autonomyEnabled)
    val latestThought by rememberUpdatedState(thought)
    var thoughtVisible by remember(m) { mutableStateOf<String?>(null) }
    fun stopExploration() {
        if (autonomousWalking) {
            autonomousWalking = false
            destination = position
            movementRevision++
        }
        thoughtVisible = null
    }
    val busy = pending != null || pendingPortal != null || contextAction != null || terminalChoice != null || tunnelProp != null || switching || (!autonomousWalking && position != destination) || bedEntering || bedWaking || (bedProp != null && !sleeping)
    SideEffect { busyCallback(busy); exploringCallback(autonomousWalking) }
    DisposableEffect(m) { onDispose { busyCallback(false); exploringCallback(false) } }
    LaunchedEffect(m, autonomyEnabled, movable, autonomyPauseToken) {
        // Opening menus, pausing or petting cancels only autonomous movement.
        stopExploration()
    }
    val idleForAutonomy = !busy && !autonomousWalking && position == destination && !sleeping && bedProp == null
    LaunchedEffect(m, autonomyEnabled, movable, idleForAutonomy, autonomyPauseToken, movementRevision) {
        if (!autonomyEnabled || !movable || !idleForAutonomy) return@LaunchedEffect
        val random = kotlin.random.Random.Default
        kotlinx.coroutines.delay(HabitatAutonomy.idleDelay(random))
        if (!latestAutonomy || !movementAllowed || position != destination || pending != null || pendingPortal != null) return@LaunchedEffect
        // A quiet thought is visual only and disappears before a new walk.
        val need = latestThought
        if (need != null) {
            thoughtVisible = need
            try { kotlinx.coroutines.delay(1800L) } finally { thoughtVisible = null }
        }
        if (!latestAutonomy || !movementAllowed || position != destination || pending != null || pendingPortal != null) return@LaunchedEffect
        val interests = m.props.mapNotNull { prop ->
            nav.approach(position, prop.x, prop.y, prop.footprintWidth, false)?.lastOrNull()
        }
        val goal = HabitatAutonomy.destination(nav, position, m.portals.map { it.entry }.toSet(), interests, random)
        if (goal != null) {
            autonomousWalking = true
            destination = goal
        } else {
            // Restart after a quiet pause even in a tiny or isolated space.
            movementRevision++
        }
    }
    LaunchedEffect(m, movable) { if (!movable) terminalChoice = null }
    terminalChoice?.let { terminal ->
        AlertDialog(
            onDismissRequest = { terminalChoice = null },
            title = { Text("Computador de Michi") },
            text = { Text("Desinfectar automáticamente o desfragmentar jugando Hangman.") },
            confirmButton = {
                TextButton(onClick = {
                    terminalChoice = null
                    if (movementAllowed && allowed("terminal")) {
                        contextFrame = 0
                        terminalProgress = 0f
                        contextProp = terminal
                        contextAction = "terminal"
                    }
                }) { Text("Desinfectar") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { terminalChoice = null }) { Text("Cancelar") }
                    TextButton(onClick = {
                        terminalChoice = null
                        if (movementAllowed && allowed("terminal")) openTerminalGame()
                    }) { Text("Hangman") }
                }
            }
        )
    }
    LaunchedEffect(m, destination, movable, pending, pendingPortal, movementRevision) {
        progress.snapTo(0f)
        next = position
        if (!movable) {
            autonomousWalking = false
            pending = null
            pendingPortal = null
            destination = position
            return@LaunchedEffect
        }
        gait = 0
        for (step in nav.route(position, destination).drop(1)) {
            facing = when {
                step.x > position.x -> HabitatFacing.EAST
                step.x < position.x -> HabitatFacing.WEST
                step.y < position.y -> HabitatFacing.NORTH
                else -> HabitatFacing.SOUTH
            }
            next = step
            progress.animateTo(1f, tween(140, easing = LinearEasing))
            position = step
            next = step
            gait = (gait + 2) % 4
            progress.snapTo(0f)
        }
        autonomousWalking = false
        val portal = pendingPortal
        if (portal != null && position == destination) {
            switching = true
            try {
                val loaded = withContext(Dispatchers.IO) { loadHabitat(context, portal.target, images) }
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
                    bedProp = prop
                    bedEntering = true
                } else if (prop.id == "snake_tunnel") {
                    tunnelProp = prop
                } else if (prop.id == "terminal") {
                    terminalChoice = prop
                } else if (HabitatInteractionTimeline.forProp(prop.id) != null) {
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
        if (timedInteractions && !movable) {
            contextAction = null
            contextProp = null
            return@LaunchedEffect
        }
        val timeline = if (timedInteractions) HabitatInteractionTimeline.forProp(id) else null
        val frames = timeline?.frames ?: (0..7).toList()
        for ((index, frame) in frames.withIndex()) {
            if (timedInteractions && (!movementAllowed || !allowed(id))) {
                contextAction = null
                contextProp = null
                return@LaunchedEffect
            }
            contextFrame = frame
            if (timeline != null && id == "terminal") terminalProgress = index.toFloat() / frames.lastIndex.coerceAtLeast(1)
            if (timeline != null && id == "medical_station") medicalProgress = ((index - 2).toFloat() / (frames.size - 5).coerceAtLeast(1)).coerceIn(0f, 1f)
            if (timeline != null && id in setOf("bowl", "sun_food")) foodLevel = timeline.foodLevel(index)
            kotlinx.coroutines.delay(timeline?.frameMs ?: 110L)
        }
        // Confirmación única, después del último fotograma y nueva validación.
        if (timeline != null && movementAllowed && allowed(id)) {
            val success = timedAction(id)
            if (success && id in setOf("bowl", "sun_food")) spentFood = contextProp
        }
        contextAction = null
        contextProp = null
    }
    LaunchedEffect(m, bedEntering) {
        if (!bedEntering) return@LaunchedEffect
        bedProgress.animateTo(1f, tween(BedMotion.ENTRY_MS))
        val confirmed = movementAllowed && allowed("bed") && bedAction(true, activeHabitat)
        if (!confirmed) {
            bedProgress.animateTo(0f, tween(BedMotion.EXIT_MS))
            bedProp = null
        } else bedWasSleeping = true
        bedEntering = false
    }
    LaunchedEffect(m, bedWaking) {
        if (bedWaking) {
            if (wakeAllowed) bedAction(false, activeHabitat)
            bedWaking = false
        }
    }
    LaunchedEffect(m, sleeping) {
        if (sleeping && timedInteractions) {
            if (bedProp == null && sleepStart != null && savedBed != null) {
                position = sleepStart
                destination = sleepStart
                next = sleepStart
                bedProp = savedBed
                bedProgress.snapTo(1f)
            }
            bedWasSleeping = true
        } else if (bedWasSleeping && bedProp != null) {
            // También se ejecuta al despertar automáticamente por energía completa.
            kotlinx.coroutines.delay(BedMotion.WAKE_POSE_MS)
            bedProgress.animateTo(0f, tween(BedMotion.EXIT_MS))
            bedProp = null
            bedWasSleeping = false
        }
    }
    // Separate from care timelines: entering a tunnel never applies a feeding reward.
    LaunchedEffect(m, tunnelProp) {
        if (tunnelProp == null) return@LaunchedEffect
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
    LaunchedEffect(m, animateEnvironment) {
        if (animateEnvironment && m.props.any { it.frames.size > 1 || it.pulseMs > 0 }) while (true) {
            kotlinx.coroutines.delay(60)
            animationTick = (animationTick + 1) % 120000
        }
    }
    BoxWithConstraints(modifier.clipToBounds()) {
        val viewW = minOf(12f, m.width.toFloat())
        val viewH = minOf(m.height.toFloat(), viewW * maxHeight.value / maxWidth.value.coerceAtLeast(1f)).coerceAtLeast(1f)
        val px = position.x + (next.x-position.x)*progress.value
        val py = position.y + (next.y-position.y)*progress.value
        val camera = if (timedInteractions && maxWidth.value > maxHeight.value && maxHeight.value > 0f)
            HabitatCamera.immersive(px+.5f, py+.5f, m.width, m.height, maxWidth.value, maxHeight.value)
        else HabitatCamera((px+.5f-viewW/2).coerceIn(0f,m.width-viewW),
            (py+.5f-viewH/2).coerceIn(0f,m.height-viewH), viewW, viewH)
        val scale = minOf(maxWidth.value / camera.width, maxHeight.value / camera.height)
        val ox = (maxWidth.value-camera.width*scale)/2f-camera.x*scale
        val oy = (maxHeight.value-camera.height*scale)/2f-camera.y*scale
        val density = LocalDensity.current.density
        val tapTransform by rememberUpdatedState(floatArrayOf(scale, ox, oy, density))
        Canvas(Modifier.matchParentSize().pointerInput(m, movable) {
            detectTapGestures { tap ->
                val (scale, ox, oy, density) = tapTransform
                if (movable && !switching && contextAction == null && terminalChoice == null && tunnelProp == null && bedProp == null && scale > 0f) {
                    val target = HabitatCell(kotlin.math.floor((tap.x/density-ox)/scale).toInt(),
                        kotlin.math.floor((tap.y/density-oy)/scale).toInt())
                    stopExploration()
                    movementRevision++
                    pending = null
                    pendingPortal = null
                    val door = m.portals.firstOrNull { target.y == 0 && target.x in it.doorX..it.doorX+1 }
                    if (door != null && nav.route(position, door.entry).isNotEmpty()) {
                        destination = door.entry
                        pendingPortal = door
                    } else if (nav.route(position, target).isNotEmpty()) destination = target
                    else destination = position
                }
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
                    dstSize = IntSize(right-left,bottom-top), filterQuality = FilterQuality.None,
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
                            filterQuality = FilterQuality.None, colorFilter = ColorFilter.tint(tint, BlendMode.Modulate))
                    } else drawImage(piece.image, dstOffset = IntOffset(left,top), dstSize = IntSize(right-left,height),
                        filterQuality = FilterQuality.None, colorFilter = ColorFilter.tint(tint, BlendMode.Modulate))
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
                val pulse = if (prop.pulseMs == 0) 1f else {
                    val phase = ((animationTick * 60L + prop.x * 137L + prop.y * 79L) % prop.pulseMs).toDouble() / prop.pulseMs
                    .85f + .15f * kotlin.math.cos(phase * 2.0 * kotlin.math.PI).toFloat()
                }
                drawCircle(Brush.radialGradient(listOf(light.copy(alpha = (.08f + .24f*darkness)*pulse), light.copy(alpha = 0f)), center, radius), radius, center)
            }
        }
        for (prop in m.props) {
            val width = scale * prop.footprintWidth
            val height = width * prop.image.height / prop.image.width
            Canvas(Modifier.offset(x = (ox+(prop.x+prop.footprintWidth/2f)*scale-width/2).dp,
                y = (oy+(prop.y+1f)*scale-height).dp).size(width.dp, height.dp)
                .zIndex(prop.y+1f).pointerInput(m, prop, movable) {
                    detectTapGestures {
                        if (timedInteractions && prop == bedProp && wakeAllowed && !bedWaking) {
                            bedWaking = true
                        } else if (movable && !switching && contextAction == null && terminalChoice == null && tunnelProp == null && bedProp == null) {
                            stopExploration()
                            if ((timedInteractions || prop.id != "snake_tunnel") && (!timedInteractions || allowed(prop.id))) {
                                val route = if (timedInteractions && prop.id in setOf("terminal", "bed", "medical_station"))
                                    nav.approachTerminal(position, prop.x, prop.y, prop.footprintWidth)
                                else nav.approach(position, prop.x, prop.y, prop.footprintWidth,
                                    prop.preferVertical && !(timedInteractions && prop.id == "scratch"))
                                if (route != null) { movementRevision++; destination = route.last(); pendingPortal = null; pending = prop }
                            }
                        }
                    }
                }) {
                val food = prop.id == "bowl" || prop.id == "sun_food"
                val index = if (timedInteractions && food) {
                    when {
                        prop.id == "sun_food" && !specialFoodAvailable -> 3
                        contextProp == prop && contextAction != null -> foodLevel
                        spentFood == prop -> 3
                        prop.id == "sun_food" -> 4 + (animationTick / 4 % 2)
                        else -> 0
                    }.coerceIn(0, prop.frames.lastIndex)
                } else if (timedInteractions && prop.id == "fountain" && contextProp == prop && contextAction == "fountain") {
                    when (contextFrame) { 2 -> 1; 3 -> 3; 4 -> 5; 5 -> 2; else -> 0 }.coerceIn(0, prop.frames.lastIndex)
                } else if (timedInteractions && prop.id == "terminal" && contextProp == prop && contextAction == "terminal") {
                    (contextFrame % 4).coerceIn(0, prop.frames.lastIndex)
                } else if (food) 0 else ((animationTick * 60L / prop.frameMs + prop.x + prop.y) % prop.frames.size).toInt()
                val scratching = timedInteractions && prop.id == "scratch" && contextProp == prop && contextAction == "scratch"
                val scratch = ScratchContact.at(if (scratching) contextFrame else 0)
                val swayX = if (facing == HabitatFacing.EAST || facing == HabitatFacing.WEST) scratch.sway * size.width * .025f else 0f
                val swayY = if (facing == HabitatFacing.NORTH || facing == HabitatFacing.SOUTH) scratch.sway * size.height * .012f else 0f
                drawImage(prop.frames[index], dstOffset = IntOffset(swayX.roundToInt(), swayY.roundToInt()),
                    dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1),
                    size.height.roundToInt().coerceAtLeast(1)), filterQuality = FilterQuality.None,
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
                if (timedInteractions && prop.id == "terminal" && contextProp == prop && contextAction == "terminal") {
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
        val easedApproach by androidx.compose.animation.core.animateFloatAsState(approach, tween(100))
        val contactX = when (facing) { HabitatFacing.EAST -> easedApproach; HabitatFacing.WEST -> -easedApproach; else -> 0f }
        val contactY = when (facing) { HabitatFacing.SOUTH -> easedApproach; HabitatFacing.NORTH -> -easedApproach; else -> 0f }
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
        val bx = if (bed == null) px+.5f else BedMotion.anchor(px+.5f, bed.x+bed.footprintWidth/2f, bedProgress.value)
        val bedY = if (bed == null) py+1f else BedMotion.anchor(py+1f, bed.y+BedMotion.CUSHION_Y, bedProgress.value)
        val sideways = facing == HabitatFacing.EAST || facing == HabitatFacing.WEST
        Box(Modifier.offset(x = (ox+(bx+contactX+travelX+smoothMedicalX)*scale-petSize/2).dp,
            y = (oy+(bedY+contactY+travelY+smoothMedicalY)*scale-petSize*.633f).dp).size(petSize.dp)
            .zIndex(if (bed != null && bedProgress.value > .55f) bed.y+1.1f else if (tunnel != null && motion.travel > .60f) tunnel.y + .99f else py+1f+.001f)
            .pointerInput(bed, canWake) { if (bed != null && canWake) detectTapGestures { if (!bedWaking) bedWaking = true } }
            .graphicsLayer {
                if (tunnel != null) {
                    scaleX = if (sideways) motion.length else motion.width
                    scaleY = if (sideways) motion.width else motion.length
                    alpha = motion.alpha
                }
            }, contentAlignment = Alignment.Center) {
            content(if (bed != null && bedProgress.value > .55f) HabitatFacing.SOUTH else facing, if (next != position) (gait + if (progress.value >= .5f) 1 else 0) % 4 else null,
                if (contextAction == "sun_food") "bowl" else contextAction, contextFrame)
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
                fontSize = 11.sp, maxLines = 1,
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
                .pointerInput(canWake) { if (canWake) detectTapGestures { if (!bedWaking) bedWaking = true } }) {
                drawImage(bed.image, srcOffset = IntOffset(0, cut), srcSize = IntSize(bed.image.width, bed.image.height-cut),
                    dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                    filterQuality = FilterQuality.None, colorFilter = ColorFilter.tint(tint, BlendMode.Modulate))
            }
        }
        if (switching || transition.value > 0f) {
            Canvas(Modifier.matchParentSize().zIndex(1000f).pointerInput(Unit) {
                awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } }
            }) { drawRect(Color.Black.copy(alpha = transition.value)) }
        }
    }
}
