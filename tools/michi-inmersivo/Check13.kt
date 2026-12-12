package com.renea.arete_social.gui.tamagotchi

import kotlin.random.Random
import kotlin.math.abs

/** Ejecutable JVM independiente de Android. No simula Compose ni el repositorio. */
fun main() {
    var checks = 0
    fun verify(value: Boolean, message: String) { check(value) { message }; checks++ }
    val random = Random(1307)
    repeat(16) {
        val w = 12; val h = 9
        val blocked = IntArray(w*h) { if (random.nextInt(5)==0) 1 else 0 }
        val start = HabitatCell(random.nextInt(w), random.nextInt(h))
        blocked[start.y*w+start.x] = 0
        val nav = HabitatNavigation(w,h,blocked)
        val distances = nav.distances(start,5)
        for (y in 0 until h) for (x in 0 until w) {
            val goal = HabitatCell(x,y)
            val route = nav.route(start,goal)
            val expected = (route.size-1).takeIf { it in 0..5 }
            verify(distances[goal] == expected, "Distancia $start -> $goal")
        }
        repeat(12) {
            val target = HabitatAutonomy.destination(nav,start,setOf(HabitatCell(0,0)),emptyList(),random)
            if (target != null) verify(target != HabitatCell(0,0) && nav.route(start,target).size in 3..6,"Autonomía")
            else verify(distances.none { (c,d) -> d in 2..5 && c != HabitatCell(0,0) && abs(c.x-start.x)<=4 && abs(c.y-start.y)<=4 },"Sin destino")
        }
    }
    val small = HabitatNavigation(2,2,intArrayOf(0,1,1,0))
    verify(small.distances(HabitatCell(0,0),5)==mapOf(HabitatCell(0,0) to 0),"Isla")
    verify(small.distances(HabitatCell(1,0),5).isEmpty(),"Origen bloqueado")
    verify(small.distances(HabitatCell(-1,0),5).isEmpty(),"Fuera del mapa")
    verify(small.distances(HabitatCell(0,0),0).size==1,"Límite cero")
    for ((id,ms) in mapOf("bowl" to 6400L,"sun_food" to 7680L,"fountain" to 5760L,"scratch" to 7680L,"terminal" to 7040L,"medical_station" to 6400L)) {
        val t = HabitatInteractionTimeline.forProp(id)!!
        verify(t.durationMs==ms,"Duración $id")
        verify(t.frames.take(2)==listOf(0,1),"Entrada $id")
        verify(t.frames.takeLast(2)==listOf(6,7),"Salida $id")
        verify(t.frames.count { it==3 }==t.cycles,"Ciclos $id")
        verify(t.frames.indices.map(t::foodLevel).distinct()==listOf(0,1,2,3),"Niveles $id")
    }
    for ((w,h) in listOf(800f to 360f,1920f to 1080f,1024f to 768f,2500f to 700f)) {
        for ((x,y) in listOf(.5f to .5f,10.5f to 6.5f,19.5f to 11.5f,7.23f to 5.63f)) {
            val c=HabitatCamera.immersive(x,y,20,12,w,h)
            verify(c.x>=0 && c.y>=0 && c.x+c.width<=20.001f && c.y+c.height<=12.001f,"Límites")
            verify(abs(w/c.width-h/c.height)<.001f,"Escala uniforme")
            verify(x in c.x..(c.x+c.width) && y in c.y..(c.y+c.height),"Seguimiento")
        }
    }
    verify(TunnelMotion.at(0f).alpha==1f && TunnelMotion.at(1f).alpha==0f,"Túnel")
    verify(BedMotion.anchor(2f,5f,.5f)==3.5f,"Cama")
    verify(MedicalScan.active(3) && !MedicalScan.active(7),"Estación médica")
    println("$checks comprobaciones JVM correctas")
}
