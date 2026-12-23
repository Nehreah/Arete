package com.renea.arete_social.gui.mensajeria

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.renea.arete_social.R
import com.renea.arete_social.domain.model.Comunidad
import com.renea.arete_social.domain.model.Evento

private data class CategoriaEmoji(val icono: String, val nombre: String, val emojis: List<String>)

private val CATEGORIAS_EMOJI = listOf(
    CategoriaEmoji("😊", "Caras", listOf("😀", "😂", "🥹", "😊", "😍", "🥰", "😎", "🤩", "🤔", "😅", "😭", "🥳", "😴", "🤯", "🥺", "😇")),
    CategoriaEmoji("👋", "Gestos", listOf("👋", "🙌", "👏", "🤝", "👍", "👎", "✌️", "🤞", "🙏", "💪", "🫶", "🫡", "🤦", "🤷", "💃", "🕺")),
    CategoriaEmoji("❤️", "Símbolos", listOf("❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "✨", "🔥", "⚡", "💯", "🎉", "🎊", "🏆", "🎯")),
    CategoriaEmoji("☕", "Planes", listOf("☕", "🍕", "🍔", "🍻", "🥂", "🎂", "🎵", "🎸", "🎮", "📚", "📷", "📍", "🏕️", "🚲", "🌙", "☀️"))
)

private const val PREFS_EMOJIS = "arete_emojis_recientes_v1"
private const val KEY_RECIENTES = "recientes"
private const val MAX_RECIENTES = 16

private fun cargarEmojisRecientes(context: Context): List<String> {
    val raw = context.getSharedPreferences(PREFS_EMOJIS, Context.MODE_PRIVATE)
        .getString(KEY_RECIENTES, null) ?: return emptyList()
    return raw.split("|").filter { it.isNotBlank() }.take(MAX_RECIENTES)
}

private fun guardarEmojiReciente(context: Context, emoji: String): List<String> {
    val actual = cargarEmojisRecientes(context).filterNot { it == emoji }
    val nuevo = (listOf(emoji) + actual).take(MAX_RECIENTES)
    context.getSharedPreferences(PREFS_EMOJIS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_RECIENTES, nuevo.joinToString("|"))
        .apply()
    return nuevo
}

/**
 * Barra inferior de entrada de mensajes:
 * [ 📎 ]  [ 😊 | Escribe un mensaje... ]  [ ➤ ]
 * Con selector integrado de emojis Unicode que preserva cursor y borrador.
 */
@Composable
internal fun BarraEntradaMensaje(
    texto: String,
    onTextoCambia: (String) -> Unit,
    placeholder: String = "Escribe un mensaje...",
    onAdjuntarClick: () -> Unit,
    onEnviarClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    val context = LocalContext.current
    var mostrarEmojis by rememberSaveable { mutableStateOf(false) }
    var categoriaIdx by rememberSaveable { mutableIntStateOf(0) }
    var recientes by remember { mutableStateOf(cargarEmojisRecientes(context)) }
    var campoValor by remember { mutableStateOf(TextFieldValue(texto, TextRange(texto.length))) }

    LaunchedEffect(texto) {
        if (campoValor.text != texto) {
            val pos = campoValor.selection.end.coerceIn(0, texto.length)
            campoValor = TextFieldValue(texto, TextRange(pos))
        }
    }

    fun insertarEmoji(emoji: String) {
        val inicio = campoValor.selection.start.coerceIn(0, campoValor.text.length)
        val fin = campoValor.selection.end.coerceIn(0, campoValor.text.length)
        val minIdx = minOf(inicio, fin)
        val maxIdx = maxOf(inicio, fin)
        val nuevoTexto = buildString {
            append(campoValor.text, 0, minIdx)
            append(emoji)
            append(campoValor.text, maxIdx, campoValor.text.length)
        }
        val nuevoCursor = minIdx + emoji.length
        campoValor = TextFieldValue(nuevoTexto, TextRange(nuevoCursor))
        onTextoCambia(nuevoTexto)
        val sinRecientes = recientes.isEmpty()
        recientes = guardarEmojiReciente(context, emoji)
        if (sinRecientes && recientes.isNotEmpty()) categoriaIdx++
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(if (neon.isDark) neon.surfaceDeep else MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, neon.borderSubtle, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
    ) {
        AnimatedVisibility(visible = mostrarEmojis) {
            SelectorEmojisPanel(
                recientes = recientes,
                categoriaIdx = categoriaIdx,
                onSeleccionarCategoria = { categoriaIdx = it },
                onSeleccionarEmoji = ::insertarEmoji
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Botón Clip / Adjuntar
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (neon.isDark) neon.surfaceElevated else MaterialTheme.colorScheme.surface)
                    .border(1.dp, neon.borderSubtle, CircleShape)
                    .clickable { onAdjuntarClick() },
                contentAlignment = Alignment.Center
            ) {
                ChatIcon(R.drawable.ic_arete_chat_attach, "Adjuntar", tint = neon.textPrimary)
            }

            // Botón Selector Emoji (área táctil 48 dp)
            if (com.renea.arete_social.domain.model.FeatureFlags.CHAT_SELECTOR_EMOJI) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            if (mostrarEmojis) neon.neonRed.copy(alpha = 0.22f)
                            else if (neon.isDark) neon.surfaceElevated else MaterialTheme.colorScheme.surface
                        )
                        .border(
                            1.dp,
                            if (mostrarEmojis) neon.neonRed else neon.borderSubtle,
                            CircleShape
                        )
                        .semantics { contentDescription = "Selector de emojis" }
                        .clickable { mostrarEmojis = !mostrarEmojis },
                    contentAlignment = Alignment.Center
                ) {
                    Text("😊", fontSize = 19.sp)
                }
            }

            // Campo de Texto estilo píldora
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (neon.isDark) neon.surfaceElevated else MaterialTheme.colorScheme.surface)
                    .border(1.dp, neon.borderSubtle, RoundedCornerShape(24.dp))
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = campoValor,
                    onValueChange = { nuevo ->
                        campoValor = nuevo
                        if (nuevo.text != texto) onTextoCambia(nuevo.text)
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = neon.textPrimary,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(neon.neonRed),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { innerTextField ->
                        if (campoValor.text.isEmpty()) {
                            Text(
                                text = placeholder,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp
                            )
                        }
                        innerTextField()
                    }
                )
            }

            // Botón Enviar Circular Neón
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        androidx.compose.ui.graphics.Brush.linearGradient(
                            if (neon.isDark) listOf(neon.neonRedFill, neon.accent)
                            else listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary)
                        )
                    )
                    .border(1.dp, neon.neonRed.copy(alpha = 0.65f), CircleShape)
                    .clickable {
                        mostrarEmojis = false
                        onEnviarClick()
                    },
                contentAlignment = Alignment.Center
            ) {
                ChatIcon(R.drawable.ic_arete_chat_send, "Enviar", tint = neon.textOnRed)
            }
        }
    }
}

