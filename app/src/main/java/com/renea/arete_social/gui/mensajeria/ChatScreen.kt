package com.renea.arete_social.gui.mensajeria

import com.renea.arete_social.gui.theme.pixelCorners
import com.renea.arete_social.gui.theme.AreteIllustratedEmptyState
import com.renea.arete_social.R
import com.renea.arete_social.ChatMediaLan
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import kotlinx.coroutines.delay
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.renea.arete_social.domain.model.Comunidad
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.model.Evento
import com.renea.arete_social.domain.model.MotivoReporte
import com.renea.arete_social.domain.model.Sala
import com.renea.arete_social.domain.repository.AudioDelChat
import com.renea.arete_social.feature.auth.MensajeDirectoItem
import com.renea.arete_social.feature.mensajeria.ChatUiState
import com.renea.arete_social.feature.mensajeria.ChatViewModel
import com.renea.arete_social.feature.mensajeria.InterlocutorUi
import com.renea.arete_social.feature.mensajeria.MensajeUi
import com.renea.arete_social.gui.moderacion.DialogoConfirmarBloqueo
import com.renea.arete_social.gui.moderacion.DialogoReportar
import com.renea.arete_social.gui.theme.AvatarUsuario
import com.renea.arete_social.gui.theme.RadarErrorScreen
import com.renea.arete_social.gui.theme.RadarLoadingScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    modifier: Modifier = Modifier,
    chatId: String = "",
    tituloChat: String = "Chat",
    audioChat: AudioDelChat? = null,
    onIniciarVideollamada: (() -> Unit)? = null,
    onVerPerfil: ((usuarioId: String) -> Unit)? = null,
    onVerComunidad: ((comunidadId: String) -> Unit)? = null,
    onVerEvento: ((eventoId: String) -> Unit)? = null,
    listaComunidades: List<Comunidad> = emptyList(),
    listaEventos: List<Evento> = emptyList(),
    mensajesRecibidos: List<MensajeDirectoItem> = emptyList(),
    personasCercanas: List<Dispositivo> = emptyList(),
    listaAmigos: List<com.renea.arete_social.domain.model.Usuario> = emptyList(),
    salas: List<Sala> = emptyList(),
    /** chatId del chat regional que se destaca (el de la región más cercana). */
    regionDestacadaChatId: String? = null,
    /** chatId de lugares/eventos visibles → origen y vencimiento (etiquetas de la lista). */
    visibilidadPorChat: Map<String, com.renea.arete_social.domain.model.VisibilidadMapa> = emptyMap(),
    onSeleccionarChat: ((chatId: String, titulo: String) -> Unit)? = null,
    /** Abre/crea el chat directo con una PERSONA (pestañas Amigos y Cercanos). */
    onSeleccionarUsuario: ((usuarioId: String, titulo: String) -> Unit)? = null,
    onVolverAlMapa: (() -> Unit)? = null,
    onCrearSala: (() -> Unit)? = null,
    esVistaHub: Boolean = false,
    vistaSoloSalas: Boolean = false,
    ocultarBarraSuperior: Boolean = false,
    gestorMediaChat: ChatMediaLan? = null
) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val alertaTofuPeerId by viewModel.alertaTofuPeerId.collectAsStateWithLifecycle()
    val audioEstado by (audioChat?.audioChatEstado?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(com.renea.arete_social.domain.model.EstadoAudioChat()) })

    var pestanaActiva by rememberSaveable { mutableIntStateOf(if (vistaSoloSalas) 3 else 0) }
    LaunchedEffect(vistaSoloSalas) { if (vistaSoloSalas) pestanaActiva = 0; if (pestanaActiva == 3) pestanaActiva = 0 }
    LaunchedEffect(chatId, esVistaHub) {
        if (!esVistaHub && chatId.isNotBlank() && chatId != com.renea.arete_social.domain.repository.ID_CHAT_GENERAL) {
            pestanaActiva = 0
        }
    }
    var textoNuevo by rememberSaveable { mutableStateOf("") }
    var mostrarDialogoAdjuntar by remember { mutableStateOf(false) }
    var fotoVisor by remember { mutableStateOf<com.renea.arete_social.feature.mensajeria.ContenidoChat.ReferenciaMultimedia?>(null) }
    var videoVisor by remember { mutableStateOf<Pair<com.renea.arete_social.feature.mensajeria.ContenidoChat.ReferenciaMultimedia, String>?>(null) }
    var confirmarExportarFoto by remember { mutableStateOf<com.renea.arete_social.feature.mensajeria.ContenidoChat.ReferenciaMultimedia?>(null) }
    var videoPendienteComprimir by remember { mutableStateOf<android.net.Uri?>(null) }
    var comprimiendoVideo by remember { mutableStateOf(false) }
    val estadosMedia by (gestorMediaChat?.estados?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf(emptyMap()) })
    val contextoChat = androidx.compose.ui.platform.LocalContext.current
    val scopeMedia = androidx.compose.runtime.rememberCoroutineScope()
    val selectorFotoChat = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val gestor = gestorMediaChat ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scopeMedia.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val jpegBytes = com.renea.arete_social.gui.media.ImportarImagen.jpeg(
                    contexto = contextoChat,
                    uri = uri,
                    lado = 1600,
                    maxBytes = 1024 * 1024
                )
                val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, opts)
                val actualEstado = estado as? ChatUiState.Listo
                val destId = actualEstado?.interlocutor?.id
                val remitente = actualEstado?.mensajes?.lastOrNull { it.esPropio }?.remitenteId
                    ?: gestor.miUsuarioIdActual()
                    ?: ""
                val preparado = gestor.prepararFotoParaEnvio(
                    chatId = chatId,
                    remitenteId = remitente,
                    destinatarioId = destId,
                    jpegPlainBytes = jpegBytes,
                    width = opts.outWidth.coerceAtLeast(1),
                    height = opts.outHeight.coerceAtLeast(1)
                )
                val tarjeta = com.renea.arete_social.feature.mensajeria.CodecContenidoChat.codificarMedia(
                    attachmentId = preparado.attachmentId,
                    mime = preparado.mime,
                    bytes = preparado.bytesPlain,
                    sha256Plain = preparado.sha256Plain,
                    sha256Cipher = preparado.sha256Cipher,
                    width = preparado.width,
                    height = preparado.height,
                    cekBase64 = preparado.cekBase64
                )
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    viewModel.enviar(tarjeta)
                }
            }.onFailure { err ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        contextoChat,
                        err.message ?: "No se pudo preparar la foto.",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }
    fun enviarVideoDesdeUri(uri: android.net.Uri, archivoTemporal: java.io.File? = null) {
        val gestor = gestorMediaChat ?: return
        scopeMedia.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                runCatching {
                    val actualEstado = estado as? ChatUiState.Listo
                    val destId = actualEstado?.interlocutor?.id
                    val remitente = actualEstado?.mensajes?.lastOrNull { it.esPropio }?.remitenteId
                        ?: gestor.miUsuarioIdActual()
                        ?: ""
                    val preparado = gestor.prepararVideoParaEnvio(
                        uri = uri,
                        chatId = chatId,
                        remitenteId = remitente,
                        destinatarioId = destId
                    )
                    val tarjeta = com.renea.arete_social.feature.mensajeria.CodecContenidoChat.codificarMedia(
                        attachmentId = preparado.attachmentId,
                        mime = preparado.mime,
                        bytes = preparado.bytesPlain,
                        sha256Plain = preparado.sha256Plain,
                        sha256Cipher = preparado.sha256Cipher,
                        width = preparado.width,
                        height = preparado.height,
                        duracionMs = preparado.duracionMs,
                        cekBase64 = preparado.cekBase64,
                        esVideo = true
                    )
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        viewModel.enviar(tarjeta)
                    }
                }.onFailure { err ->
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        android.widget.Toast.makeText(
                            contextoChat,
                            err.message ?: "No se pudo preparar el vídeo.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } finally {
                archivoTemporal?.delete()
            }
        }
    }

    val selectorVideoChat = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null || gestorMediaChat == null) return@rememberLauncherForActivityResult
        scopeMedia.launch(kotlinx.coroutines.Dispatchers.IO) {
            val duracionMs = com.renea.arete_social.gui.media.ComprimirVideo.obtenerDuracionMs(contextoChat, uri)
            if (duracionMs !in 1L..ChatMediaLan.MAX_VIDEO_DURACION_MS) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        contextoChat,
                        "El vídeo debe durar entre 1 y 30 segundos.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
                return@launch
            }
            val tamano = com.renea.arete_social.gui.media.ComprimirVideo.obtenerTamanoBytes(contextoChat, uri)
            if (tamano > ChatMediaLan.MAX_VIDEO_BYTES) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    videoPendienteComprimir = uri
                }
            } else {
                enviarVideoDesdeUri(uri)
            }
        }
    }
    val estadoLista = rememberLazyListState()
    var refrescando by remember { mutableStateOf(false) }
    if (estado !is ChatUiState.Cargando) refrescando = false

    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refrescando,
        onRefresh = { refrescando = true; viewModel.reanudar() },
        modifier = modifier
    ) {
        when (val actual = estado) {
            is ChatUiState.Cargando -> RadarLoadingScreen()

            is ChatUiState.Error -> RadarErrorScreen(mensaje = actual.mensaje)

            is ChatUiState.Listo -> {
            androidx.compose.runtime.DisposableEffect(viewModel, chatId, esVistaHub) {
                if (!esVistaHub && chatId.isNotBlank()) {
                    viewModel.reanudar()
                } else {
                    viewModel.pausar()
                }
                onDispose {
                    viewModel.pausar()
                }
            }

            // Sintonizar canal de audio y limpiar notificaciones pendientes de este chat cuando está abierto
            LaunchedEffect(audioChat, chatId, esVistaHub, actual.interlocutor?.id) {
                if (!esVistaHub && chatId.isNotBlank()) {
                    audioChat?.mostrarConversacion(chatId, actual.interlocutor?.id)
                }
            }

            // Baja la lista al último mensaje cada vez que llega uno nuevo
            LaunchedEffect(actual.mensajes.size) {
                if (!esVistaHub && actual.mensajes.isNotEmpty()) {
                    estadoLista.animateScrollToItem(actual.mensajes.size - 1)
                }
            }

            var mostrarDialogoReportar by remember { mutableStateOf(false) }
            var mostrarDialogoBloquear by remember { mutableStateOf(false) }
            var mostrarMenuModeración by remember { mutableStateOf(false) }
            var mostrarDialogoEliminarConversacion by remember { mutableStateOf(false) }
            var conversacionAEliminarPorItem by remember { mutableStateOf<MensajeDirectoItem?>(null) }
            var mensajeAEliminar by remember { mutableStateOf<MensajeUi?>(null) }

            // Toast auto-dismiss de 4 s para aviso de moderación
            LaunchedEffect(actual.avisoModeracion) {
                if (actual.avisoModeracion != null) {
                    delay(4_000)
                    viewModel.consumirAvisoModeracion()
                }
            }

            if (esVistaHub) {
                // ====================================================
                // VISTA HUB: 3 PESTAÑAS SEGÚN MOCKUP Chats.jpeg
                // ====================================================
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    // 1. Barra Superior con icono 💬 Chat y botón 👥
                    BarraSuperiorChat(
                        titulo = if (vistaSoloSalas) "Salas" else "Chat",
                        mostrarBotonSalas = false,
                        onAtras = { onVolverAlMapa?.invoke() },
                        onAccionDerecha = null
                    )

                    // 2. Selector Segmentado de Pestañas: Activos / Cercanos / Salas
                    if (!vistaSoloSalas) {
                        BarraPestanasChats(
                            pestanaActiva = pestanaActiva,
                            onPestanaCambia = { pestanaActiva = it }
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // 3. Lista de chats según la pestaña activa
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        when (pestanaActiva) {
                            0 -> {
                                // PESTAÑA 0: ACTIVOS (Chats activos con cualquier persona)
                                if (mensajesRecibidos.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AreteIllustratedEmptyState(
                                            illustration = R.drawable.ui_chat_active,
                                            title = "Sin mensajes activos",
                                            description = "Toca 'Amigos' o 'Cercanos' para iniciar un chat."
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        items(mensajesRecibidos, key = { it.chatId }) { item ->
                                            val estaCercano = remember(personasCercanas, item.remitenteId) {
                                                personasCercanas.any { p ->
                                                    (p.usuarioId != null && p.usuarioId == item.remitenteId) ||
                                                    p.id == item.remitenteId ||
                                                    (item.remitenteId.isNotBlank() && (p.id.contains(item.remitenteId) || item.remitenteId.contains(p.id)))
                                                }
                                            }
                                            ItemChatActivo(
                                                item = item,
                                                estaCercano = estaCercano,
                                                onClick = { onSeleccionarChat?.invoke(item.chatId, item.remitenteNombre) },
                                                onClickAvatar = if (item.remitenteId.isNotBlank() && onVerPerfil != null) {
                                                    { onVerPerfil(item.remitenteId) }
                                                } else null,
                                                onEliminar = { conversacionAEliminarPorItem = item }
                                            )
                                        }
                                    }
                                }
                            }
                            1 -> {
                                // PESTAÑA 1: AMIGOS (Lista de amigos para iniciar chat)
                                if (listaAmigos.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AreteIllustratedEmptyState(
                                            illustration = R.drawable.ui_chat_friends,
                                            title = "Sin amigos agregados todavía",
                                            description = "Agrega contactos desde la sección Comunidad o el Radar para enviarles mensajes."
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(listaAmigos, key = { it.id }) { amigo ->
                                            ItemAmigoChat(
                                                usuario = amigo,
                                                onClickChat = {
                                                    onSeleccionarUsuario?.invoke(amigo.id, amigo.nombre)
                                                },
                                                onClickPerfil = {
                                                    onVerPerfil?.invoke(amigo.id)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            2 -> {
                                // PESTAÑA 2: CERCANOS (Personas detectadas en el radar)
                                if (personasCercanas.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AreteIllustratedEmptyState(
                                            illustration = R.drawable.ui_chat_near,
                                            title = "No hay personas cercanas detectadas",
                                            description = "Cuando otros dispositivos Aréte entren en tu alcance de radar, aparecerán aquí."
                                        )
                                    }
                                } else {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        items(personasCercanas, key = { it.id }) { persona ->
                                            ItemPersonaCercana(
                                                dispositivo = persona,
                                                onChatClick = {
                                                    // Solo permitir chat si el dispositivo cercano
                                                    // ya compartió su usuarioId o perfil.
                                                    // Si usuarioId == null, el dispositivo es BLE puro
                                                    // sin perfil resuelto aún.
                                                    val uid = persona.usuarioId
                                                    if (uid != null) {
                                                        onSeleccionarUsuario?.invoke(uid, persona.nombre)
                                                    }
                                                    // Si uid == null: el ItemPersonaCercana mostrará
                                                    // el estado "Sincronizando..." y deshabilitará el botón.
                                                },
                                                onLlamadaClick = {
                                                    onIniciarVideollamada?.invoke()
                                                },
                                                onPerfilClick = persona.usuarioId?.let { uid ->
                                                    onVerPerfil?.let { abrir -> { abrir(uid) } }
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            3 -> {
                                // PESTAÑA 3: SALAS (§5B.2 — Un solo Chat General + Comunidades + Radar)
                                val salaGeneral = remember(salas) {
                                    salas.firstOrNull {
                                        it.id == com.renea.arete_social.domain.repository.ID_SALA_GENERAL ||
                                        it.tipo == com.renea.arete_social.domain.model.TipoSala.GENERAL ||
                                        it.chatId == com.renea.arete_social.domain.repository.ID_CHAT_GENERAL
                                    }
                                }
                                val salasRegionales = remember(salas) {
                                    salas.filter { it.tipo == com.renea.arete_social.domain.model.TipoSala.REGIONAL }
                                }
                                // Lugares y eventos que se ven ahora (cerca, recientes, por pase o por el Súper):
                                // son los que tienen etiqueta de visibilidad.
                                val salasZona = remember(salas, visibilidadPorChat) {
                                    salas.filter { it.chatId in visibilidadPorChat }
                                }
                                val salasComunidades = remember(salas) {
                                    salas.filter { it.tipo == com.renea.arete_social.domain.model.TipoSala.COMUNIDAD }
                                }
                                val salasOtras = remember(salas, visibilidadPorChat) {
                                    salas.filter {
                                        it != salaGeneral &&
                                            it.tipo != com.renea.arete_social.domain.model.TipoSala.COMUNIDAD &&
                                            it.tipo != com.renea.arete_social.domain.model.TipoSala.REGIONAL &&
                                            it.chatId !in visibilidadPorChat
                                    }
                                }
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    // 1. Canal General Único
                                    item {
                                        ItemSalaChat(
                                            nombre = salaGeneral?.nombre ?: "Chat Aréte",
                                            descripcion = salaGeneral?.descripcion?.ifBlank { null }
                                                ?: "El chat general: abierto a todos",
                                            esProtegida = false,
                                            onClick = {
                                                onSeleccionarChat?.invoke(
                                                    salaGeneral?.chatId ?: com.renea.arete_social.domain.repository.ID_CHAT_GENERAL,
                                                    salaGeneral?.nombre ?: "Chat Aréte"
                                                )
                                            }
                                        )
                                    }

                                    // 2. Chats regionales: todos siempre visibles; el de tu región, destacado.
                                    if (salasRegionales.isNotEmpty()) {
                                        item {
                                            Text(
                                                text = "REGIONALES",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.sp,
                                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                            )
                                        }
                                        items(salasRegionales, key = { it.id }) { sala ->
                                            val destacada = sala.chatId == regionDestacadaChatId
                                            ItemSalaChat(
                                                nombre = sala.nombre,
                                                descripcion = sala.descripcion.ifBlank { "Chat de la región" },
                                                esProtegida = false,
                                                icono = "🌎",
                                                etiqueta = if (destacada) "Tu región" else null,
                                                destacada = destacada,
                                                onClick = { onSeleccionarChat?.invoke(sala.chatId, sala.nombre) }
                                            )
                                        }
                                    }

                                    // 3. Lugares y eventos que se ven en el mapa ahora mismo.
                                    if (salasZona.isNotEmpty()) {
                                        item {
                                            Text(
                                                text = "LUGARES Y EVENTOS A TU ALREDEDOR",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.sp,
                                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                            )
                                        }
                                        items(salasZona, key = { it.id }) { sala ->
                                            val ahora = System.currentTimeMillis()
                                            val etiqueta = visibilidadPorChat[sala.chatId]?.let {
                                                com.renea.arete_social.domain.util.etiquetaVisibilidad(it, ahora)
                                            }
                                            ItemSalaChat(
                                                nombre = sala.nombre,
                                                descripcion = sala.descripcion.ifBlank { "Chat del mapa" },
                                                esProtegida = false,
                                                icono = if (sala.tipo == com.renea.arete_social.domain.model.TipoSala.EVENTO) "📅" else "📍",
                                                etiqueta = etiqueta,
                                                destacada = visibilidadPorChat[sala.chatId]?.origen ==
                                                    com.renea.arete_social.domain.model.OrigenVisibilidad.SUPER,
                                                onClick = { onSeleccionarChat?.invoke(sala.chatId, sala.nombre) }
                                            )
                                        }
                                    }

                                    // 4. Salas de mis comunidades
                                    if (salasComunidades.isNotEmpty()) {
                                        item {
                                            Text(
                                                text = "MIS COMUNIDADES",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.sp,
                                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                            )
                                        }
                                        items(salasComunidades, key = { it.id }) { sala ->
                                            ItemSalaChat(
                                                nombre = sala.nombre,
                                                descripcion = sala.descripcion.ifBlank { "Canal de la comunidad" },
                                                esProtegida = false,
                                                onClick = { onSeleccionarChat?.invoke(sala.chatId, sala.nombre) }
                                            )
                                        }
                                    }

                                    // 5. Otras salas del radar
                                    if (salasOtras.isNotEmpty()) {
                                        item {
                                            Text(
                                                text = "SALAS DEL RADAR",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 1.sp,
                                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                            )
                                        }
                                        items(salasOtras, key = { it.id }) { sala ->
                                            ItemSalaChat(
                                                nombre = sala.nombre,
                                                descripcion = sala.descripcion.ifBlank {
                                                    if (sala.esPublica) "Sala pública del radar" else "Sala privada protegida con clave"
                                                },
                                                esProtegida = !sala.esPublica,
                                                onClick = { onSeleccionarChat?.invoke(sala.chatId, sala.nombre) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // ====================================================
                // VISTA DE CONVERSACIÓN (CHAT ACTIVO)
                // ====================================================
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    // Header de conversación
                    if (onVolverAlMapa != null && !ocultarBarraSuperior) {
                        val esChatIndividual = chatId != com.renea.arete_social.domain.repository.ID_CHAT_GENERAL
                        BarraSuperiorChat(
                            titulo = tituloChat.ifBlank { "Chat" },
                            mostrarBotonSalas = esChatIndividual,
                            onAtras = { onVolverAlMapa() },
                            mostrarMichi = true,
                            onAccionDerecha = if (esChatIndividual) {
                                { mostrarMenuModeración = true }
                            } else null
                        )
                    }

                    // Menú de opciones de conversación (DropdownMenu inline)
                    if (mostrarMenuModeración) {
                        androidx.compose.material3.DropdownMenu(
                            expanded = mostrarMenuModeración,
                            onDismissRequest = { mostrarMenuModeración = false }
                        ) {
                            if (actual.interlocutor != null) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text("🚩 Reportar conversación") },
                                    onClick = { mostrarMenuModeración = false; mostrarDialogoReportar = true }
                                )
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text("🚫 Bloquear contacto") },
                                    onClick = { mostrarMenuModeración = false; mostrarDialogoBloquear = true }
                                )
                            }
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("🗑️ Eliminar conversación", color = MaterialTheme.colorScheme.error) },
                                onClick = { mostrarMenuModeración = false; mostrarDialogoEliminarConversacion = true }
                            )
                        }
                    }

                    // Toast de aviso de moderación
                    actual.avisoModeracion?.let { aviso ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.secondary)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = aviso,
                                color = MaterialTheme.colorScheme.onSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Cabecera de la persona (solo chats 1-a-1): foto + nombre, tocable → su perfil.
                    actual.interlocutor?.let { otro ->
                        CabeceraInterlocutor(
                            interlocutor = otro,
                            esE2ee = actual.esE2ee,
                            onClick = onVerPerfil?.let { abrir -> { abrir(otro.id) } }
                        )
                    }

                    actual.errorEnvio?.let { mensajeError ->
                        Text(
                            text = mensajeError,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }

                    alertaTofuPeerId?.let { peerId ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF331400))
                                .border(1.dp, Color(0xFFFF9800), RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "⚠️ ALERTA DE SEGURIDAD (TOFU)",
                                    color = Color(0xFFFFB74D),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "La clave de identidad de este contacto cambió respecto a la sesión previa. Si reinstaló la app o cambió de celular, puedes pulsar Confiar.",
                                    color = Color(0xFFFFE0B2),
                                    fontSize = 10.sp
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                modifier = Modifier.padding(start = 8.dp)
                            ) {
                                Text(
                                    text = "Confiar",
                                    color = Color(0xFF81C784),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF1B5E20))
                                        .clickable { viewModel.confiarEnNuevaIdentidad(peerId) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Ignorar",
                                    color = Color(0xFFFF9800),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { viewModel.descartarAlertaTofu() }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    LazyColumn(
                        state = estadoLista,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val mensajesVisibles = actual.mensajes.distinctBy { it.id }
                        itemsIndexed(mensajesVisibles, key = { _, m -> "${m.remitenteId}:${m.id}" }) { indice, mensaje ->
                            // Como en cualquier red social: foto + nombre solo en el primer mensaje
                            // de una racha de la misma persona; los siguientes quedan alineados debajo.
                            val primeroDeRacha = indice == 0 ||
                                mensajesVisibles[indice - 1].remitenteId != mensaje.remitenteId
                            val refMedia = (com.renea.arete_social.feature.mensajeria.CodecContenidoChat.decodificar(mensaje.contenido)
                                as? com.renea.arete_social.feature.mensajeria.ContenidoChat.ReferenciaMultimedia)
                            BurbujaMensaje(
                                mensaje = mensaje,
                                mostrarRemitente = primeroDeRacha,
                                onVerPerfil = onVerPerfil,
                                onVerComunidad = onVerComunidad,
                                onVerEvento = onVerEvento,
                                onEliminarMensaje = { mensajeAEliminar = it },
                                chatId = chatId,
                                gestorMediaChat = gestorMediaChat,
                                estadoMedia = refMedia?.let { estadosMedia[it.attachmentId] },
                                onAbrirVisorFoto = { fotoVisor = it },
                                onAbrirReproductorVideo = { ref, remitenteId -> videoVisor = ref to remitenteId }
                            )
                        }
                    }

                    // Barra de entrada con diseño táctico moderno
                    BarraEntradaMensaje(
                        texto = textoNuevo,
                        onTextoCambia = { textoNuevo = it },
                        placeholder = if (actual.esE2ee) "Mensaje cifrado..." else "Escribe un mensaje...",
                        onAdjuntarClick = { mostrarDialogoAdjuntar = true },
                        onEnviarClick = {
                            if (textoNuevo.isNotBlank()) {
                                val txt = textoNuevo
                                textoNuevo = ""
                                viewModel.enviar(txt)
                            }
                        }
                    )
                }
            }

            // Diálogo para adjuntar comunidades o eventos unidos
            if (mostrarDialogoAdjuntar) {
                DialogoAdjuntarContenido(
                    listaComunidades = listaComunidades,
                    listaEventos = listaEventos,
                    onDescartar = { mostrarDialogoAdjuntar = false },
                    onAdjuntarComunidad = { comunidad ->
                        mostrarDialogoAdjuntar = false
                        val tarjeta = com.renea.arete_social.feature.mensajeria.CodecContenidoChat.codificarComunidad(
                            comunidadId = comunidad.id,
                            nombre = comunidad.nombre,
                            tipo = comunidad.tipo,
                            descripcion = comunidad.descripcion
                        )
                        viewModel.enviar(tarjeta)
                    },
                    onAdjuntarEvento = { ev ->
                        mostrarDialogoAdjuntar = false
                        val tarjeta = com.renea.arete_social.feature.mensajeria.CodecContenidoChat.codificarEvento(
                            eventoId = ev.id,
                            titulo = ev.nombre,
                            fechaMs = ev.fecha,
                            descripcion = ev.descripcion
                        )
                        viewModel.enviar(tarjeta)
                    },
                    onAdjuntarFoto = if (gestorMediaChat != null && com.renea.arete_social.domain.model.FeatureFlags.CHAT_FOTOS) {
                        {
                            mostrarDialogoAdjuntar = false
                            selectorFotoChat.launch(
                                androidx.activity.result.PickVisualMediaRequest(
                                    androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        }
                    } else null,
                    onAdjuntarVideo = if (gestorMediaChat != null && com.renea.arete_social.domain.model.FeatureFlags.CHAT_VIDEO_LAN) {
                        {
                            mostrarDialogoAdjuntar = false
                            selectorVideoChat.launch(
                                androidx.activity.result.PickVisualMediaRequest(
                                    androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.VideoOnly
                                )
                            )
                        }
                    } else null
                )
            }

            // Diálogo: Reportar conversación
            val interlocutor = actual.interlocutor
            if (mostrarDialogoReportar && interlocutor != null) {
                DialogoReportar(
                    titulo = "Reportar conversación con ${interlocutor.nombre}",
                    nombreObjetivo = interlocutor.nombre,
                    mostrarOpcionBloquear = true,
                    onDismiss = { mostrarDialogoReportar = false },
                    onConfirmar = { motivo, descripcion, bloquearTambien ->
                        mostrarDialogoReportar = false
                        viewModel.enviarReporteConversacion(motivo, descripcion)
                        if (bloquearTambien) viewModel.bloquearInterlocutor()
                    }
                )
            }

            // Diálogo: Visor de foto privada (descifrada en memoria, sin temporales públicos)
            fotoVisor?.let { ref ->
                val bmpVisor by produceState<androidx.compose.ui.graphics.ImageBitmap?>(initialValue = null, key1 = ref.attachmentId) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val bytes = gestorMediaChat?.leerFotoLocal(ref.attachmentId) ?: return@withContext null
                        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }
                }
                AlertDialog(
                    onDismissRequest = { fotoVisor = null },
                    title = { Text("📷 Foto del chat", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val bmpActual = bmpVisor
                            if (bmpActual != null) {
                                androidx.compose.foundation.Image(
                                    bitmap = bmpActual,
                                    contentDescription = "Foto ampliada",
                                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
                                )
                            } else {
                                Text("Cargando foto privada...", fontSize = 12.sp)
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { confirmarExportarFoto = ref }) {
                            Text("Guardar en galería")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { fotoVisor = null }) {
                            Text("Cerrar")
                        }
                    }
                )
            }

            // Reproductor privado de vídeo (streaming desde almacenamiento cifrado, sin temporales en claro)
            videoVisor?.let { (ref, remitenteId) ->
                val cekB64 = ref.cekBase64
                AlertDialog(
                    onDismissRequest = { videoVisor = null },
                    title = { Text("🎬 Vídeo del chat", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
                    text = {
                        if (gestorMediaChat != null && !cekB64.isNullOrBlank()) {
                            androidx.compose.ui.viewinterop.AndroidView(
                                factory = { ctx ->
                                    android.view.SurfaceView(ctx).apply {
                                        val mp = android.media.MediaPlayer()
                                        val ds = gestorMediaChat.abrirVideoDataSource(
                                            attachmentId = ref.attachmentId,
                                            chatId = chatId,
                                            remitenteId = remitenteId,
                                            cekBase64 = cekB64,
                                            tamanoPlain = ref.bytes
                                        )
                                        if (ds != null) {
                                            holder.addCallback(object : android.view.SurfaceHolder.Callback {
                                                override fun surfaceCreated(h: android.view.SurfaceHolder) {
                                                    runCatching {
                                                        mp.setDisplay(h)
                                                        mp.setDataSource(ds)
                                                        mp.prepareAsync()
                                                        mp.setOnPreparedListener { it.start() }
                                                    }
                                                }
                                                override fun surfaceChanged(h: android.view.SurfaceHolder, f: Int, w: Int, h2: Int) = Unit
                                                override fun surfaceDestroyed(h: android.view.SurfaceHolder) {
                                                    runCatching { mp.release() }
                                                    runCatching { ds.close() }
                                                }
                                            })
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(240.dp)
                            )
                        } else {
                            Text("Vídeo no disponible.", fontSize = 12.sp)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { videoVisor = null }) {
                            Text("Cerrar")
                        }
                    }
                )
            }

            // Advertencia de compresión para vídeos > 25 MB
            videoPendienteComprimir?.let { uriPesado ->
                AlertDialog(
                    onDismissRequest = { if (!comprimiendoVideo) videoPendienteComprimir = null },
                    title = { Text("Vídeo pesado", fontWeight = FontWeight.Bold) },
                    text = {
                        Text(
                            if (comprimiendoVideo) "Comprimiendo vídeo para poder enviarlo..."
                            else "Este vídeo pesa más de 25 MB, se comprimirá para poder enviarlo.",
                            fontSize = 13.sp
                        )
                    },
                    confirmButton = {
                        TextButton(
                            enabled = !comprimiendoVideo,
                            onClick = {
                                comprimiendoVideo = true
                                scopeMedia.launch {
                                    runCatching {
                                        com.renea.arete_social.gui.media.ComprimirVideo.comprimir(
                                            context = contextoChat,
                                            uri = uriPesado,
                                            maxBytes = ChatMediaLan.MAX_VIDEO_BYTES
                                        )
                                    }.onSuccess { archivoComprimido ->
                                        comprimiendoVideo = false
                                        videoPendienteComprimir = null
                                        enviarVideoDesdeUri(android.net.Uri.fromFile(archivoComprimido), archivoComprimido)
                                    }.onFailure { err ->
                                        comprimiendoVideo = false
                                        videoPendienteComprimir = null
                                        android.widget.Toast.makeText(
                                            contextoChat,
                                            err.message ?: "No se pudo enviar: el vídeo sigue siendo demasiado pesado.",
                                            android.widget.Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            }
                        ) {
                            Text(if (comprimiendoVideo) "Comprimiendo..." else "Comprimir y enviar")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            enabled = !comprimiendoVideo,
                            onClick = { videoPendienteComprimir = null }
                        ) {
                            Text("Cancelar")
                        }
                    }
                )
            }

            // Advertencia explícita antes de exportar fuera del almacenamiento privado
            confirmarExportarFoto?.let { ref ->
                AlertDialog(
                    onDismissRequest = { confirmarExportarFoto = null },
                    title = { Text("¿Exportar a la galería?") },
                    text = {
                        Text(
                            "Esta foto dejará de estar protegida en el almacenamiento privado de Aréte y podrá ser visible para otras aplicaciones del dispositivo.",
                            fontSize = 13.sp
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmarExportarFoto = null
                            scopeMedia.launch(kotlinx.coroutines.Dispatchers.IO) {
                                val ok = runCatching {
                                    val bytes = gestorMediaChat?.leerFotoLocal(ref.attachmentId) ?: return@runCatching false
                                    val valores = android.content.ContentValues().apply {
                                        put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "Arete_${ref.attachmentId}.jpg")
                                        put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                                    }
                                    val uri = contextoChat.contentResolver.insert(
                                        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                        valores
                                    ) ?: return@runCatching false
                                    contextoChat.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                                    true
                                }.getOrDefault(false)
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                    android.widget.Toast.makeText(
                                        contextoChat,
                                        if (ok) "Foto guardada en galería" else "No se pudo exportar la foto",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }) {
                            Text("Exportar")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmarExportarFoto = null }) {
                            Text("Cancelar")
                        }
                    }
                )
            }

            mensajeAEliminar?.let { mensaje ->
                AlertDialog(
                    onDismissRequest = { mensajeAEliminar = null },
                    title = { Text("¿Eliminar mensaje?") },
                    confirmButton = {
                        TextButton(onClick = {
                            mensajeAEliminar = null
                            viewModel.eliminarMensaje(mensaje.id) {
                                val adjunto = com.renea.arete_social.feature.mensajeria.CodecContenidoChat
                                    .decodificar(mensaje.contenido) as? com.renea.arete_social.feature.mensajeria.ContenidoChat.ReferenciaMultimedia
                                adjunto?.let { gestorMediaChat?.cancelarYLimpiar(it.attachmentId) }
                            }
                        }) { Text("Eliminar") }
                    },
                    dismissButton = {
                        TextButton(onClick = { mensajeAEliminar = null }) { Text("Cancelar") }
                    }
                )
            }

            // Diálogo: Confirmar bloqueo
            if (mostrarDialogoBloquear && interlocutor != null) {
                DialogoConfirmarBloqueo(
                    nombre = interlocutor.nombre,
                    onDismiss = { mostrarDialogoBloquear = false },
                    onConfirmar = {
                        mostrarDialogoBloquear = false
                        viewModel.bloquearInterlocutor()
                    }
                )
            }

            // Diálogo: Confirmar eliminación de la conversación entera
            if (mostrarDialogoEliminarConversacion) {
                AlertDialog(
                    onDismissRequest = { mostrarDialogoEliminarConversacion = false },
                    title = { Text("¿Eliminar conversación entera?") },
                    text = {
                        Text(
                            text = "Se eliminarán todos los mensajes de esta conversación en este dispositivo.",
                            fontSize = 13.sp
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                mostrarDialogoEliminarConversacion = false
                                viewModel.eliminarConversacion {
                                    onVolverAlMapa?.invoke()
                                }
                            }
                        ) {
                            Text(
                                text = "Eliminar todo",
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { mostrarDialogoEliminarConversacion = false }) {
                            Text("Cancelar")
                        }
                    }
                )
            }

            // Diálogo: Confirmar eliminación de conversación desde la lista de Activos
            conversacionAEliminarPorItem?.let { chatItem ->
                AlertDialog(
                    onDismissRequest = { conversacionAEliminarPorItem = null },
                    title = { Text("¿Eliminar conversación con ${chatItem.remitenteNombre}?") },
                    text = {
                        Text(
                            text = "Se eliminarán todos los mensajes de este chat en este dispositivo.",
                            fontSize = 13.sp
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                val cId = chatItem.chatId
                                conversacionAEliminarPorItem = null
                                viewModel.eliminarConversacionDirecta(cId)
                            }
                        ) {
                            Text(
                                text = "Eliminar",
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { conversacionAEliminarPorItem = null }) {
                            Text("Cancelar")
                        }
                    }
                )
            }
        }
    }
    }
}
