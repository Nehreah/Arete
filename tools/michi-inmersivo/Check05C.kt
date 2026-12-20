package com.renea.arete_social.gui.tamagotchi

import kotlin.math.PI
import kotlin.math.abs

fun main() {
    var checks = 0
    fun verify(ok: Boolean) { check(ok); checks++ }
    for (old in -1..6) for (next in -1..6) for (stable in listOf(false,true)) {
        verify(MichiEvolutionMotion.canAnimate(old,next,stable) == (stable && old in 0..3 && next == old+1))
    }
    var previousAlpha=1f
    for (i in 0..7200) {
        val t=i/7200f
        val s=MichiEvolutionMotion.sample(t)
        verify(s.outgoing==(i<3600))
        verify(s.alpha in .27999f..1.00001f)
        verify(if (i in 1..3599) s.alpha<=previousAlpha+1e-6f else if (i>3600) s.alpha>=previousAlpha-1e-6f else true)
        previousAlpha=s.alpha
    }
    verify(MichiEvolutionMotion.sample(0f)==MichiEvolutionMotion.Sample(true,1f))
    verify(MichiEvolutionMotion.sample(1f)==MichiEvolutionMotion.Sample(false,1f))
    verify(MichiEvolutionMotion.sample(-1f)==MichiEvolutionMotion.sample(0f))
    verify(MichiEvolutionMotion.sample(Float.NaN)==MichiEvolutionMotion.sample(1f))
    verify(MichiEvolutionMotion.sample(Float.POSITIVE_INFINITY)==MichiEvolutionMotion.sample(1f))
    val cycle=2*PI
    val expected=listOf(0,1,2,3,2,1)
    for (i in 0..5) verify(MichiEvolutionMotion.incubationFrame((cycle*(i+.5)/6).toFloat())==expected[i])
    var prior=0
    for (i in 0..3400) {
        val frame=MichiEvolutionMotion.incubationFrame((cycle*i/3400).toFloat())
        verify(frame in 0..3)
        verify(abs(frame-prior)<=1)
        prior=frame
    }
    verify(MichiEvolutionMotion.incubationFrame(Float.NaN)==0)
    verify(MichiEvolutionMotion.incubationFrame(Float.NEGATIVE_INFINITY)==0)
    println("$checks comprobaciones de evolución y reloj de incubación correctas")
}
