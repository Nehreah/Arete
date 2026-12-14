package com.renea.arete_social.gui.theme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

// Previews use a local theme without calling the session preference or the window controller.
@Preview(name = "Claro", widthDp = 360, heightDp = 800, showBackground = true)
@Preview(name = "Claro / fuente 200%", widthDp = 320, heightDp = 800, fontScale = 2f, showBackground = true)
@Composable
private fun DesignLightPreview() = DesignPreview(false)

@Preview(name = "Oscuro", widthDp = 360, heightDp = 800, showBackground = true)
@Preview(name = "Oscuro / fuente 200%", widthDp = 320, heightDp = 800, fontScale = 2f, showBackground = true)
@Composable
private fun DesignDarkPreview() = DesignPreview(true)

@Composable
private fun DesignPreview(dark: Boolean) {
    var selection by remember { mutableStateOf(0) }
    var value by remember { mutableStateOf("") }
    MaterialTheme(
        colorScheme = if (dark) AntiredDarkColorScheme else AntiredLightColorScheme,
        typography = Typography,
        shapes = AreteShapes
    ) {
        Surface {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RadarTopBar("Sistema visual", onAtras = {})
                SelectorPildoras(listOf("Cuentos", "Poemarios"), selection, { selection = it })
                RadarTextField(value, { value = it }, "Escribe un título")
                RadarButton("Publicar", {})
                RadarOutlinedButton("Cancelar", {})
                RadarButton("No disponible", {}, habilitado = false)
                AreteIllustratedEmptyState(PixelUiArt.michiOriginal, "Tu espacio de lectura", "Aquí aparecerán tus publicaciones cuando existan.")
                RadarCard { RadarBody("Contenido de ejemplo") }
            }
        }
    }
}
