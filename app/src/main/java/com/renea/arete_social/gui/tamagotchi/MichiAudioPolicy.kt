package com.renea.arete_social.gui.tamagotchi

/** Audio exclusivamente decorativo: no realiza cuidados ni altera sus tiempos. */
internal data class MichiAudioSettings(val enabled: Boolean = false, val ambience: Int = 25, val effects: Int = 35) {
    fun normalized() = copy(ambience = ambience.coerceIn(0, 100), effects = effects.coerceIn(0, 100))
    val audible: Boolean get() = enabled && (ambience > 0 || effects > 0)
}
internal enum class MichiAudioCue { STEP, CHEW, SIP, TYPE, SCRATCH, SCAN, WAKE, CHIRP }
internal data class MichiAudioFrame(val walk: Int?, val action: String?, val frame: Int, val petting: Boolean)
internal object MichiAudioPolicy {
    val rooms = setOf("sanctuary", "lounge", "arcade", "laboratory", "studio")
    fun loop(room: String, night: Boolean): String? = room.takeIf { it in rooms }?.let {
        "michi_amb_${it}_${if (night) "night" else "day"}"
    }
    fun allowed(settings: MichiAudioSettings, visible: Boolean, normalAudioMode: Boolean, normalRinger: Boolean,
                batterySaver: Boolean): Boolean = settings.normalized().audible && visible && normalAudioMode && normalRinger && !batterySaver
    /** No sound on attach/resume, no repeats when Compose redraws the same pose. */
    fun cue(previous: MichiAudioFrame?, current: MichiAudioFrame): MichiAudioCue? {
        if (previous == null || previous == current) return null
        if (current.walk in listOf(0, 2) && previous.walk != current.walk) return MichiAudioCue.STEP
        if (current.walk != null) return null
        if (current.action != null) {
            if (current.action == previous.action && current.frame == previous.frame) return null
            return when (current.action) {
                "bowl", "sun_food" -> if (current.frame == 3 || current.frame == 5) MichiAudioCue.CHEW else null
                "fountain" -> if (current.frame == 3 || current.frame == 5) MichiAudioCue.SIP else null
                "terminal" -> if (current.frame in 2..5) MichiAudioCue.TYPE else null
                "scratch" -> if (current.frame == 2 || current.frame == 4) MichiAudioCue.SCRATCH else null
                "medical_station" -> if (current.frame == 2) MichiAudioCue.SCAN else null
                "bed_wake" -> if (current.frame == 1) MichiAudioCue.WAKE else null
                else -> null
            }
        }
        return if (current.petting && !previous.petting) MichiAudioCue.CHIRP else null
    }
    fun gain(percent: Int) = percent.coerceIn(0, 100) / 100f
}
