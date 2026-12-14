package com.renea.arete_social.gui.theme

import androidx.compose.ui.graphics.Color

// ============================================================
// PALETA "RADAR" — fuente única de verdad para el estilo visual
// de toda la app (nacido en MapaScreen, reutilizado por
// RadarComponents.kt en el resto de pantallas).
// ============================================================

val RadarBlack = Color(0xFF171717)
val RadarDark = Color(0xFF202020)
val RadarPanel = Color(0xFFFFFFFF)

// Tokens heredados: se conservan los nombres para evitar romper pantallas
// antiguas mientras se migra gradualmente al sistema de diseño nuevo.
val RadarGreen = Color(0xFFD92332)
val RadarGreenBright = Color(0xFFFF646E)
val RadarGreenDark = Color(0xFF9F1723)

val RadarText = Color(0xFF171717)
val RadarMuted = Color(0xFF5F5F5F)
val RadarError = Color(0xFFB3261E)

// Colores de visibilidad, usados por VisibilidadSelector (feature/auth).
val AntiredVerde = Color(0xFF2E7D32)   // Visibilidad.VISIBLE
val AntiredAmbar = Color(0xFFF9A825)   // Visibilidad.APROXIMADA
val AntiredRojo = Color(0xFFC62828)    // Visibilidad.INVISIBLE

// Compatibilidad: los nombres históricos Antired* ahora leen los tokens de marca.
// Los colores de error, visibilidad, presencia y pines conservan su significado.
val AntiredDarkBackground = PixelUiTokens.DarkBackground
val AntiredDarkSurface = PixelUiTokens.DarkSurface
val AntiredDarkSurfaceBorder = PixelUiTokens.DarkOutline
val AntiredDarkPrimary = PixelUiTokens.DarkPrimary
val AntiredDarkPrimaryStrong = PixelUiTokens.DarkStrong
val AntiredDarkOnBackground = PixelUiTokens.DarkText
val AntiredDarkOnSurfaceMuted = PixelUiTokens.DarkMuted
val AntiredDarkOnPrimary = PixelUiTokens.DarkOnPrimary
val AntiredDarkError = Color(0xFFFFB4AB)
val AntiredOnlineDot = Color(0xFFFF646E)

val AntiredLightBackground = PixelUiTokens.LightBackground
val AntiredLightSurface = PixelUiTokens.LightSurface
val AntiredLightSurfaceBorder = PixelUiTokens.LightOutline
val AntiredLightPrimary = PixelUiTokens.LightPrimary
val AntiredLightPrimaryStrong = PixelUiTokens.LightStrong
val AntiredLightOnBackground = PixelUiTokens.LightText
val AntiredLightOnSurfaceMuted = PixelUiTokens.LightMuted
val AntiredLightOnPrimary = PixelUiTokens.LightOnPrimary
val AntiredLightError = Color(0xFFB3261E)

// Usados por indicadores de actividad heredados: no cambiar en una migración de marca.
val AntiredGreenAccent = Color(0xFFFF646E)
val AntiredGreenStrong = Color(0xFFD92332)
val AntiredNightBackground = AntiredDarkBackground
val AntiredNightSurface = AntiredDarkSurface
val AntiredNightSurfaceBorder = AntiredDarkSurfaceBorder
val AntiredNightOnBackground = AntiredDarkOnBackground
val AntiredNightOnSurfaceMuted = AntiredDarkOnSurfaceMuted
val AntiredDayBackground = AntiredLightBackground
val AntiredDaySurface = AntiredLightSurface
val AntiredDaySurfaceBorder = AntiredLightSurfaceBorder
val AntiredDayPrimary = AntiredLightPrimary
val AntiredDayPrimaryStrong = AntiredLightPrimaryStrong
val AntiredDayOnBackground = AntiredLightOnBackground
val AntiredDayOnSurfaceMuted = AntiredLightOnSurfaceMuted

// Pines semánticos de mapa (fijos, no dependen del tema ni del ciclo)
val PinAvistamientoColor = Color(0xFFF2A649)
val PinEventoColor       = Color(0xFF7C6FD9)

// Colores de categoría de Comunidad: monocromía de marca.
// Se conservan los nombres públicos para compatibilidad con pantallas antiguas.
// Los componentes nuevos deben preferir MaterialTheme.colorScheme para adaptarse al tema.
val CategoriaPsicologiaBg        = PixelUiTokens.LightSelection
val CategoriaPsicologiaIcono     = PixelUiTokens.LightPrimary
val CategoriaBibliotecaBg        = PixelUiTokens.LightSelection
val CategoriaBibliotecaIcono     = PixelUiTokens.LightPrimary
val CategoriaUniversidadBg       = PixelUiTokens.LightSelection
val CategoriaUniversidadIcono    = PixelUiTokens.LightPrimary
val CategoriaSostenibilidadBg    = PixelUiTokens.LightSelection
val CategoriaSostenibilidadIcono = PixelUiTokens.LightPrimary
val CategoriaTecnologiaBg        = PixelUiTokens.LightSelection
val CategoriaTecnologiaIcono     = PixelUiTokens.LightPrimary

// Colores de marca de la barra de navegación inferior (fijos, no dependen del tema)
val TabPerfilColor    = Color(0xFFD92332)
val TabMascotaColor   = Color(0xFFD92332)
val TabMapaColor      = Color(0xFFD92332)
val TabComunidadColor = Color(0xFFD92332)
val TabChatColor      = Color(0xFFD92332)

// Paleta CyberSolarPunk de la mascota (referencia — los valores reales viven en
// CyberColors dentro de PetCanvas.kt, que ya fue realineado a estos hex exactos).
val CyberVisorMint        = Color(0xFF4ADE80)
val CyberCoreTeal         = Color(0xFF2DD4BF)
val CyberEarBlue          = Color(0xFF5B9FE0)
val CyberPawAmber         = Color(0xFFF0B94A)
val CyberFurAccentOrange  = Color(0xFFE8823C)
val CyberTailMagenta      = Color(0xFFE85FA0)
