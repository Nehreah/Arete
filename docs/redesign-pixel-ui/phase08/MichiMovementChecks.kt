package com.renea.arete_social.gui.tamagotchi
import kotlin.math.abs
fun main() {
    var passed=0
    fun test(name:String, body:()->Unit) { body(); println("OK $name"); passed++ }
    fun near(a:Float,b:Float,eps:Float=.003f) { check(abs(a-b)<=eps) { "$a != $b" } }
    fun nav(w:Int=100,h:Int=100,walls:Set<HabitatCell> = emptySet())=HabitatNavigation(w,h,IntArray(w*h){if(HabitatCell(it%w,it/w) in walls) 1 else 0})
    fun controller(n:HabitatNavigation=nav())=MichiMovementController(MichiCollisionResolver(n))
    val start=MichiPoint(40.5f,40.5f); val east=MichiPoint(1f,0f)
    test("origen libre y densidad 1/2/3") {
        for(d in listOf(1f,2f,3f)) for(o in listOf(MichiPoint.ZERO,MichiPoint(300f,20f),MichiPoint(20f,600f),MichiPoint(300f,600f))) {
            val j=InvisibleJoystick(o,d); check(j.vector(o)==MichiPoint.ZERO); check(j.vector(o+MichiPoint(8*d,0f))==MichiPoint.ZERO)
            near(j.vector(o+MichiPoint(28*d,0f)).x,.5f); near(j.vector(o+MichiPoint(100*d,0f)).x,1f)
        }
    }
    test("ocho direcciones y diagonal normalizada") {
        for(x in -1..1) for(y in -1..1) if(x!=0||y!=0) {
            val v=InvisibleJoystick(MichiPoint.ZERO,1f).vector(MichiPoint(x*80f,y*80f)); near(v.length,1f)
            val m=controller().step(start,v,.05f,MichiHeading.SOUTH); near((m.point-start).length,.2f)
            if(x!=0) check((m.point.x-start.x)*x>0f); if(y!=0) check((m.point.y-start.y)*y>0f)
        }
    }
    test("vector sostenido 5 segundos a 30/60/120Hz") {
        val results=listOf(30,60,120).map { hz ->
            val c=controller(); var p=start; val v=InvisibleJoystick(MichiPoint.ZERO,2f).vector(MichiPoint(96f,0f))
            repeat(hz*5){p=c.step(p,v,1f/hz,MichiHeading.EAST).point}; near(p.x,start.x+20f,.02f); near(p.y,start.y); p.x
        }; near(results.max()-results.min(),0f,.02f)
    }
    test("intensidad proporcional") {
        val c=controller(); val half=InvisibleJoystick(MichiPoint.ZERO,1f).vector(MichiPoint(28f,0f)); near((c.step(start,half,.05f,MichiHeading.EAST).point-start).length,.1f)
    }
    test("regreso al origen, reposo y fracción de celda") {
        val c=controller(); val p=c.step(start,east,.031f,MichiHeading.EAST).point; check(p.x%1f!=.5f)
        repeat(120){val m=c.step(p,MichiPoint.ZERO,.05f,MichiHeading.EAST); check(m.point==p&&m.walkFrame==null&&m.heading==MichiHeading.EAST)}
        val slop=HabitatTouchSlop(10f,10f,8f); check(slop.update(20f,10f)); check(slop.update(10f,10f))
    }
    test("inversión y orientación estable en diagonal") {
        val c=controller(); val m=c.step(start,east,.05f,MichiHeading.SOUTH); check(m.heading==MichiHeading.EAST)
        val n=c.step(m.point,MichiPoint(-1f,0f),.05f,m.heading); check(n.heading==MichiHeading.WEST); near(n.point.x,start.x)
        check(c.step(start,MichiPoint(.7f,.71f),.05f,MichiHeading.EAST).heading==MichiHeading.EAST)
        check(c.step(start,MichiPoint(.7f,.71f),.05f,MichiHeading.SOUTH).heading==MichiHeading.SOUTH)
    }
    test("pared y deslizamiento lateral") {
        val n=nav(8,8,(0..7).map{HabitatCell(4,it)}.toSet()); val c=controller(n); var p=MichiPoint(3.5f,2.5f)
        repeat(30){p=c.step(p,MichiPoint(1f,.5f),.05f,MichiHeading.EAST).point}; check(p.x<3.83f&&p.y>3.5f&&MichiCollisionResolver(n).valid(p))
    }
    test("esquina diagonal no atraviesa obstáculos") {
        val n=nav(8,8,setOf(HabitatCell(3,2),HabitatCell(2,3))); val c=controller(n); var p=MichiPoint(2.5f,2.5f)
        repeat(80){p=c.step(p,MichiPoint(1f,1f),.05f,MichiHeading.EAST).point}; check(p.x<2.83f&&p.y<2.83f&&MichiCollisionResolver(n).valid(p))
    }
    test("límites y pausa larga") {
        val c=controller(nav(4,4)); var p=MichiPoint(.5f,.5f); repeat(100){p=c.step(p,MichiPoint(-1f,0f),.05f,MichiHeading.WEST).point}; check(p.x>=.18f)
        near(c.step(MichiPoint(1.5f,1.5f),east,5f,MichiHeading.EAST).point.x,1.7f); check(c.step(p,east,Float.NaN,MichiHeading.EAST).point==p)
    }
    test("fotogramas ligados al recorrido y reposo bloqueado") {
        val c=controller(nav(6,6)); var p=MichiPoint(1.5f,1.5f); val frames=mutableSetOf<Int>()
        repeat(100){val m=c.step(p,east,.05f,MichiHeading.EAST); p=m.point; m.walkFrame?.let{frames.add(it)}}
        check(frames==setOf(0,1,2,3)); check(c.step(p,east,.05f,MichiHeading.EAST).walkFrame==null)
    }
    test("cámara: zona muerta, convergencia y límites") {
        val a=MichiPoint(3f,3f); check(!MichiCameraFollow.needsFollow(a,a+MichiPoint(.1f,0f))); var p=a; val goal=MichiPoint(7f,3f)
        repeat(120){val next=MichiCameraFollow.step(p,goal,1f/60f); check(next.x>=p.x&&next.x<=goal.x); p=next}; check(!MichiCameraFollow.needsFollow(p,goal)); check(p.x>6.7f)
        val camera=HabitatCamera.immersive(.2f,.2f,20,12,1000f,500f); check(camera.x>=0f&&camera.y>=0f)
    }
    test("rutas cardinales conservadas") {
        val n=nav(4,4,setOf(HabitatCell(1,0))); val path=n.route(HabitatCell(0,0),HabitatCell(2,0)); check(path.size==5&&path.all(n::walkable))
    }
    println("$passed/12 pruebas Kotlin ejecutadas")
}
