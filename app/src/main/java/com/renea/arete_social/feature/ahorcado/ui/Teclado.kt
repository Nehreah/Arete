package com.renea.arete_social.feature.ahorcado.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Las 27 letras jugables, en el orden del alfabeto español (con la Ñ entre la N y la O). */
val LETRAS_TECLADO: List<Char> = ALFABETO.toList()

/** Alto y ancho mínimos de cada tecla (accesibilidad). */
const val TECLA_MIN_DP = 48f
private const val SEPARACION_DP = 4f

/**
 * Cuántas teclas caben por fila sin bajar de [TECLA_MIN_DP] de ancho (entre 1 y 9).
 */
fun columnasTeclado(anchoDisponibleDp: Float): Int =
    ((anchoDisponibleDp + SEPARACION_DP) / (TECLA_MIN_DP + SEPARACION_DP)).toInt().coerceIn(1, 9)

private enum class EstadoTecla { Libre, Acertada, Fallada }

/**
 * Teclado propio con Ñ y teclas limpias y modernas.
 */
@Composable
fun Teclado(
    acertadas: Set<Char>,
    falladas: Set<Char>,
    habilitado: Boolean,
    onLetra: (Char) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val columnas = columnasTeclado(maxWidth.value)
        val separacion = SEPARACION_DP.dp
        val ancho: Dp = (maxWidth - separacion * (columnas - 1)) / columnas
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(separacion),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            for (fila in LETRAS_TECLADO.chunked(columnas)) {
                Row(horizontalArrangement = Arrangement.spacedBy(separacion, Alignment.CenterHorizontally)) {
                    for (letra in fila) {
                        val estado = when (letra) {
                            in acertadas -> EstadoTecla.Acertada
                            in falladas -> EstadoTecla.Fallada
                            else -> EstadoTecla.Libre
                        }
                        Tecla(letra, estado, habilitado && estado == EstadoTecla.Libre, ancho) { onLetra(letra) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Tecla(letra: Char, estado: EstadoTecla, activa: Boolean, ancho: Dp, onClick: () -> Unit) {
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    val forma = RoundedCornerShape(8.dp)
    val sprite = pixelAsset(when (estado) {
        EstadoTecla.Acertada -> "key_correct"
        EstadoTecla.Fallada -> "key_error"
        EstadoTecla.Libre -> if (activa) "key_normal" else "key_disabled"
    })
    val fondo: Color = when (estado) {
        EstadoTecla.Libre -> if (activa) neon.surfaceElevated else neon.surfaceDeep.copy(alpha = 0.55f)
        EstadoTecla.Acertada -> neon.success.copy(alpha = 0.18f)
        EstadoTecla.Fallada -> neon.neonRedFill.copy(alpha = 0.16f)
    }
    val borde: Color = when (estado) {
        EstadoTecla.Libre -> if (activa) neon.borderSubtle else neon.borderSubtle.copy(alpha = 0.35f)
        EstadoTecla.Acertada -> neon.success.copy(alpha = 0.75f)
        EstadoTecla.Fallada -> neon.neonRed.copy(alpha = 0.45f)
    }
    val textoColor = when (estado) {
        EstadoTecla.Libre -> if (activa) neon.textPrimary else neon.textSecondary.copy(alpha = 0.5f)
        EstadoTecla.Acertada -> neon.success
        EstadoTecla.Fallada -> neon.textSecondary.copy(alpha = 0.7f)
    }
    val descripcion = when (estado) {
        EstadoTecla.Libre -> "Letra $letra"
        EstadoTecla.Acertada -> "Letra $letra, acertada"
        EstadoTecla.Fallada -> "Letra $letra, fallada"
    }
    Box(
        modifier = Modifier
            .width(ancho)
            .height(TECLA_MIN_DP.dp)
            .clip(forma)
            .background(fondo)
            .border(1.dp, borde, forma)
            .semantics {
                contentDescription = descripcion
                if (!activa) disabled()
            }
            .clickable(enabled = activa, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.matchParentSize()) { pixel(sprite, 0, 0, size.width.toInt(), size.height.toInt()) }
        Text(
            text = letra.toString(),
            fontSize = 19.sp,
            fontWeight = if (estado == EstadoTecla.Fallada) FontWeight.Normal else FontWeight.Bold,
            color = textoColor,
            textDecoration = when (estado) {
                EstadoTecla.Acertada -> TextDecoration.Underline
                EstadoTecla.Fallada -> TextDecoration.LineThrough
                EstadoTecla.Libre -> null
            }
        )
    }
}
