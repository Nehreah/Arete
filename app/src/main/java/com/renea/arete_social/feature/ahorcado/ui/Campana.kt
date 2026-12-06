package com.renea.arete_social.feature.ahorcado.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.feature.ahorcado.campaign.CatalogoCampana
import com.renea.arete_social.feature.ahorcado.campaign.Mundo
import com.renea.arete_social.feature.ahorcado.campaign.NivelSpec
import com.renea.arete_social.feature.ahorcado.campaign.ProgresoCampana
import com.renea.arete_social.feature.ahorcado.campaign.ReglaEstrellas
import com.renea.arete_social.feature.ahorcado.campaign.etiqueta
import com.renea.arete_social.feature.ahorcado.campaign.textoEstrellas
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance

/** Alto mínimo de cada casilla de nivel (≥ 48 dp para el dedo y el lector de pantalla). */
private const val CASILLA_MIN_DP = 64

/**
 * Mapa de la campaña: cuatro mundos de cinco niveles con candados y estrellas, y debajo el detalle del
 * nivel elegido con sus dos formas de jugarlo («con Michi» o práctica). Solo dibuja y reenvía acciones:
 * el progreso y la partida los lleva quien lo aloja.
 *
 * Nada depende solo del color: el candado, las estrellas llenas (★) o vacías (☆) y el texto de cada
 * casilla dicen el estado, y el lector de pantalla recibe una descripción completa.
 *
 * @param avisos mensajes de la sesión (Michi no puede jugar, error de carga…), los pone quien aloja.
 * @param habilitado false mientras se abre una sesión o falta el contenido: no se puede empezar nada.
 */
@Composable
fun PantallaCampana(
    progreso: ProgresoCampana,
    seleccionado: NivelSpec?,
    nombreMascota: String,
    habilitado: Boolean,
    avisos: @Composable ColumnScope.() -> Unit,
    onSeleccionar: (NivelSpec) -> Unit,
    onJugarConMichi: (NivelSpec) -> Unit,
    onPractica: (NivelSpec) -> Unit,
    onVolver: () -> Unit
) {
    val esquema = MaterialTheme.colorScheme
    val maximo = CatalogoCampana.niveles.size * AhorcadoBalance.MAX_ESTRELLAS
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BotonAhorcado("← Menú", onVolver)
            Column {
                Text("CAMPAÑA", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                Text(
                    "${progreso.totalEstrellas} de $maximo estrellas",
                    fontSize = 13.sp,
                    color = esquema.onSurfaceVariant
                )
            }
        }

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            avisos()
            for (mundo in Mundo.entries) {
                FilaMundo(mundo, progreso, seleccionado, onSeleccionar)
            }
        }

        if (seleccionado != null) {
            DetalleNivel(
                nivel = seleccionado,
                estrellas = progreso.estrellas(seleccionado),
                nombre = nombreMascota,
                habilitado = habilitado && progreso.desbloqueado(seleccionado),
                onJugarConMichi = { onJugarConMichi(seleccionado) },
                onPractica = { onPractica(seleccionado) }
            )
        } else {
            Text(
                "Elige un nivel para ver sus reglas.",
                fontSize = 14.sp,
                color = esquema.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(12.dp)
            )
        }
    }
}

@Composable
private fun FilaMundo(
    mundo: Mundo,
    progreso: ProgresoCampana,
    seleccionado: NivelSpec?,
    onSeleccionar: (NivelSpec) -> Unit
) {
    val esquema = MaterialTheme.colorScheme
    val niveles = CatalogoCampana.delMundo(mundo.numero)
    val maximoMundo = niveles.size * AhorcadoBalance.MAX_ESTRELLAS
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Mundo ${mundo.numero} · ${mundo.titulo}",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                "${progreso.estrellasDelMundo(mundo.numero)}/$maximoMundo ★",
                fontSize = 13.sp,
                color = esquema.onSurfaceVariant
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (n in niveles) {
                CasillaNivel(
                    nivel = n,
                    estrellas = progreso.estrellas(n),
                    bloqueado = !progreso.desbloqueado(n),
                    elegido = n.id == seleccionado?.id,
                    onClick = { onSeleccionar(n) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CasillaNivel(
    nivel: NivelSpec,
    estrellas: Int,
    bloqueado: Boolean,
    elegido: Boolean,
    onClick: () -> Unit,
    modifier: Modifier
) {
    val esquema = MaterialTheme.colorScheme
    val forma = RoundedCornerShape(12.dp)
    val descripcion = nivel.etiqueta() + when {
        bloqueado -> ". Bloqueado: supera el nivel anterior para abrirlo."
        estrellas > 0 -> ". Superado con $estrellas de ${AhorcadoBalance.MAX_ESTRELLAS} estrellas."
        else -> ". Disponible."
    } + if (elegido) " Elegido." else ""
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = CASILLA_MIN_DP.dp)
            .clip(forma)
            .background(
                when {
                    bloqueado -> esquema.surfaceVariant
                    elegido -> esquema.primaryContainer
                    else -> esquema.secondaryContainer
                }
            )
            .border(if (elegido) 3.dp else 1.dp, if (elegido) esquema.primary else esquema.outline, forma)
            .semantics {
                contentDescription = descripcion
                selected = elegido
            }
            .clickable(enabled = !bloqueado, role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        val colorTexto = if (bloqueado) esquema.onSurfaceVariant else esquema.onSecondaryContainer
        // Lo visible es decorativo para el lector de pantalla: la casilla ya trae su descripción completa.
        Text(
            if (nivel.esJefe) "Jefe" else "${nivel.numero}",
            fontSize = if (nivel.esJefe) 14.sp else 18.sp,
            fontWeight = FontWeight.Bold,
            color = colorTexto,
            modifier = Modifier.clearAndSetSemantics { }
        )
        Text(
            if (bloqueado) "🔒" else textoEstrellas(estrellas),
            fontSize = 14.sp,
            color = colorTexto,
            modifier = Modifier.clearAndSetSemantics { }
        )
    }
}

@Composable
private fun DetalleNivel(
    nivel: NivelSpec,
    estrellas: Int,
    nombre: String,
    habilitado: Boolean,
    onJugarConMichi: () -> Unit,
    onPractica: () -> Unit
) {
    val esquema = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .background(esquema.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(nivel.etiqueta(), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = esquema.onSurfaceVariant)
        Text(
            "${nivel.maxErrores} errores · ${formatoTiempo(nivel.tiempoMs)} · " +
                if (estrellas > 0) "Mejor: ${textoEstrellas(estrellas)}" else "Sin superar",
            fontSize = 14.sp,
            color = esquema.onSurfaceVariant
        )
        Text(ReglaEstrellas.descripcion(nivel.maxErrores), fontSize = 12.sp, color = esquema.onSurfaceVariant)
        BotonAhorcado(
            texto = "JUGAR CON ${nombre.uppercase()}",
            onClick = onJugarConMichi,
            modifier = Modifier.fillMaxWidth(),
            principal = true,
            habilitado = habilitado
        )
        BotonAhorcado(
            texto = "Jugar sin recompensa (práctica)",
            onClick = onPractica,
            modifier = Modifier.fillMaxWidth(),
            habilitado = habilitado
        )
    }
}
