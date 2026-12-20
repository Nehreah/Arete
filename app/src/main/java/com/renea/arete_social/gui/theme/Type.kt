package com.renea.arete_social.gui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Tipografía del sistema, sin fuentes externas ni textos rasterizados.
val Typography = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 38.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)
)

/**
 * Estilos para texto que se LEE con calma (cartas, cuentos, poemas). La tipografía con serifa
 * viene con el sistema, así que funciona sin conexión y sin añadir archivos de fuente.
 */
object TipografiaLectura {
    private val familia = androidx.compose.ui.text.font.FontFamily.Serif

    val cuerpo = TextStyle(fontFamily = familia, fontSize = 15.sp, lineHeight = 25.sp, letterSpacing = 0.1.sp)
    val vistaPrevia = TextStyle(fontFamily = familia, fontSize = 13.sp, lineHeight = 19.sp)
    val titulo = TextStyle(fontFamily = familia, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 23.sp)
    val firma = TextStyle(
        fontFamily = familia,
        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
}
