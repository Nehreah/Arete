package com.renea.arete_social.feature.ahorcado.ui

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

@Composable
internal fun pixelAsset(name: String): ImageBitmap? {
    val assets = LocalContext.current.assets
    return remember(assets, name) {
        runCatching { assets.open("ahorcado/pixel/$name.png").use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
    }
}

internal fun DrawScope.pixel(image: ImageBitmap?, x: Int, y: Int, w: Int, h: Int) {
    if (image != null && w > 0 && h > 0) drawImage(image, dstOffset = IntOffset(x,y), dstSize = IntSize(w,h), filterQuality = FilterQuality.None)
}
