package com.renea.arete_social.gui.auth.perfil

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.renea.arete_social.domain.model.Usuario

@Composable
internal fun TarjetaInteresesPerfil(usuario: Usuario) {
    val intereses = listOf(
        "♡" to ("Hobby" to usuario.hobby),
        "↗" to ("Deporte" to usuario.deporte),
        "♫" to ("Ritmo musical" to usuario.ritmoMusical),
        "▹" to ("Serie favorita" to usuario.serieFavorita),
        "▤" to ("Libro favorito" to usuario.libroFavorito),
        "✧" to ("Signo" to usuario.signoZodiacal)
    ).filter { !it.second.second.isNullOrBlank() }

    if (intereses.isNotEmpty()) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            shadowElevation = 2.dp,
            border = androidx.compose.foundation.BorderStroke(
                0.8.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
            )
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✦", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    }
                    Text(
                        text = "Un poco sobre mí",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                val filas = intereses.chunked(2)
                filas.forEach { fila ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        fila.forEach { (icono, dato) ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(icono, color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
                                    Text(
                                        text = dato.first,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = dato.second.orEmpty(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (fila.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * Tira compacta y aireada de gustos para mostrar debajo de la cabecera sin recargar la portada.
 */
@Composable
internal fun TiraGustosPerfil(
    hobby: String?,
    deporte: String?,
    ritmoMusical: String?,
    serieFavorita: String?,
    libroFavorito: String?,
    signoZodiacal: String?,
    modifier: Modifier = Modifier
) {
    val gustos = listOf(
        "Hobby" to hobby,
        "Deporte" to deporte,
        "Música" to ritmoMusical,
        "Serie" to serieFavorita,
        "Libro" to libroFavorito,
        "Signo" to signoZodiacal
    ).filter { !it.second.isNullOrBlank() }

    if (gustos.isEmpty()) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        gustos.forEach { (etiqueta, valor) ->
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = androidx.compose.foundation.BorderStroke(
                    0.7.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$etiqueta:",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = valor.orEmpty(),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Cabecera moderna y minimalista del perfil: portada limpia a todo ancho,
 * acciones superiores translúcidas con acceso directo a Ajustes, avatar nítido
 * y barra de pestañas flotante en la base.
 */
@Composable
internal fun CabeceraSocialPerfil(
    fotoUrl: String?, nombre: String, descripcion: String,
    hobby: String?, deporte: String?, ritmoMusical: String?, serieFavorita: String?, libroFavorito: String?, signoZodiacal: String?,
    subiendoFoto: Boolean, onSeleccionarImagen: (Uri) -> Unit,
    portadaUrl: String?, subiendoPortada: Boolean,
    onSeleccionarPortada: (Uri) -> Unit, onQuitarPortada: () -> Unit,
    onAjustesClick: () -> Unit,
    pestanaActiva: Int, onPestanaCambia: (Int) -> Unit,
    numNotas: Int, numFotos: Int, numAmigos: Int, numSolicitudes: Int, numMensajes: Int,
    numCartasSinLeer: Int, numObras: Int,
    esInvitado: Boolean = false,
    perfilPrivado: Boolean = false
) {
    val selectorImagen = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) onSeleccionarImagen(uri) }
    val selectorPortada = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) onSeleccionarPortada(uri) }
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary

    val alturaPortada = AlturaPortadaPerfil
    val solapePestanas = SolapePestanasPerfil
    val alturaPestanas = AlturaPestanasPerfil
    val formaPortada = RoundedCornerShape(bottomStart = 30.dp, bottomEnd = 30.dp)

    val modeloPortada: Any? = remember(portadaUrl) {
        if (portadaUrl?.startsWith("data:image/") == true) {
            runCatching {
                val base64Data = portadaUrl.substringAfter("base64,")
                val bytes = Base64.decode(base64Data, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull() ?: portadaUrl
        } else {
            portadaUrl
        }
    }

    val modeloFoto: Any? = remember(fotoUrl) {
        if (fotoUrl?.startsWith("data:image/") == true) {
            runCatching {
                val base64Data = fotoUrl.substringAfter("base64,")
                val bytes = Base64.decode(base64Data, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull() ?: fotoUrl
        } else {
            fotoUrl
        }
    }

    Box(Modifier.fillMaxWidth().height(alturaPortada + alturaPestanas - solapePestanas)) {

        // ── Portada a todo el ancho ─────────────────────────────────────────
        Box(Modifier.fillMaxWidth().height(alturaPortada).clip(formaPortada)) {
            if (!portadaUrl.isNullOrBlank()) {
                AsyncImage(
                    model = modeloPortada,
                    contentDescription = "Imagen de portada",
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.24f),
                                    Color.Black.copy(alpha = 0.45f),
                                    Color.Black.copy(alpha = 0.78f)
                                )
                            )
                        )
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    accent.copy(alpha = 0.92f),
                                    accent.copy(alpha = 0.72f),
                                    Color(0xFF19191E)
                                )
                            )
                        )
                )
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.08f),
                        radius = size.width * 0.42f,
                        center = Offset(size.width * 0.85f, size.height * 0.15f)
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.05f),
                        radius = size.width * 0.30f,
                        center = Offset(size.width * 0.12f, size.height * 0.75f)
                    )
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.42f))))
                )
            }
        }

        // ── Acciones superiores minimalistas ─────────────────────────────────
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 10.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!portadaUrl.isNullOrBlank() && !subiendoPortada) {
                PerfilIconButton("✕", "Quitar portada", onQuitarPortada)
            }
            PerfilIconButton(if (subiendoPortada) "…" else "▧", "Cambiar imagen de portada") {
                if (!subiendoPortada) selectorPortada.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            // Pill botón de Ajustes: claro, visible y ergonómico
            Surface(
                modifier = Modifier
                    .height(38.dp)
                    .clickable(onClick = onAjustesClick)
                    .semantics { contentDescription = "Configuración y ajustes del perfil" },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                shadowElevation = 4.dp,
                border = androidx.compose.foundation.BorderStroke(
                    0.8.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconoEngranajeVectorial(
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Ajustes",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // ── Avatar + identidad + biografía ──────────────────────────────────
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = alturaPestanas + 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(Modifier.size(80.dp), contentAlignment = Alignment.BottomEnd) {
                Box(
                    Modifier
                        .size(76.dp)
                        .shadow(8.dp, CircleShape)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(2.5.dp, Color.White.copy(alpha = 0.95f), CircleShape)
                        .clickable(enabled = !subiendoFoto) {
                            selectorImagen.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (!fotoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = modeloFoto,
                            contentDescription = "Foto de perfil",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    } else {
                        Text(
                            text = nombre.firstOrNull()?.uppercase() ?: "U",
                            color = accent,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (subiendoFoto) {
                        CircularProgressIndicator(Modifier.size(24.dp), color = accent, strokeWidth = 2.dp)
                    }
                }
                Box(
                    Modifier
                        .size(25.dp)
                        .shadow(3.dp, CircleShape)
                        .clip(CircleShape)
                        .background(accent)
                        .border(2.dp, Color.White, CircleShape)
                        .clickable(enabled = !subiendoFoto) {
                            selectorImagen.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(10.dp)) {
                        val trazo = 1.8.dp.toPx()
                        val cx = size.width / 2f; val cy = size.height / 2f
                        drawLine(onAccent, Offset(1.dp.toPx(), cy), Offset(size.width - 1.dp.toPx(), cy), trazo, StrokeCap.Round)
                        drawLine(onAccent, Offset(cx, 1.dp.toPx()), Offset(cx, size.height - 1.dp.toPx()), trazo, StrokeCap.Round)
                    }
                }
            }

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = nombre.ifBlank { "Usuario" },
                        color = Color.White,
                        fontSize = 21.sp,
                        lineHeight = 25.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    val etiquetaEstado = when {
                        esInvitado -> "Invitado"
                        perfilPrivado -> "Privado"
                        else -> "Público"
                    }
                    Surface(
                        color = Color.White.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(999.dp),
                        border = androidx.compose.foundation.BorderStroke(0.6.dp, Color.White.copy(alpha = 0.25f))
                    ) {
                        Text(
                            text = etiquetaEstado,
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                        )
                    }
                }
                if (descripcion.isNotBlank()) {
                    Text(
                        text = descripcion,
                        color = Color.White.copy(alpha = 0.90f),
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // ── Pestañas flotantes en la base de la portada ──────────────────────
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(alturaPestanas)
                .padding(horizontal = 18.dp)
        ) {
            BarraPestanasPerfil(pestanaActiva, onPestanaCambia, numNotas + numFotos, numAmigos, numSolicitudes, numMensajes, numCartasSinLeer, numObras)
        }
    }
}
