package com.renea.arete_social.feature.ahorcado.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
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
 * Mapa de la campaña: mundos de cinco niveles con candados y estrellas, y debajo el detalle del
 * nivel elegido con sus dos formas de jugarlo («con Michi» o práctica).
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
    onVolver: () -> Unit,
    mostrarCabecera: Boolean = true,
    modifier: Modifier = Modifier
) {
    val esquema = MaterialTheme.colorScheme
    val maximo = CatalogoCampana.niveles.size * AhorcadoBalance.MAX_ESTRELLAS
    val totalNiveles = CatalogoCampana.niveles.size

    Column(modifier.fillMaxSize().then(if (mostrarCabecera) Modifier.safeDrawingPadding() else Modifier)) {
        if (mostrarCabecera) {
            EncabezadoAhorcado(
                titulo = "Campaña",
                subtitulo = "${progreso.nivelesSuperados}/$totalNiveles niveles · ${progreso.totalEstrellas}/$maximo estrellas",
                onCerrar = onVolver,
                iconoAtras = true,
                descripcionCerrar = "Volver al menú",
                trailing = {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(esquema.primary.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        AhorcadoIcons.Star(esquema.primary, Modifier.size(14.dp))
                        Text("${progreso.totalEstrellas}/$maximo", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = esquema.primary)
                    }
                }
            )
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Barra de progreso general de campaña
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Progreso total", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = esquema.onSurfaceVariant)
                    Text("${progreso.nivelesSuperados}/$totalNiveles · ★ ${progreso.totalEstrellas}/$maximo", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                val fraccion = if (maximo > 0) (progreso.totalEstrellas.toFloat() / maximo.toFloat()).coerceIn(0f, 1f) else 0f
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(esquema.surfaceVariant)
                ) {
                    if (fraccion > 0f) {
                        Box(
                            Modifier
                                .fillMaxWidth(fraccion)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(99.dp))
                                .background(esquema.primary)
                        )
                    }
                }
            }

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
    val estrellasMundo = progreso.estrellasDelMundo(mundo.numero)

    TarjetaAhorcado {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Mundo ${mundo.numero} · ${mundo.titulo}",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            EtiquetaAhorcado("$estrellasMundo/$maximoMundo ★", destacada = estrellasMundo == maximoMundo)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
    val forma = RoundedCornerShape(14.dp)
    val descripcion = nivel.etiqueta() + when {
        bloqueado -> ". Bloqueado: supera el nivel anterior para abrirlo."
        estrellas > 0 -> ". Superado con $estrellas de ${AhorcadoBalance.MAX_ESTRELLAS} estrellas."
        else -> ". Disponible."
    } + if (elegido) " Elegido." else ""

    val fondo = when {
        bloqueado -> esquema.surfaceVariant.copy(alpha = 0.45f)
        elegido -> esquema.primary.copy(alpha = 0.14f)
        estrellas > 0 -> esquema.surfaceVariant.copy(alpha = 0.7f)
        else -> esquema.surface
    }
    val borde = when {
        elegido -> esquema.primary
        bloqueado -> esquema.outline.copy(alpha = 0.25f)
        else -> esquema.outline.copy(alpha = 0.55f)
    }

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = CASILLA_MIN_DP.dp)
            .clip(forma)
            .background(fondo)
            .border(if (elegido) 2.dp else 1.dp, borde, forma)
            .semantics {
                contentDescription = descripcion
                selected = elegido
            }
            .clickable(enabled = !bloqueado, role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        val colorTexto = when {
            bloqueado -> esquema.onSurfaceVariant.copy(alpha = 0.55f)
            elegido -> esquema.primary
            else -> esquema.onSurface
        }
        Text(
            if (nivel.esJefe) "Jefe" else "${nivel.numero}",
            fontSize = if (nivel.esJefe) 13.sp else 17.sp,
            fontWeight = FontWeight.Bold,
            color = colorTexto,
            modifier = Modifier.clearAndSetSemantics { }
        )
        Text(
            if (bloqueado) "🔒" else textoEstrellas(estrellas),
            fontSize = 12.sp,
            color = if (!bloqueado && estrellas > 0) esquema.primary else colorTexto,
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
            .background(esquema.surface)
            .border(1.dp, esquema.outline.copy(alpha = 0.4f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(nivel.etiqueta(), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = esquema.onSurface)
            EtiquetaAhorcado(
                if (estrellas > 0) textoEstrellas(estrellas) else "Sin superar",
                destacada = estrellas > 0
            )
        }
        Text(
            "${nivel.maxErrores} errores · ${formatoTiempo(nivel.tiempoMs)} · ${ReglaEstrellas.descripcion(nivel.maxErrores)}",
            fontSize = 12.sp,
            color = esquema.onSurfaceVariant
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BotonAhorcado(
                texto = "Práctica",
                onClick = onPractica,
                modifier = Modifier.weight(1f),
                habilitado = habilitado
            )
            BotonAhorcado(
                texto = "Jugar con $nombre",
                onClick = onJugarConMichi,
                modifier = Modifier.weight(1.6f),
                principal = true,
                habilitado = habilitado
            )
        }
    }
}
