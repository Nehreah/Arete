package com.renea.arete_social.gui.tamagotchi

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.renea.arete_social.R
import kotlin.math.roundToInt

/** Usa exactamente las piezas de Bug Eater, sin rotar texturas ni deformar el gato. */
@Composable
internal fun TunnelSprite(facing: HabitatFacing, pose: TunnelSpritePose, modifier: Modifier = Modifier) {
    val (headId, bodyId, tailId) = when (facing) {
        HabitatFacing.NORTH -> Triple(R.drawable.miau_pixel_head_n, R.drawable.miau_pixel_body_ns, R.drawable.miau_pixel_tail_s)
        HabitatFacing.SOUTH -> Triple(R.drawable.miau_pixel_head_s, R.drawable.miau_pixel_body_ns, R.drawable.miau_pixel_tail_n)
        HabitatFacing.EAST -> Triple(R.drawable.miau_pixel_head_e, R.drawable.miau_pixel_body_ew, R.drawable.miau_pixel_tail_w)
        HabitatFacing.WEST -> Triple(R.drawable.miau_pixel_head_w, R.drawable.miau_pixel_body_ew, R.drawable.miau_pixel_tail_e)
    }
    val head = ImageBitmap.imageResource(headId)
    val body = ImageBitmap.imageResource(bodyId)
    val tail = ImageBitmap.imageResource(tailId)
    val dx = when (facing) { HabitatFacing.EAST -> 1; HabitatFacing.WEST -> -1; else -> 0 }
    val dy = when (facing) { HabitatFacing.SOUTH -> 1; HabitatFacing.NORTH -> -1; else -> 0 }
    Canvas(modifier) {
        val side = (size.minDimension * pose.tileFraction).roundToInt().coerceAtLeast(1)
        val x = ((size.width - side) / 2f).roundToInt()
        val y = (size.height * .44f - side / 2f).roundToInt()
        for ((i, image) in listOf(tail, body, head).withIndex()) {
            drawImage(image, dstOffset = IntOffset(x + (i - 1) * dx * side, y + (i - 1) * dy * side),
                dstSize = IntSize(side, side), alpha = pose.opacity, filterQuality = FilterQuality.Medium)
        }
    }
}
