package com.renea.arete_social.gui.tamagotchi

fun main() {
    var checks = 0
    fun verify(value: Boolean) { check(value); checks++ }
    val off = MichiAudioSettings()
    val on = off.copy(enabled = true)
    for (a in -5..105) for (e in -5..105) {
        val s = MichiAudioSettings(true, a, e)
        verify(s.normalized().ambience in 0..100 && s.normalized().effects in 0..100)
        verify(MichiAudioPolicy.gain(a) in 0f..1f)
        verify(s.normalized().audible == (a > 0 || e > 0))
    }
    for (s in listOf(off,on,on.copy(ambience=0,effects=0),on.copy(ambience=0),on.copy(effects=0)))
        for (visible in listOf(false,true)) for (normal in listOf(false,true))
            for (ringer in listOf(false,true)) for (battery in listOf(false,true))
                verify(MichiAudioPolicy.allowed(s,visible,normal,ringer,battery) == (s.audible && visible && normal && ringer && !battery))
    val names = MichiAudioPolicy.rooms.flatMap { r -> listOf(false,true).map { MichiAudioPolicy.loop(r,it) } }
    verify(names.size == 10 && names.distinct().size == 10 && null !in names)
    verify(MichiAudioPolicy.loop("unknown",false) == null)
    val idle = MichiAudioFrame(null,null,0,false)
    val actions = listOf(null,"bowl","sun_food","fountain","terminal","scratch","medical_station","bed_wake","unknown")
    val frames = (0..7).flatMap { f -> actions.flatMap { a -> listOf(null,0,1,2,3).map { w -> MichiAudioFrame(w,a,f,false) } } }
    for (f in frames) {
        verify(MichiAudioPolicy.cue(null,f) == null)
        verify(MichiAudioPolicy.cue(f,f) == null)
        for (p in frames) {
            val cue = MichiAudioPolicy.cue(p,f)
            if (f.walk != null) verify(cue == null || cue == MichiAudioCue.STEP)
            else if (cue != null) verify(cue != MichiAudioCue.STEP)
        }
    }
    verify(MichiAudioPolicy.cue(idle,idle.copy(petting=true)) == MichiAudioCue.CHIRP)
    verify(MichiAudioPolicy.cue(idle.copy(petting=true),idle) == null)
    verify(MichiAudioPolicy.cue(idle,idle.copy(walk=0)) == MichiAudioCue.STEP)
    for ((action,cue) in mapOf("bowl" to MichiAudioCue.CHEW,"sun_food" to MichiAudioCue.CHEW,"fountain" to MichiAudioCue.SIP,
        "terminal" to MichiAudioCue.TYPE,"scratch" to MichiAudioCue.SCRATCH,"medical_station" to MichiAudioCue.SCAN)) {
        val timeline = HabitatInteractionTimeline.forProp(action)!!
        var previous = idle
        var count = 0
        for (f in timeline.frames) {
            val current = idle.copy(action=action,frame=f)
            val found = MichiAudioPolicy.cue(previous,current)
            verify(found == null || found == cue)
            if (found != null) { verify(f in 2..5); count++ }
            previous = current
        }
        verify(count == timeline.cycles * when(action) { "terminal" -> 4; "medical_station" -> 1; else -> 2 })
    }
    verify(MichiAudioPolicy.cue(idle,idle.copy(action="bed_wake",frame=1)) == MichiAudioCue.WAKE)
    println("Fase 23: $checks comprobaciones superadas")
}
