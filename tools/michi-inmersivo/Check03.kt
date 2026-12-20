package com.renea.arete_social.gui.tamagotchi

import java.io.File

fun main(args: Array<String>) {
    var checks = 0
    fun verify(value: Boolean, message: String) { check(value) { message }; checks++ }
    for (line in File(args.single()).readLines()) {
        val (name, ws, hs, mask) = line.split('\t')
        val w = ws.toInt(); val h = hs.toInt()
        val nav = HabitatNavigation(w, h, mask.map { it.digitToInt() }.toIntArray())
        val cells = (0 until w*h).map { HabitatCell(it%w, it/w) }
        val free = cells.filter(nav::walkable)
        for (origin in free.filterIndexed { i, _ -> i % 13 == 0 }) {
            for (target in cells + listOf(HabitatCell(-1,0), HabitatCell(w,h))) {
                val resting = HabitatWakeSequence.resting()
                val intent = resting.request(target,nav,origin)
                verify(intent.phase == HabitatWakePhase.REQUESTED, "$name request")
                val valid = nav.route(origin,target).isNotEmpty()
                verify(intent.goal == if (valid) target else null, "$name valid goal")
                val repeat = intent.request(null,nav,origin)
                verify(repeat == intent, "duplicate no new phase")
                val waiting = intent.confirmation(true)
                verify(waiting.phase == HabitatWakePhase.WAITING_STATE && waiting.goal == intent.goal, "confirmed waits")
                verify(waiting.finishGoal(nav,origin,true)==null, "cannot move before observed wake")
                val rising = waiting.observeAwake()
                verify(rising.phase == HabitatWakePhase.RISING && rising.showingWakePose, "rising")
                verify(rising.finishGoal(nav,origin,true)==null, "cannot move during pose")
                val changed = rising.request(origin,nav,origin)
                verify(changed.goal == origin && changed.phase == HabitatWakePhase.RISING, "retarget")
                verify(changed.request(HabitatCell(-1,-1),nav,origin) == changed, "keep goal")
                val exit = rising.startExit()
                verify(exit.phase == HabitatWakePhase.EXITING, "exit")
                verify(exit.finishGoal(nav,origin,true) == intent.goal, "revalidate")
                verify(exit.finishGoal(nav,origin,false)==null && exit.clearGoal().finishGoal(nav,origin,true)==null, "cancelled goal")
                verify(intent.confirmation(false)==resting, "rejected clears")
                verify(intent.observeAwake().confirmation(false)==intent.observeAwake(), "automatic race")
                verify(resting.observeAwake().startExit().finishGoal(nav,origin,true)==null, "automatic no goal")
                verify(HabitatWakeSequence.awake().request(target,nav,origin)==HabitatWakeSequence.awake(), "awake no wake")
            }
        }
        println("$name: ${free.size} celdas transitables")
    }
    val isolated = HabitatNavigation(3,1,intArrayOf(0,1,0))
    val origin=HabitatCell(0,0); val other=HabitatCell(2,0)
    verify(HabitatWakeSequence.resting().request(other,isolated,origin).goal==null,"unreachable")
    verify(HabitatWakeSequence(HabitatWakePhase.EXITING,other).finishGoal(isolated,origin,true)==null,"route changed")
    verify(BedMotion.WAKE_POSE_MS==480L && BedMotion.EXIT_MS==650,"timing")
    println("$checks comprobaciones JVM correctas (política de despertar y rutas; no Android)")
}
