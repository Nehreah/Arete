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
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
    night: Boolean = false, movable: Boolean = true, onPropAction: (String) -> Unit = {}, content: @Composable (HabitatFacing, Int?, String?, Int) -> Unit) {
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
    if (m == null) { Box(modifier, contentAlignment = Alignment.Center) { if (switching) Canvas(Modifier.matchParentSize()) { drawRect(Color.Black) } else content(HabitatFacing.SOUTH, null, null, 0) }; return }
    LaunchedEffect(m) {
        if (switching) {
            transition.animateTo(0f, tween(220))
            doorOpening.animateTo(0f, tween(180))
            animatedDoorX = -1
            switching = false
        }
    }
    val tint by animateColorAsState(if (night) m.nightTint else m.dayTint, tween(650))
    val darkness by androidx.compose.animation.core.animateFloatAsState(if (night) 1f else 0f, tween(650))
    val nav = remember(m) { HabitatNavigation(m.width, m.height, m.collision) }
    val spawn = remember(m) { (0 until m.width*m.height).map { HabitatCell(it%m.width,it/m.width) }
        .filter { nav.walkable(it) }.minByOrNull { kotlin.math.abs(it.x-m.width/2)+kotlin.math.abs(it.y-m.height/2) } }
    if (spawn == null) { Box(modifier, contentAlignment = Alignment.Center) { content(HabitatFacing.SOUTH, null, null, 0) }; return }
    val start = positions[activeHabitat]?.takeIf { nav.walkable(it) }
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
    var contextFrame by remember(m) { mutableStateOf(0) }
    var contextProp by remember(m) { mutableStateOf<HabitatProp?>(null) }
    val action by rememberUpdatedState(onPropAction)
    LaunchedEffect(m, destination, movable, pending, pendingPortal) {
        progress.snapTo(0f)
        next = position
        if (!movable) return@LaunchedEffect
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
                switching = false
                throw cancelled
            } catch (_: Exception) {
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
            if (prop.id in setOf("bowl", "fountain", "scratch", "terminal")) {
                contextFrame = 0
                contextProp = prop
                contextAction = prop.id
            }
            action(prop.id)
        }
    }
    LaunchedEffect(m, contextAction) {
        if (contextAction != null) {
            repeat(8) { frame ->
                contextFrame = frame
                kotlinx.coroutines.delay(110)
            }
            contextAction = null
            contextProp = null
        }
    }
    var animationTick by remember(m) { mutableStateOf(0) }
    LaunchedEffect(m) {
        if (m.props.any { it.frames.size > 1 || it.pulseMs > 0 }) while (true) {
            kotlinx.coroutines.delay(60)
            animationTick = (animationTick + 1) % 120000
        }
    }
    BoxWithConstraints(modifier.clipToBounds()) {
        val viewW = minOf(12f, m.width.toFloat())
        val viewH = minOf(m.height.toFloat(), viewW * maxHeight.value / maxWidth.value.coerceAtLeast(1f)).coerceAtLeast(1f)
        val px = position.x + (next.x-position.x)*progress.value
        val py = position.y + (next.y-position.y)*progress.value
        val camera = HabitatCamera((px+.5f-viewW/2).coerceIn(0f,m.width-viewW),
            (py+.5f-viewH/2).coerceIn(0f,m.height-viewH), viewW, viewH)
        val scale = minOf(maxWidth.value / camera.width, maxHeight.value / camera.height)
        val ox = (maxWidth.value-camera.width*scale)/2f-camera.x*scale
        val oy = (maxHeight.value-camera.height*scale)/2f-camera.y*scale
        val density = LocalDensity.current.density
        val tapTransform by rememberUpdatedState(floatArrayOf(scale, ox, oy, density))
        Canvas(Modifier.matchParentSize().pointerInput(m, movable) {
            detectTapGestures { tap ->
                val (scale, ox, oy, density) = tapTransform
                if (movable && !switching && contextAction == null && scale > 0f) {
                    val target = HabitatCell(kotlin.math.floor((tap.x/density-ox)/scale).toInt(),
                        kotlin.math.floor((tap.y/density-oy)/scale).toInt())
                    pending = null
                    pendingPortal = null
                    val door = m.portals.firstOrNull { target.y == 0 && target.x in it.doorX..it.doorX+1 }
                    if (door != null && nav.route(position, door.entry).isNotEmpty()) {
                        destination = door.entry
                        pendingPortal = door
                    } else if (nav.walkable(target)) destination = target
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
                        if (movable && !switching && contextAction == null) {
                            val candidates = listOf(HabitatCell(prop.x-1, prop.y), HabitatCell(prop.x+prop.footprintWidth, prop.y)) +
                                (prop.x until prop.x+prop.footprintWidth).flatMap { cx -> listOf(HabitatCell(cx, prop.y+1), HabitatCell(cx, prop.y-1)) }
                            val preferred = if (prop.preferVertical) candidates.filter { it.y != prop.y } else candidates
                            val route = preferred.map { nav.route(position, it) }.filter { it.isNotEmpty() }.minByOrNull { it.size }
                                ?: candidates.map { nav.route(position, it) }.filter { it.isNotEmpty() }.minByOrNull { it.size }
                            if (route != null) { destination = route.last(); pendingPortal = null; pending = prop }
                        }
                    }
                }) {
                drawImage(prop.frames[((animationTick * 60L / prop.frameMs + prop.x + prop.y) % prop.frames.size).toInt()], dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1),
                    size.height.roundToInt().coerceAtLeast(1)), filterQuality = FilterQuality.None,
                    colorFilter = ColorFilter.tint(if (prop.light != null) androidx.compose.ui.graphics.lerp(tint, Color.White, .25f) else tint, BlendMode.Modulate))
            }
        }
        // Contact profile follows the selected prop, not just its action name.
        // Coordinates remain visual; collision and depth use the original cell.
        val contactProp = contextProp
        val contactWeight = when (contextFrame) {
            1, 6 -> .5f
            in 2..5 -> 1f
            else -> 0f
        }
        val approach = if (contactProp != null) {
            when (contactProp.id) {
                "bowl" -> if (facing == HabitatFacing.NORTH || facing == HabitatFacing.SOUTH) .22f else .18f
                "fountain" -> if (facing == HabitatFacing.NORTH) .12f else if (facing == HabitatFacing.SOUTH) .16f else .14f
                else -> 0f
            } * contactWeight
        } else 0f
        val easedApproach by androidx.compose.animation.core.animateFloatAsState(approach, tween(100))
        val contactX = when (facing) { HabitatFacing.EAST -> easedApproach; HabitatFacing.WEST -> -easedApproach; else -> 0f }
        val contactY = when (facing) { HabitatFacing.SOUTH -> easedApproach; HabitatFacing.NORTH -> -easedApproach; else -> 0f }
        val petSize = (scale*3f).coerceAtLeast(1f)
        Box(Modifier.offset(x = (ox+(px+.5f+contactX)*scale-petSize/2).dp,
            y = (oy+(py+1f+contactY)*scale-petSize*.633f).dp).size(petSize.dp).zIndex(py+1f+.001f), contentAlignment = Alignment.Center) { content(facing, if (next != position) (gait + if (progress.value >= .5f) 1 else 0) % 4 else null, contextAction, contextFrame) }
        if (switching || transition.value > 0f) {
            Canvas(Modifier.matchParentSize().zIndex(1000f).pointerInput(Unit) {
                awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } }
            }) { drawRect(Color.Black.copy(alpha = transition.value)) }
        }
    }
}
