import com.renea.arete_social.feature.miausnake.core.*
import com.renea.arete_social.feature.miausnake.ui.render.*
import com.renea.arete_social.feature.miausnake.ui.theme.BugGlitchCycle
import com.renea.arete_social.gui.tamagotchi.TunnelSpritePose
import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Fin
import com.renea.arete_social.feature.ahorcado.ui.expresionDePartida
fun main() {
    var checks = 0
    fun test(value: Boolean, context: String) { check(value) { context }; checks++ }
    fun move(c: Cell, d: Direction, w: Int, h: Int) = Cell(Math.floorMod(c.x+d.dx,w), Math.floorMod(c.y+d.dy,h))
    for (w in 5..9) for (h in 5..9) for (x in 0 until w) for (y in 0 until h) {
        val middle = Cell(x,y)
        for (d in Direction.entries) for (prev in Direction.entries) {
            val head = move(middle,d,w,h); val old = move(middle,prev.opposite,w,h)
            test(pixelHeadSlides(listOf(head,middle,old),d,w,h) == (prev == d), "Cabeza $w $h $d $prev")
            test(pixelTailSlides(old,middle,head,d,w,h) == (prev == d), "Cola $w $h $d $prev")
            test(!pixelTailSlides(middle,middle,head,d,w,h), "Crecimiento")
            test(!pixelTailSlides(null,middle,head,d,w,h), "Sin snapshot")
        }
    }
    for (i in 0..1000) {
        val p = i / 1000f; val pose = TunnelSpritePose.at(p)
        test(pose.opacity in 0f..1f, "Opacidad")
        test(pose.tileFraction in 0.16f..0.2151f, "Tamaño")
        test(pose.segmented == (p >= .32f), "Una sola silueta")
    }
    test(TunnelSpritePose.at(0f).opacity == 1f && !TunnelSpritePose.at(0f).segmented,"Inicio")
    test(TunnelSpritePose.at(1f).opacity == 0f && TunnelSpritePose.at(1f).segmented,"Final")
    test(TunnelSpritePose.at(-1f)==TunnelSpritePose.at(0f) && TunnelSpritePose.at(2f)==TunnelSpritePose.at(1f),"Clamp")
    for (i in 0..5) {
        val frames=(0L..5000L).map { BugGlitchCycle.frame(i,it) }
        test(frames.toSet()==setOf(0,1,2,3),"Glitch recurrente $i")
        test(frames.zipWithNext().count { it.first != it.second } > 8,"No depende de comer")
        for (t in listOf(Long.MIN_VALUE,-1L,0L,Long.MAX_VALUE)) test(BugGlitchCycle.frame(i,t) in 0..3,"Reloj extremo")
    }
    val start=Estado.nuevo("GATO"); val correct=start.copy(acertadas=setOf('A'),turnos=1); val wrong=correct.copy(falladas=setOf('X'),errores=1,turnos=2)
    test(expresionDePartida(start,start)=="normal","Inicial")
    test(expresionDePartida(start,correct)=="correct","Acierto")
    test(expresionDePartida(correct,wrong)=="error","Error")
    test(expresionDePartida(wrong,start)=="normal","Reinicio")
    test(expresionDePartida(wrong,start.copy(objetivo="MICHI"))=="normal","Cambio palabra")
    test(expresionDePartida(wrong,wrong.copy(fin=Fin.RESUELTO))=="victory","Victoria")
    test(expresionDePartida(wrong,wrong.copy(fin=Fin.SIN_TIEMPO))=="defeat","Tiempo")
    test(expresionDePartida(wrong,wrong.copy(fin=Fin.SIN_INTENTOS))=="defeat","Derrota")
    test(expresionDePartida(start,start.copy(turnos=1))=="normal","Turno sin acierto")
    println("OK: $checks comprobaciones de política visual (extremos, túnel, glitch y expresiones).")
}
