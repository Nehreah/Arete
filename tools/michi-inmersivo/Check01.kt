package com.renea.arete_social.gui.tamagotchi

/** Prueba JVM de la política real de producción; no simula la ventana Android. */
fun main() {
    var count = 0
    fun expect(ok: Boolean, description: String) { check(ok) { description }; count++ }
    val normal = MichiOrientationMode.APP_NORMAL
    val habitat = MichiOrientationMode.HABITAT_LANDSCAPE
    val game = MichiOrientationMode.GAME_PORTRAIT
    val companion = MichiPetSurface.COMPANION
    val secondary = MichiPetSurface.SECONDARY
    val playing = MichiPetSurface.GAME
    val flags = listOf(false, true)
    for (requested in flags) for (settled in flags) for (moving in flags)
        for (ready in flags) for (overlay in flags) for (eligible in flags)
            for (surface in MichiPetSurface.values()) {
                val result = MichiOrientationPolicy.resolve(requested, settled, moving, ready, overlay, eligible, surface)
                val ownsWindow = requested && settled && !moving && ready && !overlay
                expect((result == habitat) == (ownsWindow && eligible && surface == companion),
                    "Horizontality contract: $requested/$settled/$moving/$ready/$overlay/$eligible/$surface")
                expect((result == game) == (ownsWindow && surface == playing), "Portrait game precedence")
                expect((result == normal) == (!ownsWindow || (surface != playing && (!eligible || surface != companion))), "Normal fallback")
            }
    // The actual tab ordering is Perfil(0), Mascota(1), Mapa(2), Comunidad(3), Chat(4).
    for (from in 0..4) for (to in 0..4) {
        val jump = MichiOrientationPolicy.jumpImmediately(from, to, 1)
        expect(jump == (kotlin.math.abs(to - from) > 1 || from == 1 || to == 1), "Navigation $from -> $to")
        if (from != 1 && to != 1 && minOf(from,to) < 1 && maxOf(from,to) > 1)
            expect(jump, "Crossing pet must jump directly")
    }
    fun mode(dest: Int, settled: Int, moving: Boolean, surface: MichiPetSurface = companion, eligible: Boolean = true) =
        MichiOrientationPolicy.resolve(dest == 1, settled == 1, moving, true, false, eligible, surface)
    for ((from,to) in listOf(2 to 0,0 to 2,0 to 3,3 to 0,0 to 4,4 to 0)) {
        // Simulate even a spurious settled state of the intermediate pet tab.
        for (intermediate in 0..4) for (moving in flags)
            expect(mode(to, intermediate, moving) == normal, "Normal path $from -> $to through $intermediate")
    }
    expect(mode(1,2,true) == normal, "Entering pet before settle")
    expect(mode(1,1,false) == habitat, "Pet settled")
    expect(mode(1,1,false,playing) == game, "Open game")
    expect(mode(1,1,false,playing,false) == game, "Legacy game")
    expect(mode(1,1,false,secondary) == normal, "Spaces/progress")
    expect(mode(1,1,false) == habitat, "Return from game")
    expect(mode(0,1,false) == normal, "Leave pet before pager moves")
    expect(mode(4,1,true,playing) == normal, "Obsolete game surface cannot own window")
    expect(mode(1,1,false,companion,false) == normal, "Egg/other species")
    println("$count comprobaciones JVM de política de orientación correctas")
}
