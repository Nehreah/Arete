package com.renea.arete_social.gui.comunidad

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.renea.arete_social.domain.model.CambioFotoPublicacion
import com.renea.arete_social.gui.media.ImportarImagen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun EditarPublicacionComunitaria(
    textoActual: String,
    tieneFoto: Boolean,
    alGuardar: suspend (String, CambioFotoPublicacion) -> Unit,
    alRetirar: suspend () -> Unit
) {
    var abierto by remember { mutableStateOf(false) }
    TextButton(onClick = { abierto = true }) { Text("Editar") }
    if (!abierto) return

    var texto by remember { mutableStateOf(textoActual) }
    var guardando by remember { mutableStateOf(false) }
    var importandoFoto by remember { mutableStateOf(false) }
    var cambioFoto by remember { mutableStateOf<CambioFotoPublicacion>(CambioFotoPublicacion.Conservar) }
    var confirmarRetiro by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val selectorFoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            importandoFoto = true
            error = null
            scope.launch {
                try {
                    cambioFoto = CambioFotoPublicacion.Reemplazar(ImportarImagen.jpeg(context, uri, 1600, 1024 * 1024, 82))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = e.message ?: "No se pudo preparar la foto."
                } finally {
                    importandoFoto = false
                }
            }
        }
    }
    val ocupado = guardando || importandoFoto
    AlertDialog(
        onDismissRequest = { if (!guardando) abierto = false },
        title = { Text(if (confirmarRetiro) "Retirar publicación" else "Editar publicación") },
        text = {
            Column {
                if (confirmarRetiro) {
                    Text("La publicación se retirará aquí. Los demás dispositivos aplicarán la baja al recibirla.")
                } else {
                    OutlinedTextField(
                        value = texto,
                        onValueChange = {
                            texto = it
                            error = null
                        },
                        enabled = !guardando,
                        label = { Text("Texto") }
                    )
                    Row {
                        TextButton(enabled = !ocupado, onClick = { selectorFoto.launch("image/*") }) {
                            Text(if (tieneFoto) "Reemplazar foto" else "Añadir foto")
                        }
                        if (tieneFoto && cambioFoto == CambioFotoPublicacion.Conservar) {
                            TextButton(enabled = !ocupado, onClick = {
                                error = null
                                cambioFoto = CambioFotoPublicacion.Quitar
                            }) { Text("Quitar") }
                        }
                    }
                    if (cambioFoto != CambioFotoPublicacion.Conservar) {
                        Text(if (cambioFoto is CambioFotoPublicacion.Reemplazar) "Foto nueva seleccionada." else "Se quitará la foto.")
                        TextButton(enabled = !ocupado, onClick = {
                            error = null
                            cambioFoto = CambioFotoPublicacion.Conservar
                        }) { Text("Deshacer cambio de foto") }
                    }
                    TextButton(enabled = !ocupado, onClick = {
                        error = null
                        confirmarRetiro = true
                    }) { Text("Retirar de la comunidad", color = MaterialTheme.colorScheme.error) }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            val hayCambios = texto.trim() != textoActual || cambioFoto != CambioFotoPublicacion.Conservar
            TextButton(enabled = !ocupado && (confirmarRetiro || hayCambios), onClick = {
                guardando = true
                scope.launch {
                    try {
                        if (confirmarRetiro) alRetirar() else alGuardar(texto, cambioFoto)
                        abierto = false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = e.message ?: "No se pudo guardar el cambio."
                    } finally {
                        guardando = false
                    }
                }
            }) { Text(if (confirmarRetiro) "Retirar" else "Guardar") }
        },
        dismissButton = {
            TextButton(enabled = !guardando, onClick = {
                if (confirmarRetiro) {
                    error = null
                    confirmarRetiro = false
                } else abierto = false
            }) { Text("Cancelar") }
        }
    )
}
