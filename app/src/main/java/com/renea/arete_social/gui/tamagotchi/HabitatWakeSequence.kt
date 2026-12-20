package com.renea.arete_social.gui.tamagotchi

/** Intención visual local. La mascota persistida sigue siendo la autoridad del sueño. */
internal enum class HabitatWakePhase { AWAKE, RESTING, REQUESTED, WAITING_STATE, RISING, EXITING }

internal data class HabitatWakeSequence(
    val phase: HabitatWakePhase,
    val goal: HabitatCell? = null
) {
    val active: Boolean get() = phase != HabitatWakePhase.AWAKE
    val showingWakePose: Boolean get() = phase == HabitatWakePhase.RISING || phase == HabitatWakePhase.EXITING

    /** Solo suelo alcanzable; una muestra inválida no borra la última válida. */
    fun request(candidate: HabitatCell?, nav: HabitatNavigation, from: HabitatCell): HabitatWakeSequence {
        if (!active) return this
        val target = candidate?.takeIf { nav.route(from, it).isNotEmpty() } ?: goal
        return copy(phase = if (phase == HabitatWakePhase.RESTING) HabitatWakePhase.REQUESTED else phase, goal = target)
    }

    fun confirmation(ok: Boolean): HabitatWakeSequence = if (phase != HabitatWakePhase.REQUESTED) this
        else if (ok) copy(phase = HabitatWakePhase.WAITING_STATE) else resting()

    /** Solo se inicia la salida cuando el estado observado confirma que está despierto. */
    fun observeAwake(): HabitatWakeSequence = when (phase) {
        HabitatWakePhase.RESTING, HabitatWakePhase.REQUESTED, HabitatWakePhase.WAITING_STATE -> copy(phase = HabitatWakePhase.RISING)
        else -> this
    }
    fun startExit(): HabitatWakeSequence = if (phase == HabitatWakePhase.RISING) copy(phase = HabitatWakePhase.EXITING) else this
    fun clearGoal(): HabitatWakeSequence = copy(goal = null)
    fun finishGoal(nav: HabitatNavigation, from: HabitatCell, allowed: Boolean): HabitatCell? =
        goal?.takeIf { phase == HabitatWakePhase.EXITING && allowed && nav.route(from, it).isNotEmpty() }

    companion object {
        fun resting() = HabitatWakeSequence(HabitatWakePhase.RESTING)
        fun awake() = HabitatWakeSequence(HabitatWakePhase.AWAKE)
    }
}
