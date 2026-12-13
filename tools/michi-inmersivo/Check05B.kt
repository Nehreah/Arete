package com.renea.arete_social.gui.tamagotchi
import kotlin.math.abs
fun main() {
    var checks = 0
    fun verify(ok: Boolean) { check(ok); checks++ }
    verify((0..7).map(CareVisualMotion::terminalPose)==listOf(-1,0,1,2,3,2,0,-1))
    verify((0..7).filter(CareVisualMotion::contact)==listOf(2,3,4,5))
    var combos = 0
    for (stage in listOf("BEBE","NINO","ADULTO","ANCIANO")) for ((prop,width,aspect) in listOf(Triple("bowl",1f,34f/56),Triple("sun_food",1f,34f/56),Triple("fountain",2f,75f/88))) for (dir in listOf("NORTH","SOUTH","EAST","WEST")) {
        combos++
        val feet = when (dir) { "NORTH" -> 6.5f to 9f; "SOUTH" -> 6.5f to 7f; "EAST" -> 5.5f to 8f; else -> 6f+width+.5f to 8f }
        fun at(frame: Int, dx: Float=0f, dy: Float=0f) = CareVisualMotion.recipientOffset(stage,dir,prop,frame,feet.first+dx,feet.second+dy,6f+dx,7f+dy,width,aspect)!!
        verify(at(0)==CareVisualMotion.Shift(0f,0f) && at(7)==at(0))
        verify(at(1)==at(6))
        verify(at(1).x==at(2).x*.5f && at(1).y==at(2).y*.5f)
        verify((2..5).all { at(it)==at(2) })
        for (i in 0..7) {
            val a = at(i); val b = at(i,11f,-4f)
            verify(a.x.isFinite() && a.y.isFinite())
            verify(abs(a.x)<=.42f && abs(a.y)<=.42f)
            verify(when(dir) { "NORTH" -> a.y<=0; "SOUTH" -> a.y>=0; "EAST" -> a.x>=0; else -> a.x<=0 })
            verify(abs(a.x-b.x)<.00001f && abs(a.y-b.y)<.00001f)
        }
    }
    verify(CareVisualMotion.recipientOffset("HUEVO","NORTH","bowl",2,0f,0f,0f,0f,1f,1f)==null)
    verify(CareVisualMotion.recipientOffset("ADULTO","NORTH","bowl",2,Float.NaN,0f,0f,0f,1f,1f)==null)
    println("$checks comprobaciones correctas; $combos combinaciones etapa/dirección/recipiente (32 comida/agua + 16 solar)")
}
