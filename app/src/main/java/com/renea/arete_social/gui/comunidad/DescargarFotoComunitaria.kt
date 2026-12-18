package com.renea.arete_social.gui.comunidad

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun DescargarFotoComunitaria(descargar: suspend () -> Boolean) {
    val scope = rememberCoroutineScope()
    var descargando by remember { mutableStateOf(false) }
    var fallo by remember { mutableStateOf(false) }
    TextButton(enabled = !descargando, onClick = {
        descargando = true
        fallo = false
        scope.launch {
            try {
                fallo = !descargar()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fallo = true
            } finally {
                descargando = false
            }
        }
    }) {
        Text(if (descargando) "Descargando por Wi-Fi…" else "Descargar foto en alta calidad")
    }
    if (fallo) {
        Text("No se pudo descargar la foto por Wi-Fi local.", color = MaterialTheme.colorScheme.error)
    }
}
