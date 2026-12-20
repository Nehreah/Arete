package com.renea.arete_social.gui.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import com.renea.arete_social.R

/** Design tokens shared by Material, Radar and the pixel art presentation. */
internal object PixelUiTokens {
    val LightBackground = Color(0xFFF6F0FC)
    val LightSurface = Color(0xFFFFFAFF)
    val LightText = Color(0xFF29154F)
    val LightPrimary = Color(0xFF6824D0)
    val LightSelection = Color(0xFFDEC3FA)
    val DarkBackground = Color(0xFF171129)
    val DarkSurface = Color(0xFF281D40)
    val DarkText = Color(0xFFF0E7FA)
    val DarkPrimary = Color(0xFFC3A1FF)
    val DarkSelection = Color(0xFF54347D)
    val LightOutline = Color(0xFF79569F)
    val DarkOutline = Color(0xFFA58AC8)
    val LightMuted = Color(0xFF58456E)
    val DarkMuted = Color(0xFFDDCBEF)
    val LightOnPrimary = Color.White
    val DarkOnPrimary = Color(0xFF29154F)
    val LightOnSelection = LightText
    val DarkOnSelection = DarkText
    val LightSurfaceVariant = Color(0xFFEDE1F8)
    val DarkSurfaceVariant = Color(0xFF35254D)
    val LightOutlineVariant = Color(0xFFD4BDEB)
    val DarkOutlineVariant = Color(0xFF67517E)
    val LightStrong = Color(0xFF54209D)
    val DarkStrong = Color(0xFFD8C2FF)
    val MichiEnergy = Color(0xFF49DDF2)
    val AmbientLight = Color(0xFFFFE6A0)
    val HeaderShade = Color(0xFF211239)
}

/** Original sprite, used only as decoration, not the user's pet state or avatar. */
internal object PixelUiArt {
    @DrawableRes val michiOriginal: Int = R.drawable.michi_adult_idle_south
    @DrawableRes val michiBack: Int = R.drawable.michi_adult_idle_north
    @DrawableRes val michiRostroMarca: Int = R.drawable.ui_michi_nav_face
}

@Composable
internal fun PixelArtImage(
    @DrawableRes resource: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val image = ImageBitmap.imageResource(resource)
    Image(
        painter = BitmapPainter(image, filterQuality = FilterQuality.None),
        contentDescription = null,
        modifier = modifier,
        contentScale = contentScale
    )
}
