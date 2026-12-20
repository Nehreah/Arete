package com.renea.arete_social.gui.auth.perfil

import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.heightIn
import com.renea.arete_social.gui.theme.pixelCorners
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.renea.arete_social.domain.model.EstadoMiniaturaPerfil
import com.renea.arete_social.domain.model.PublicacionPerfil
import com.renea.arete_social.gui.theme.RadarTextField
import kotlinx.coroutines.launch

/**
 * Viñeta sutil y limpia sobre fotos de bitácora (conserva legibilidad sin interferencias).
 */
@Composable
fun EfectoFiltroMatrix(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.22f)
                )
            )
        )
    )
}

/**
 * Tarjeta minimalista de foto de bitácora con vigencia de 7 días.
 */
@Composable
fun TarjetaFotoMatrix(
    publicacion: PublicacionPerfil,
    esPropia: Boolean,
    usuarioIdActual: String,
    onLikeClick: () -> Unit,
    onEliminarClick: () -> Unit = {},
    onReemplazarClick: (() -> Unit)? = null,
    estadoMiniatura: EstadoMiniaturaPerfil? = null,
    onReintentarMiniatura: (() -> Unit)? = null
) {
    val yaDioLike = publicacion.usuariosLike.contains(usuarioIdActual)
    val bitmapDecodificado: Bitmap? = remember(publicacion.contenido) {
        val str = publicacion.contenido
        if (str.startsWith("data:image/")) {
            runCatching {
                val base64Data = str.substringAfter("base64,")
                val bytes = Base64.decode(base64Data, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        } else null
    }

    val colorBorde = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
    Surface(
        modifier = Modifier.fillMaxWidth().pixelCorners(MaterialTheme.colorScheme.primary.copy(alpha = .32f)),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        border = BorderStroke(0.8.dp, colorBorde)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            ) {
                if (bitmapDecodificado != null) {
                    Image(
                        bitmap = bitmapDecodificado.asImageBitmap(),
                        contentDescription = "Foto de bitácora",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else if (publicacion.contenido.isNotBlank()) {
                    AsyncImage(
                        model = publicacion.contenido,
                        contentDescription = "Foto de bitácora",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val mensaje = when (estadoMiniatura) {
                                EstadoMiniaturaPerfil.Fallo -> "No se pudo descargar la imagen"
                                is EstadoMiniaturaPerfil.Descargando -> estadoMiniatura.total?.let {
                                    "Descargando imagen… ${estadoMiniatura.recibidos}/$it"
                                } ?: "Sincronizando imagen…"
                                null -> "Sincronizando imagen…"
                            }
                            Text(text = mensaje, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (estadoMiniatura == EstadoMiniaturaPerfil.Fallo && onReintentarMiniatura != null) {
                                androidx.compose.material3.TextButton(onClick = onReintentarMiniatura) { Text("Reintentar") }
                            }
                        }
                    }
                }

                EfectoFiltroMatrix(modifier = Modifier.fillMaxSize())

                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    color = Color.Black.copy(alpha = 0.48f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "${publicacion.diasRestantes()} d",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BotonLikePildora(
                        likes = publicacion.likes,
                        activo = yaDioLike,
                        onClick = onLikeClick
                    )
                    Text(
                        text = publicacion.tiempoTranscurrido(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }

                if (esPropia) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        onReemplazarClick?.let {
                            androidx.compose.material3.TextButton(onClick = it) { Text("Cambiar foto") }
                        }
                        BotonEliminarCircular(onClick = onEliminarClick)
                    }
                }
            }
        }
    }
}

/**
 * Tarjeta minimalista de nota escrita de bitácora.
 */
@Composable
fun TarjetaNotaRetro(
    publicacion: PublicacionPerfil,
    esPropia: Boolean,
    usuarioIdActual: String,
    onLikeClick: () -> Unit,
    onEliminarClick: () -> Unit = {},
    onEditarClick: (() -> Unit)? = null
) {
    val yaDioLike = publicacion.usuariosLike.contains(usuarioIdActual)

    TarjetaTacticalBox(
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Text(
                        text = "Nota · ${publicacion.tiempoTranscurrido()}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = "${publicacion.diasRestantes()} d",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = publicacion.contenido,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.5.sp,
                lineHeight = 19.sp
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BotonLikePildora(
                    likes = publicacion.likes,
                    activo = yaDioLike,
                    onClick = onLikeClick
                )

                if (esPropia) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        onEditarClick?.let {
                            androidx.compose.material3.TextButton(onClick = it) { Text("Editar") }
                        }
                        BotonEliminarCircular(onClick = onEliminarClick)
                    }
                }
            }
        }
    }
}

