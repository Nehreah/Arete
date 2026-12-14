package com.renea.arete_social.gui.mapa

fun main() {
    var passed = 0
    fun test(name: String, check: () -> Unit) { check(); passed++; println("OK: $name") }
    val ids = (1..15).map { "cat-$it" }
    val assigned = MichiMapPalette.assign(ids, emptyMap())
    test("15 marcadores: sin duplicados") { check(assigned.size == 15 && assigned.values.toSet().size == 15) }
    test("16 paletas distintas") { check(MichiMapPalette.assign(ids + "extra", emptyMap()).values.toSet().size == 16) }
    test("Estabilidad ante reordenación") { check(MichiMapPalette.assign(ids.reversed(), assigned) == assigned) }
    test("Conserva colores de los que permanecen") {
        val next = MichiMapPalette.assign(ids.drop(4) + listOf("nuevo1", "nuevo2", "nuevo3"), assigned)
        check(ids.drop(4).all { next[it] == assigned[it] }); check(next.values.toSet().size == next.size)
    }
    test("Colisiones de hash Aa/BB") {
        check("Aa".hashCode() == "BB".hashCode()); check(MichiMapPalette.assign(listOf("Aa", "BB"), emptyMap()).values.toSet().size == 2)
    }
    test("Determinismo y sin duplicar ids") { check(MichiMapPalette.assign(ids + ids, emptyMap()) == assigned) }
    test("Repara asignaciones inválidas") { val next = MichiMapPalette.assign(ids, mapOf(ids[0] to -1, ids[1] to 5, ids[2] to 5)); check(next.values.toSet().size == 15 && next.values.all { it in 0..15 }) }
    test("Todos los fotogramas de caminata") {
        for (east in listOf(false, true)) {
            val frames = (0..3).map { MichiMapPalette.frame(true, east, false, it / 8f, "test") }.toSet()
            check(frames == if (east) (2..5).toSet() else (7..10).toSet())
        }
    }
    test("Reposo y ficha frontal") { check(MichiMapPalette.frame(false,true,false,1f,"x") == 1); check(MichiMapPalette.frame(false,false,false,1f,"x") == 6); check(MichiMapPalette.frame(true,false,true,1f,"x") == 0) }
    test("Tiempo inválido y negativo") { check(MichiMapPalette.frame(true,true,false,Float.NaN,"x") == 1); check(MichiMapPalette.frame(true,true,false,-1f,"x") in 2..5) }
    println("TOTAL: $passed/10")
}