@Composable
private fun SelectorEmojisPanel(
    recientes: List<String>,
    categoriaIdx: Int,
    onSeleccionarCategoria: (Int) -> Unit,
    onSeleccionarEmoji: (String) -> Unit
) {
    val neon = com.renea.arete_social.gui.theme.LocalAreteNeonColors.current
    val pestanas = remember(recientes) {
        buildList {
            if (recientes.isNotEmpty()) add(CategoriaEmoji("🕘", "Recientes", recientes))
            addAll(CATEGORIAS_EMOJI)
        }
    }
    val indiceSeguro = categoriaIdx.coerceIn(0, (pestanas.size - 1).coerceAtLeast(0))
    val emojisActuales = pestanas.getOrNull(indiceSeguro)?.emojis.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, start = 12.dp, end = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            pestanas.forEachIndexed { idx, cat ->
                val activo = idx == indiceSeguro
                Box(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (activo) neon.neonRed.copy(alpha = 0.2f) else Color.Transparent)
                        .border(
                            1.dp,
                            if (activo) neon.neonRed else neon.borderSubtle,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSeleccionarCategoria(idx) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("${cat.icono} ${cat.nombre}", color = neon.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 48.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
        ) {
            items(emojisActuales, key = { "$indiceSeguro:$it" }) { emoji ->
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSeleccionarEmoji(emoji) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(emoji, fontSize = 22.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DialogoAdjuntarContenido(
    listaComunidades: List<Comunidad>,
    listaEventos: List<Evento>,
    onDescartar: () -> Unit,
    onAdjuntarComunidad: (Comunidad) -> Unit,
    onAdjuntarEvento: (Evento) -> Unit,
    onAdjuntarFoto: (() -> Unit)? = null,
    onAdjuntarVideo: (() -> Unit)? = null
) {
    var tabSeleccionada by remember { mutableIntStateOf(0) }
    var filtro by remember { mutableStateOf("") }
    val q = filtro.trim().lowercase()

    val comunidadesFiltradas = remember(listaComunidades, q) {
        if (q.isEmpty()) listaComunidades
        else listaComunidades.filter {
            it.nombre.lowercase().contains(q) || it.descripcion.lowercase().contains(q)
        }
    }
    val eventosFiltrados = remember(listaEventos, q) {
        if (q.isEmpty()) listaEventos
        else listaEventos.filter {
            it.nombre.lowercase().contains(q) || it.descripcion.lowercase().contains(q)
        }
    }

    BasicAlertDialog(onDismissRequest = onDescartar) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(
                text = "📎 ANEXAR A ESTE CHAT",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )
            if (onAdjuntarFoto != null || onAdjuntarVideo != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onAdjuntarFoto != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                                .clickable { onAdjuntarFoto() }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "📷 FOTO",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                    if (onAdjuntarVideo != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                                .clickable { onAdjuntarVideo() }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "🎬 VÍDEO (LAN)",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            // Selector de Pestaña
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .padding(3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (tabSeleccionada == 0) MaterialTheme.colorScheme.secondary else Color.Transparent)
                        .clickable { tabSeleccionada = 0 }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "🏛️ COMUNIDADES",
                        color = if (tabSeleccionada == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (tabSeleccionada == 1) MaterialTheme.colorScheme.secondary else Color.Transparent)
                        .clickable { tabSeleccionada = 1 }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "📅 EVENTOS",
                        color = if (tabSeleccionada == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Buscador rápido
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = filtro,
                    onValueChange = { filtro = it },
                    singleLine = true,
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { inner ->
                        if (filtro.isEmpty()) {
                            Text("Buscar...", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        }
                        inner()
                    }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (tabSeleccionada == 0) {
                    if (comunidadesFiltradas.isEmpty()) {
                        item {
                            Text(
                                if (listaComunidades.isEmpty()) "No hay comunidades disponibles aún."
                                else "Sin coincidencias para \"$filtro\".",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                    } else {
                        items(comunidadesFiltradas, key = { it.id }) { com ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.background)
                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                    .clickable { onAdjuntarComunidad(com) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("🏛️", fontSize = 18.sp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(com.nombre, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(com.descripcion.take(40), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                } else {
                    if (eventosFiltrados.isEmpty()) {
                        item {
                            Text(
                                if (listaEventos.isEmpty()) "No hay eventos disponibles todavía."
                                else "Sin coincidencias para \"$filtro\".",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp
                            )
                        }
                    } else {
                        items(eventosFiltrados, key = { it.id }) { ev ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.background)
                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                                    .clickable { onAdjuntarEvento(ev) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("📅", fontSize = 18.sp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(ev.nombre, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(ev.descripcion.take(40), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .clickable { onDescartar() }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("CANCELAR", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
