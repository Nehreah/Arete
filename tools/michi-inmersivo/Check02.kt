package com.renea.arete_social.gui.tamagotchi
import java.io.File
import kotlin.math.abs
fun main(args: Array<String>) {
    var count=0
    fun verify(ok:Boolean, why:String) { check(ok){why}; count++ }
    val a=HabitatCell(1,1); val b=HabitatCell(2,1)
    val slop=HabitatTouchSlop(50f,50f,8f)
    verify(!slop.update(54f,53f),"jitter"); verify(!slop.update(58f,50f),"threshold")
    verify(slop.update(59f,50f),"drag"); verify(slop.update(50f,50f),"sticky drag")
    val f=HabitatDragTargets()
    f.sample(a); verify(f.poll(100)==a,"first"); verify(f.poll(200)==null,"same")
    f.sample(b); verify(f.poll(120)==null,"throttle"); verify(f.poll(120,true)==b,"release")
    verify(f.poll(121,true)==null,"duplicate"); f.sample(null); verify(f.poll(220)==null,"invalid")
    f.sample(a); verify(f.poll(230)==a,"return")
    val split=HabitatNavigation(3,3,intArrayOf(0,1,0,0,1,0,0,1,0))
    verify(HabitatRouteCursor(split).next(HabitatCell(0,0),HabitatCell(2,0))==null,"unreachable")
    verify(HabitatRouteCursor(split).next(HabitatCell(0,0),HabitatCell(1,0))==null,"blocked")
    verify(HabitatRouteCursor(split).next(a,a)==null,"same cell")
    val direct=HabitatTouchTransform(20f,-10f,5f,2f)
    verify(direct.cell(40f,30f,300,200)==HabitatCell(1,0),"density")
    for ((x,y) in listOf(-1f to 0f,0f to -1f,300f to 0f,0f to 200f,Float.NaN to 2f)) verify(direct.cell(x,y,300,200)==null,"outside")
    verify(direct.copy(scale=0f).cell(5f,5f,300,200)==null,"zero scale")
    for (line in File(args.single()).readLines()) {
        val (name,ws,hs,mask)=line.split('\t'); val w=ws.toInt(); val h=hs.toInt()
        val nav=HabitatNavigation(w,h,mask.map { it.digitToInt() }.toIntArray())
        val all=(0 until w*h).map { HabitatCell(it%w,it/w) }; val cells=all.filter(nav::walkable)
        for ((vw,vh) in listOf(640f to 360f,800f to 360f,960f to 720f)) for (density in listOf(1f,2f,3.5f)) for (c in cells) {
            val cam=HabitatCamera.immersive(c.x+.5f,c.y+.5f,w,h,vw,vh)
            val scale=minOf(vw/cam.width,vh/cam.height); val ox=(vw-cam.width*scale)/2-cam.x*scale; val oy=(vh-cam.height*scale)/2-cam.y*scale
            val t=HabitatTouchTransform(scale,ox,oy,density)
            verify(t.cell((ox+(c.x+.5f)*scale)*density,(oy+(c.y+.5f)*scale)*density,(vw*density).toInt(),(vh*density).toInt())==c,"$name camera $c")
        }
        for ((i,start) in cells.withIndex()) {
            var goal=cells[(i+cells.size/2)%cells.size]; val alternate=cells[(i+cells.size/3)%cells.size]
            val cursor=HabitatRouteCursor(nav); var at=start; var steps=0
            while (at!=goal) {
                val next=checkNotNull(cursor.next(at,goal)); verify(nav.walkable(next),"$name collision")
                verify(abs(next.x-at.x)+abs(next.y-at.y)==1,"$name cardinal step")
                at=next; steps++; if (steps==1) goal=alternate
                verify(steps<=cells.size+1,"$name bounded route")
            }
            verify(cursor.next(at,goal)==null,"$name stops")
        }
        for (blocked in all.filterNot(nav::walkable)) verify(HabitatRouteCursor(nav).next(cells.first(),blocked)==null,"$name obstacle")
        println("Mapa $name: ${cells.size} celdas; transformación y retarget correctos")
    }
    println("Fase 02: $count comprobaciones correctas")
}
