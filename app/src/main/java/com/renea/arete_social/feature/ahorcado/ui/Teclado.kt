package com.renea.arete_social.feature.ahorcado.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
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
 * Cuántas teclas caben por fila sin bajar de [TECLA_MIN_DP] de ancho (entre 4 y 9). Con 360 dp
 * salen 6 columnas (5 filas); en pantallas anchas hasta 9 (3 filas exactas).
 */
fun columnasTeclado(anchoDisponibleDp: Float): Int =
    ((anchoDisponibleDp + SEPARACION_DP) / (TECLA_MIN_DP + SEPARACION_DP)).toInt().coerceIn(4, 9)

private enum class EstadoTecla { Libre, Acertada, Fallada }

/**
 * Teclado propio con Ñ. Una letra ya jugada queda inactiva y se distingue SIN depender del color:
 * las acertadas van subrayadas y en negrita, las falladas tachadas, y el lector de pantalla
 * anuncia «acertada» o «fallada». [habilitado] = false desactiva todo (pausa o partida terminada).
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
    val esquema = MaterialTheme.colorScheme
    val fondo: Color = when (estado) {
        EstadoTecla.Libre -> esquema.primaryContainer
        EstadoTecla.Acertada -> esquema.tertiaryContainer
        EstadoTecla.Fallada -> esquema.surfaceVariant
    }
    val textoColor: Color = when (estado) {
        EstadoTecla.Libre -> esquema.onPrimaryContainer
        EstadoTecla.Acertada -> esquema.onTertiaryContainer
        EstadoTecla.Fallada -> esquema.onSurfaceVariant.copy(alpha = 0.6f)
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
            .clip(RoundedCornerShape(10.dp))
            .background(if (activa || estado != EstadoTecla.Libre) fondo else fondo.copy(alpha = 0.5f))
            .semantics {
                contentDescription = descripcion
                if (!activa) disabled()
            }
            .clickable(enabled = activa, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = letra.toString(),
            fontSize = 20.sp,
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
