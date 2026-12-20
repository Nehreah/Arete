package com.renea.arete_social.gui.tamagotchi

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.delay
import com.renea.arete_social.R

private fun audioEnvironment(context: Context, settings: MichiAudioSettings): Boolean {
    val manager = context.getSystemService(AudioManager::class.java) ?: return false
    return MichiAudioPolicy.allowed(settings, true, manager.mode == AudioManager.MODE_NORMAL,
        manager.ringerMode == AudioManager.RINGER_MODE_NORMAL,
        context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true)
}

/** A short-lived pool, owned by one visible room; never a background service. */
private class MichiRoomAudio(private val context: Context, loopName: String, private val settings: MichiAudioSettings) : AutoCloseable {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(attrs).build()
    private var closed = false
    private var focused = false
    private var ambientId = 0
    private var ambientStream = 0
    private val loaded = mutableSetOf<Int>()
    private val cues = mutableMapOf<MichiAudioCue, Int>()
    private val streams = ArrayDeque<Int>()
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attrs).setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener({ change ->
            if (!closed) {
                focused = change == AudioManager.AUDIOFOCUS_GAIN
                if (focused) startLoop() else stopAll()
            }
        }, Handler(Looper.getMainLooper())).build()

    init {
        try {
            pool.setOnLoadCompleteListener { _, id, status ->
                if (!closed && status == 0) { loaded.add(id); startLoop() }
            }
            val loopId = when (loopName) {
                "michi_amb_sanctuary_day" -> R.raw.michi_amb_sanctuary_day
                "michi_amb_sanctuary_night" -> R.raw.michi_amb_sanctuary_night
                "michi_amb_lounge_day" -> R.raw.michi_amb_lounge_day
                "michi_amb_lounge_night" -> R.raw.michi_amb_lounge_night
                "michi_amb_arcade_day" -> R.raw.michi_amb_arcade_day
                "michi_amb_arcade_night" -> R.raw.michi_amb_arcade_night
                "michi_amb_laboratory_day" -> R.raw.michi_amb_laboratory_day
                "michi_amb_laboratory_night" -> R.raw.michi_amb_laboratory_night
                "michi_amb_studio_day" -> R.raw.michi_amb_studio_day
                "michi_amb_studio_night" -> R.raw.michi_amb_studio_night
                else -> 0
            }
            if (settings.ambience > 0 && loopId != 0) ambientId = pool.load(context, loopId, 1)
            if (settings.effects > 0) {
                val resources = mapOf(MichiAudioCue.STEP to R.raw.michi_fx_step, MichiAudioCue.CHEW to R.raw.michi_fx_chew,
                    MichiAudioCue.SIP to R.raw.michi_fx_sip, MichiAudioCue.TYPE to R.raw.michi_fx_type,
                    MichiAudioCue.SCRATCH to R.raw.michi_fx_scratch, MichiAudioCue.SCAN to R.raw.michi_fx_scan,
                    MichiAudioCue.WAKE to R.raw.michi_fx_wake, MichiAudioCue.CHIRP to R.raw.michi_fx_chirp)
                resources.forEach { (cue, res) -> cues[cue] = pool.load(context, res, 1) }
            }
            focused = manager?.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            startLoop()
        } catch (e: Exception) {
            close()
            throw e
        }
    }
    private fun startLoop() {
        if (closed || !focused || ambientStream != 0 || ambientId == 0 || ambientId !in loaded || !audioEnvironment(context, settings)) return
        val gain = MichiAudioPolicy.gain(settings.ambience)
        ambientStream = pool.play(ambientId, gain, gain, 2, -1, 1f)
    }
    fun play(cue: MichiAudioCue) {
        if (closed || !focused || !audioEnvironment(context, settings)) return
        val id = cues[cue] ?: return
        if (id == 0 || id !in loaded) return
        val gain = MichiAudioPolicy.gain(settings.effects)
        if (streams.size >= 3) pool.stop(streams.removeFirst())
        val stream = pool.play(id, gain, gain, 1, 0, 1f)
        if (stream != 0) streams.addLast(stream)
    }
    private fun stopAll() {
        if (ambientStream != 0) pool.stop(ambientStream)
        ambientStream = 0
        streams.forEach { pool.stop(it) }; streams.clear()
    }
    override fun close() {
        if (closed) return
        closed = true; focused = false
        stopAll()
        pool.setOnLoadCompleteListener(null)
        manager?.abandonAudioFocusRequest(focusRequest)
        pool.release()
    }
}

@Composable
internal fun MichiHabitatAudio(settings: MichiAudioSettings, visible: Boolean, room: String,
                               night: Boolean, frame: MichiAudioFrame) {
    if (!visible || !settings.audible) return
    val localContext = LocalContext.current
    val context = localContext.applicationContext
    val lifecycle = (localContext.hostActivity() as? LifecycleOwner)?.lifecycle ?: return
    val loop = MichiAudioPolicy.loop(room, night) ?: return
    var normal by remember(context, settings) { mutableStateOf(audioEnvironment(context, settings)) }
    LaunchedEffect(context, settings) {
        while (true) { normal = audioEnvironment(context, settings); delay(500L) }
    }
    // A pause/resume may happen between two Compose frames. The epoch forces
    // a new pool even if the parent's visible flag never rendered false.
    var lifecycleEpoch by remember(lifecycle) { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) lifecycleEpoch++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (!normal) return
    var session by remember(context, loop, settings, lifecycleEpoch) { mutableStateOf<MichiRoomAudio?>(null) }
    DisposableEffect(context, lifecycle, loop, settings, lifecycleEpoch) {
        val audio = if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
            runCatching { MichiRoomAudio(context, loop, settings.normalized()) }.getOrNull() else null
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY) audio?.close()
        }
        lifecycle.addObserver(observer)
        session = audio
        onDispose { lifecycle.removeObserver(observer); audio?.close(); session = null }
    }
    var previous by remember(session) { mutableStateOf<MichiAudioFrame?>(null) }
    LaunchedEffect(session, frame) {
        val cue = MichiAudioPolicy.cue(previous, frame)
        previous = frame
        if (cue != null && audioEnvironment(context, settings)) session?.play(cue)
    }
}
