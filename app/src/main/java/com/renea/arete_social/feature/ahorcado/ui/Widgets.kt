package com.renea.arete_social.feature.ahorcado.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.ahorcado.match.AhorcadoPeer
import com.renea.arete_social.feature.ahorcado.match.MotivoCierre

/** Botón del Ahorcado: ≥ 48 dp de alto y con texto (no depende del color ni de un icono). */
@Composable
fun BotonAhorcado(
    texto: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    principal: Boolean = false,
    habilitado: Boolean = true
) {
    val m = modifier.defaultMinSize(minHeight = 48.dp)
    if (principal) {
        Button(onClick = onClick, enabled = habilitado, modifier = m) { Text(texto, fontSize = 16.sp) }
    } else {
        OutlinedButton(onClick = onClick, enabled = habilitado, modifier = m) { Text(texto, fontSize = 16.sp) }
    }
}

/**
 * Tarjeta de elección (dificultad). La selección se dice con texto («✓ Elegida») y con el estado
 * «seleccionado» del lector de pantalla, no solo con el color.
 */
@Composable
fun TarjetaOpcion(
    titulo: String,
    detalle: String,
    elegida: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val esquema = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 72.dp)
            .clip(forma)
            .background(if (elegida) esquema.primaryContainer else esquema.surfaceVariant)
            .border(if (elegida) 2.dp else 1.dp, if (elegida) esquema.primary else esquema.outline, forma)
            .semantics {
                contentDescription = "$titulo. $detalle" + if (elegida) ". Elegida" else ""
                selected = elegida
            }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = if (elegida) "✓ $titulo" else titulo,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = if (elegida) esquema.onPrimaryContainer else esquema.onSurfaceVariant
        )
        Text(
            text = detalle,
            fontSize = 13.sp,
            color = if (elegida) esquema.onPrimaryContainer else esquema.onSurfaceVariant
        )
    }
}

@Composable
internal fun CajaAviso(texto: String, onEntendido: (() -> Unit)? = null) {
    val esquema = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(esquema.surfaceVariant)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(texto, fontSize = 14.sp, color = esquema.onSurfaceVariant)
        if (onEntendido != null) BotonAhorcado("Entendido", onEntendido)
    }
}

@Composable
internal fun ListaParesCercanos(
    peers: List<AhorcadoPeer>,
    enlazados: Int,
    sinEnlaceTexto: String,
    buscandoTexto: String,
    accionEtiqueta: (String) -> String,
    onElegir: (AhorcadoPeer) -> Unit
) {
    when {
        enlazados <= 0 -> CajaAviso(sinEnlaceTexto)
        peers.isEmpty() -> CajaAviso(buscandoTexto)
        else -> for (p in peers) {
            BotonAhorcado(
                texto = accionEtiqueta(p.displayName.ifBlank { "un teléfono cercano" }),
                onClick = { onElegir(p) },
                modifier = Modifier.fillMaxWidth(),
                principal = true
            )
        }
    }
}

internal fun textoCierreCercano(m: MotivoCierre?, otro: String, nombreModo: String, textoContenido: String): String = when (m) {
    MotivoCierre.RECHAZADO_POR_MI -> "Rechazaste el $nombreModo."
    MotivoCierre.RECHAZADO_POR_RIVAL -> "$otro rechazó el $nombreModo."
    MotivoCierre.CANCELADO_POR_MI -> "Saliste del $nombreModo."
    MotivoCierre.CANCELADO_POR_RIVAL -> "$otro salió del $nombreModo."
    MotivoCierre.OCUPADO -> "$otro está en otra partida ahora mismo."
    MotivoCierre.SIN_RESPUESTA -> "$otro no respondió a tiempo."
    MotivoCierre.PROTOCOLO -> "Algo salió mal con la conexión del $nombreModo. Inténtalo de nuevo."
    MotivoCierre.CONTENIDO_DISTINTO ->
        "Los dos teléfonos tienen versiones distintas de $textoContenido. Actualiza la app en los dos e inténtalo de nuevo."
    MotivoCierre.JUGADA_INVALIDA -> "Se recibió una jugada no válida y se cerró la partida."
    null -> ""
}
