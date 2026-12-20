package com.renea.arete_social.gui.tamagotchi

import android.animation.ValueAnimator
import android.content.Context
import android.os.PowerManager
import java.time.LocalTime

/** Device-wide display preferences, no personal or social information. */
internal data class MichiAmbientSettings(val dynamicLight: Boolean = true, val motion: Boolean = true, val audio: MichiAudioSettings = MichiAudioSettings())
internal class MichiAmbientStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("michi_ambient_display_v1", Context.MODE_PRIVATE)
    fun read() = MichiAmbientSettings(prefs.getBoolean("dynamic_light", true), prefs.getBoolean("motion", true),
        MichiAudioSettings(prefs.getBoolean("audio_enabled", false), prefs.getInt("audio_ambience", 25),
            prefs.getInt("audio_effects", 35)).normalized())
    fun write(value: MichiAmbientSettings) {
        prefs.edit().putBoolean("dynamic_light", value.dynamicLight).putBoolean("motion", value.motion)
            .putBoolean("audio_enabled", value.audio.enabled).putInt("audio_ambience", value.audio.normalized().ambience)
            .putInt("audio_effects", value.audio.normalized().effects).apply()
    }
}
internal data class MichiAmbientSample(val minute: Int?, val systemMotion: Boolean, val batterySaver: Boolean)
internal fun sampleMichiAmbient(context: Context): MichiAmbientSample {
    val minute = runCatching { LocalTime.now().let { it.hour * 60 + it.minute } }.getOrNull()
    return MichiAmbientSample(minute, ValueAnimator.areAnimatorsEnabled(),
        context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true)
}
