package com.renea.arete_social.gui.mapa

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal data class DiagnosticoRedCercanos(
    val permisoUbicacion: Boolean,
    val permisoBle: Boolean,
    val bluetoothActivo: Boolean,
    val permisoLan: Boolean,
    val detectados: Int,
    val detectadosLan: Int,
    val rutasBle: Int,
    val rutasLan: Int,
    val puenteInternetActivo: Boolean
) {
    private fun estado(activo: Boolean) = if (activo) "Sí" else "No"

    fun resumen(): String = """
        Permiso de ubicación: ${estado(permisoUbicacion)}
        Permiso de Bluetooth: ${estado(permisoBle)}
        Bluetooth activo: ${estado(bluetoothActivo)}
        Permiso de Wi-Fi local: ${estado(permisoLan)}
        Personas detectadas en Cercanos: $detectados
        Dispositivos detectados por Wi-Fi local: $detectadosLan
        Rutas autenticadas en Cercanos · Bluetooth: $rutasBle
        Rutas autenticadas en Cercanos · Wi-Fi local: $rutasLan
        Ruta por relay activa en Aréte: ${estado(puenteInternetActivo)}
    """.trimIndent()
}

@Composable
internal fun DialogoDiagnosticoRedCercanos(diagnostico: DiagnosticoRedCercanos, cerrar: () -> Unit) {
    val contexto = LocalContext.current
    val resumen = diagnostico.resumen()
    AlertDialog(
        onDismissRequest = cerrar,
        title = { Text("Diagnóstico de conexión") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(resumen)
                Text("El estado «Entregado» se comprueba en cada mensaje directo, cuando llega el recibo del destinatario.")
                Text("Si eliges compartir, solo se enviará el resumen que aparece arriba.")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val envio = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, resumen)
                }
                try {
                    contexto.startActivity(Intent.createChooser(envio, "Compartir diagnóstico de Aréte"))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(contexto, "No hay una app para compartir", Toast.LENGTH_SHORT).show()
                }
            }) { Text("Compartir resumen") }
        },
        dismissButton = { TextButton(onClick = cerrar) { Text("Cerrar") } }
    )
}
