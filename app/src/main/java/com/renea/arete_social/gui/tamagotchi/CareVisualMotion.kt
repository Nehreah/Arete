package com.renea.arete_social.gui.tamagotchi

/** Coordenadas puramente visuales, en casillas. No modifica rutas, inventario ni estado. */
internal object CareVisualMotion {
    const val anchorY = 59f
    private const val spriteTiles = 3f * .14f * 3.4f
    data class Shift(val x: Float, val y: Float)
    private data class Contact(val sideX: Int, val sideY: Int, val frontY: Int, val backY: Int)
    // Marcadores aproximados medidos en el fotograma de contacto 02 del sprite 64x64.
    // Norte usa el borde visible de la cabeza, nunca dibuja una boca en la nuca.
    private val markers = mapOf(
        "BEBE" to Contact(48, 43, 56, 36),
        "NINO" to Contact(51, 40, 56, 32),
        "ADULTO" to Contact(55, 35, 53, 24),
        "ANCIANO" to Contact(55, 36, 55, 26)
    )
    /** -1 = reposo; 00 = aproximación; 01 y 03 = patas alternadas; 02 = retorno. */
    fun terminalPose(frame: Int): Int = when (frame) {
        1, 6 -> 0
        2 -> 1
        3, 5 -> 2
        4 -> 3
        else -> -1
    }
    fun contact(frame: Int) = frame in 2..5
    fun recipientOffset(stage: String, facing: String, prop: String, frame: Int,
                        footX: Float, footY: Float, propX: Float, propY: Float,
                        width: Float, aspect: Float): Shift? {
        val marker = markers[stage] ?: return null
        if (prop !in setOf("bowl", "sun_food", "fountain") || facing !in setOf("NORTH", "SOUTH", "EAST", "WEST")) return null
        if (!listOf(footX, footY, propX, propY, width, aspect).all { it.isFinite() } || width !in 1f..2f || aspect <= 0f) return null
        val weight = when (frame) { 1, 6 -> .5f; in 2..5 -> 1f; else -> 0f }
        if (weight == 0f) return Shift(0f, 0f)
        val px = when (facing) { "EAST" -> marker.sideX; "WEST" -> 64-marker.sideX; else -> 32 }
        val py = when (facing) { "NORTH" -> marker.backY; "SOUTH" -> marker.frontY; else -> marker.sideY }
        val mouthX = footX + (px - 32f) * spriteTiles / 64f
        val mouthY = footY + (py - anchorY) * spriteTiles / 64f
        val height = width * aspect
        // Borde próximo del cuenco o estanque, no el centro de todo el mueble.
        val tx = when (facing) { "EAST" -> propX + width * .17f; "WEST" -> propX + width * .83f; else -> footX.coerceIn(propX + width*.25f, propX + width*.75f) }
        val ty = propY + 1f - height * when (facing) { "NORTH" -> .26f; "SOUTH" -> .79f; else -> .53f }
        // Limitar el desplazamiento visual hacia el contacto; nunca mover la casilla real.
        val dx = when (facing) { "EAST" -> (tx-mouthX).coerceIn(0f,.42f); "WEST" -> (tx-mouthX).coerceIn(-.42f,0f); else -> (tx-mouthX).coerceIn(-.20f,.20f) }
        val dy = when (facing) { "NORTH" -> (ty-mouthY).coerceIn(-.42f,0f); "SOUTH" -> (ty-mouthY).coerceIn(0f,.42f); else -> (ty-mouthY).coerceIn(-.20f,.20f) }
        return Shift(dx*weight,dy*weight)
    }
}