@Composable
internal fun DialogoEditarNotaBitacora(
    nota: PublicacionPerfil,
    onGuardar: suspend (String) -> Boolean,
    onCerrar: () -> Unit
) {
    var texto by remember(nota.id) { mutableStateOf(nota.contenido) }
    var guardando by remember(nota.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { if (!guardando) onCerrar() },
        title = { Text("Editar nota") },
        text = {
            RadarTextField(
                valor = texto, onValorCambia = { texto = it }, etiqueta = "Nota", lineasMaximas = 4
            )
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                enabled = !guardando && texto.isNotBlank(),
                onClick = {
                    val borrador = texto
                    guardando = true
                    scope.launch {
                        try {
                            if (onGuardar(borrador)) onCerrar()
                        } finally {
                            guardando = false
                        }
                    }
                }
            ) { Text("Guardar") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(enabled = !guardando, onClick = onCerrar) { Text("Cancelar") }
        }
    )
}

@Composable
private fun BotonLikePildora(
    likes: Int,
    activo: Boolean,
    onClick: () -> Unit
) {
    val colorPrimario = MaterialTheme.colorScheme.primary
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = if (activo) colorPrimario.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            0.7.dp,
            if (activo) colorPrimario.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = if (activo) "♥" else "♡",
                color = if (activo) colorPrimario else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
            Text(
                text = likes.toString(),
                color = if (activo) colorPrimario else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun BotonEliminarCircular(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f))
            .clickable(onClickLabel = "Eliminar publicación", onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        IconoCerrarVectorial(
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.size(11.dp)
        )
    }
}

/**
 * Compositor limpio de bitácora semanal (notas de texto o imágenes).
 */
@Composable
internal fun CajaEscribirNotaRetro(
    onPublicar: suspend (String, String) -> Boolean,
    onSubirImagen: () -> Unit
) {
    var texto by rememberSaveable { mutableStateOf("") }
    var idBorrador by rememberSaveable { mutableStateOf<String?>(null) }
    var guardando by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    Surface(
        modifier = Modifier.fillMaxWidth().pixelCorners(neon.accent.copy(alpha = .32f)),
        shape = RoundedCornerShape(22.dp),
        color = if (neon.isDark) neon.surfaceDeep else MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        border = BorderStroke(
            width = if (neon.isDark) 1.2.dp else 0.8.dp,
            brush = Brush.linearGradient(listOf(neon.neonRed.copy(alpha = 0.75f), neon.accent.copy(alpha = 0.75f)))
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            RadarTextField(
                valor = texto,
                onValorCambia = {
                    if (texto != it) idBorrador = null
                    texto = it
                },
                etiqueta = "¿Qué quieres dejar en tu bitácora?",
                lineasMaximas = 4,
                estiloTexto = androidx.compose.ui.text.TextStyle(
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                tamanoEtiqueta = 12.sp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier.heightIn(min = 48.dp).clickable(onClick = onSubirImagen),
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        IconoFotoVectorial(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Imagen",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                val habilitado = !guardando && texto.isNotBlank()
                Surface(
                    modifier = Modifier.heightIn(min = 48.dp).clickable(enabled = habilitado) {
                        val borrador = texto
                        val id = idBorrador ?: java.util.UUID.randomUUID().toString().also { idBorrador = it }
                        guardando = true
                        scope.launch {
                            try {
                                if (onPublicar(borrador, id) && idBorrador == id) {
                                    texto = ""
                                    idBorrador = null
                                }
                            } finally {
                                guardando = false
                            }
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = if (habilitado) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = "Publicar",
                        color = if (habilitado) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 18.dp, vertical = 9.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Visible durante 7 días en tu perfil.",
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                fontSize = 10.sp
            )
        }
    }
}
