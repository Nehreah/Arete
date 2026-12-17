package com.renea.arete_social.gui.auth.perfil

import com.renea.arete_social.R
import com.renea.arete_social.gui.theme.AreteIllustratedEmptyState
import androidx.compose.material3.MaterialTheme
import com.renea.arete_social.gui.theme.ModoTema
import com.renea.arete_social.gui.theme.PreferenciaTemaApp
import android.content.Context
import android.net.Uri
import android.util.Base64
import com.renea.arete_social.gui.media.ImportarImagen
import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.renea.arete_social.domain.model.PublicacionPerfil
import com.renea.arete_social.domain.model.ProtocoloPerfilMediaBle.MAX_FOTO_BITACORA_LAN_BYTES
import com.renea.arete_social.domain.model.TipoPublicacionPerfil
import com.renea.arete_social.domain.model.Usuario
import com.renea.arete_social.domain.model.Visibilidad
import com.renea.arete_social.feature.auth.PerfilUiState
import com.renea.arete_social.feature.auth.PerfilViewModel
import com.renea.arete_social.feature.cartas.CartasViewModel
import com.renea.arete_social.feature.libreria.LibreriaViewModel
import com.renea.arete_social.gui.cartas.CartasContenido
import com.renea.arete_social.gui.libreria.LibreriaContenido
import com.renea.arete_social.gui.theme.SelectorPildoras
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import com.renea.arete_social.gui.theme.AmbienteAssets
import com.renea.arete_social.gui.theme.LocalCicloDia
import com.renea.arete_social.gui.theme.LocalRadarColors
import com.renea.arete_social.gui.theme.RadarButton
import com.renea.arete_social.gui.theme.RadarErrorScreen
import com.renea.arete_social.gui.theme.RadarLoading
import com.renea.arete_social.gui.theme.RadarLoadingScreen
import com.renea.arete_social.gui.theme.RadarOutlinedButton
import com.renea.arete_social.gui.theme.RadarTextField
import com.renea.arete_social.gui.auth.DialogoEulaNormas


/**
 * Perfil Propio: Rediseño simple, moderno y social:
 * - Avatar con foto / inicial y botón rápido para cambiar imagen.
 * - Acceso directo a contenido social sin barra de métricas.
 * - Lista de "Mis Amigos" con botones rápidos para Chat, Videollamada y Perfil.
 * - Edición de datos personales (Nombre, Bio, Visibilidad).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PerfilScreen(
    viewModel: PerfilViewModel,
    cartasViewModel: CartasViewModel,
    libreriaViewModel: LibreriaViewModel,
    modifier: Modifier = Modifier,
    onAbrirChat: ((chatId: String, nombre: String) -> Unit)? = null,
    onAbrirChatConUsuario: ((usuarioId: String, nombre: String) -> Unit)? = null,
    onIniciarVideollamada: ((contactoId: String, nombre: String, foto: String?) -> Unit)? = null,
    onVerPerfilAmigo: ((usuarioId: String) -> Unit)? = null,
    onGestionarIdentidad: (() -> Unit)? = null,
    onCerrarSesion: () -> Unit = {},
    onEliminarCuenta: () -> Unit = {}
) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val amigos by viewModel.amigos.collectAsStateWithLifecycle()
    var refrescando by remember { mutableStateOf(false) }
    if (estado !is PerfilUiState.Cargando) refrescando = false

    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refrescando,
        onRefresh = { refrescando = true; viewModel.recargar() },
        modifier = modifier
    ) {
        when (val actual = estado) {
            is PerfilUiState.Cargando -> RadarLoadingScreen()

            is PerfilUiState.Error -> RadarErrorScreen(mensaje = actual.mensaje)

            is PerfilUiState.Listo -> {
            var nombre by remember(actual.usuario.id) { mutableStateOf(actual.usuario.nombre) }
            var descripcion by remember(actual.usuario.id) { mutableStateOf(actual.usuario.descripcion) }
            var uriParaRecorte by remember { mutableStateOf<Uri?>(null) }
            var uriParaPortada by remember { mutableStateOf<Uri?>(null) }
            var confirmarQuitarPortada by remember { mutableStateOf(false) }
            val contextoPerfil = LocalContext.current
            val preferenciasEncuesta = remember(contextoPerfil) {
                contextoPerfil.getSharedPreferences("antired_perfil_inicial", Context.MODE_PRIVATE)
            }
            val claveEncuestaOmitida = "omitida_${actual.usuario.id}"
            val perfilIncompleto = actual.usuario.hobby.isNullOrBlank() || actual.usuario.deporte.isNullOrBlank() ||
                actual.usuario.ritmoMusical.isNullOrBlank() || actual.usuario.serieFavorita.isNullOrBlank() ||
                actual.usuario.libroFavorito.isNullOrBlank() || actual.usuario.signoZodiacal.isNullOrBlank()
            var mostrarPerfilInicial by remember(actual.usuario.id) {
                mutableStateOf(perfilIncompleto && if (viewModel.sesionEsInvitado) {
                    !com.renea.arete_social.feature.auth.GestorPerfilDatosTemporales.fueEncuestaOmitida(actual.usuario.id)
                } else {
                    !preferenciasEncuesta.getBoolean(claveEncuestaOmitida, false)
                })
            }
            fun marcarEncuestaResuelta() {
                if (viewModel.sesionEsInvitado) {
                    com.renea.arete_social.feature.auth.GestorPerfilDatosTemporales.marcarEncuestaOmitida(actual.usuario.id)
                } else {
                    preferenciasEncuesta.edit().putBoolean(claveEncuestaOmitida, true).apply()
                }
                mostrarPerfilInicial = false
            }
            if (mostrarPerfilInicial) {
                PerfilInicialDialog(
                    usuario = actual.usuario,
                    onGuardar = { nuevoNombre, hobby, deporte, ritmo, serie, libro, signo ->
                        if (nuevoNombre != actual.usuario.nombre) viewModel.actualizarPerfil(nuevoNombre, actual.usuario.descripcion)
                        viewModel.actualizarDatosPersonales(hobby, deporte, ritmo, serie, libro, signo)
                        marcarEncuestaResuelta()
                    },
                    onCerrar = { marcarEncuestaResuelta() }
                )
            }

            // Diálogo de recorte y centrado interactivo de foto
            uriParaRecorte?.let { uri ->
                EditorRecorteFotoDialog(
                    uri = uri,
                    onDismiss = { uriParaRecorte = null },
                    onFotoRecortada = { bytes, extension ->
                        uriParaRecorte = null
                        viewModel.subirFoto(bytes, extension)
                    }
                )
            }

            // Ajuste de la portada (arrastrar, zoom, girar) antes de guardarla
            uriParaPortada?.let { uri ->
                EditorPortadaDialog(
                    uri = uri,
                    onDismiss = { uriParaPortada = null },
                    onPortadaLista = { bytes, extension ->
                        uriParaPortada = null
                        viewModel.subirPortada(bytes, extension)
                    }
                )
            }

            if (confirmarQuitarPortada) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { confirmarQuitarPortada = false },
                    title = { Text("¿Quitar la portada?") },
                    text = { Text("Volverás a la portada por defecto.") },
                    confirmButton = {
                        androidx.compose.material3.TextButton(onClick = {
                            confirmarQuitarPortada = false
                            viewModel.quitarPortada()
                        }) { Text("Quitar") }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(onClick = { confirmarQuitarPortada = false }) { Text("Cancelar") }
                    }
                )
            }

            var pestanaSocial by remember { mutableIntStateOf(0) }
            var subPestanaAmigos by remember { mutableIntStateOf(0) }
            var mostrarAjustes by remember { mutableStateOf(false) }
            val solicitudes by viewModel.solicitudes.collectAsStateWithLifecycle()
            val mensajesRecibidos by viewModel.mensajesRecibidos.collectAsStateWithLifecycle()
            val publicaciones by viewModel.publicaciones.collectAsStateWithLifecycle()
            val estadoCartas by cartasViewModel.estado.collectAsStateWithLifecycle()
            val estadoLibreria by libreriaViewModel.estado.collectAsStateWithLifecycle()
            // Al entrar a Cartas se refresca el buzón (no hay empuje en tiempo real).
            LaunchedEffect(pestanaSocial) { if (pestanaSocial == PESTANA_CARTAS) cartasViewModel.recargar() }

            val context = LocalContext.current
            // Avisos del ViewModel (p. ej. no se pudo publicar o cambiar la privacidad).
            LaunchedEffect(viewModel) {
                viewModel.avisos.collect { aviso ->
                    android.widget.Toast.makeText(context, aviso, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            var fotoAReemplazar by rememberSaveable(actual.usuario.id) { mutableStateOf<String?>(null) }
            var notaAEditar by rememberSaveable(actual.usuario.id) { mutableStateOf<String?>(null) }
            val scopeImportacion = androidx.compose.runtime.rememberCoroutineScope()
            var importacionBitacora by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
            val launcherFotoMatrix = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.PickVisualMedia()
            ) { uri ->
                val idFoto = fotoAReemplazar
                fotoAReemplazar = null
                if (uri != null) {
                    importacionBitacora?.cancel()
                    importacionBitacora = scopeImportacion.launch {
                        try {
                            val bytes = ImportarImagen.jpeg(context, uri, 1_200, MAX_FOTO_BITACORA_LAN_BYTES)
                            val dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                            if (idFoto == null) viewModel.publicarFotoMatrix(dataUrl)
                            else viewModel.reemplazarFotoBitacora(idFoto, dataUrl)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            android.widget.Toast.makeText(context, e.message ?: "No se pudo leer la foto.", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }

            val misNotas = publicaciones.filter {
                it.usuarioId == actual.usuario.id &&
                        it.tipo == TipoPublicacionPerfil.TEXTO_RETRO &&
                        it.estaVigenteSemanal()
            }
            val misFotos = publicaciones.filter {
                it.usuarioId == actual.usuario.id &&
                        it.tipo == TipoPublicacionPerfil.FOTO_MATRIX &&
                        it.estaVigenteSemanal()
            }
            misNotas.firstOrNull { it.id == notaAEditar }?.let { nota ->
                DialogoEditarNotaBitacora(
                    nota = nota,
                    onGuardar = { viewModel.editarNotaBitacora(nota.id, it) },
                    onCerrar = { notaAEditar = null }
                )
            }

            Column(
                modifier = modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                // ====================================================
                // 1. CABECERA SOCIAL DEL PERFIL
                // ====================================================
                CabeceraSocialPerfil(
                    fotoUrl = actual.usuario.foto,
                    nombre = actual.usuario.nombre,
                    descripcion = actual.usuario.descripcion,
                    hobby = actual.usuario.hobby,
                    deporte = actual.usuario.deporte,
                    ritmoMusical = actual.usuario.ritmoMusical,
                    serieFavorita = actual.usuario.serieFavorita,
                    libroFavorito = actual.usuario.libroFavorito,
                    signoZodiacal = actual.usuario.signoZodiacal,
                    subiendoFoto = actual.subiendoFoto,
                    onSeleccionarImagen = { uriParaRecorte = it },
                    portadaUrl = actual.usuario.portada,
                    subiendoPortada = actual.subiendoPortada,
                    onSeleccionarPortada = { uriParaPortada = it },
                    onQuitarPortada = { confirmarQuitarPortada = true },
                    onAjustesClick = { mostrarAjustes = true },
                    pestanaActiva = pestanaSocial,
                    onPestanaCambia = { pestanaSocial = it },
                    numNotas = misNotas.size,
                    numFotos = misFotos.size,
                    numAmigos = amigos.size,
                    numSolicitudes = solicitudes.size,
                    numMensajes = mensajesRecibidos.size,
                    numCartasSinLeer = estadoCartas.sinLeer,
                    numObras = estadoLibreria.obras.size,
                    esInvitado = viewModel.sesionEsInvitado,
                    perfilPrivado = actual.usuario.perfilPrivado
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    TiraGustosPerfil(
                        hobby = actual.usuario.hobby,
                        deporte = actual.usuario.deporte,
                        ritmoMusical = actual.usuario.ritmoMusical,
                        serieFavorita = actual.usuario.serieFavorita,
                        libroFavorito = actual.usuario.libroFavorito,
                        signoZodiacal = actual.usuario.signoZodiacal
                    )

                // ====================================================
                // 2. CONTENIDO SEGÚN PESTAÑA SOCIAL
                // ====================================================
                if (pestanaSocial == PESTANA_AMIGOS) {
                    SelectorPildoras(
                        opciones = listOf("Mis amigos (${amigos.size})", "Mis solicitudes (${solicitudes.size})"),
                        seleccion = subPestanaAmigos,
                        onSeleccion = { subPestanaAmigos = it }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
                if (pestanaSocial == PESTANA_BITACORA) {
                    // BITÁCORA: el compositor y todas las publicaciones (texto e imagen)
                    // comparten una sola línea temporal.
                    CajaEscribirNotaRetro(
                         onPublicar = viewModel::publicarNotaTexto,
                         onSubirImagen = {
                             fotoAReemplazar = null
                            launcherFotoMatrix.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    val publicacionesBitacora = (misNotas + misFotos).sortedByDescending { it.timestamp }
                    if (publicacionesBitacora.isEmpty()) {
                        EstadoVacioPerfil(
                            icono = "✧",
                            titulo = "Tu bitácora empieza aquí",
                            descripcion = "Escribe una nota o comparte una imagen. Las publicaciones conservan su vigencia de siete días."
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            publicacionesBitacora.forEach { publicacion ->
                                if (publicacion.tipo == TipoPublicacionPerfil.TEXTO_RETRO) {
                                    TarjetaNotaRetro(
                                        publicacion = publicacion,
                                        esPropia = true,
                                        usuarioIdActual = actual.usuario.id,
                                        onLikeClick = { viewModel.toggleLike(publicacion.id) },
                                        onEliminarClick = { viewModel.eliminarPublicacion(publicacion.id) },
                                        onEditarClick = if (viewModel.permiteEditarBitacora) {
                                            { notaAEditar = publicacion.id }
                                        } else null
                                    )
                                } else {
                                    TarjetaFotoMatrix(
                                        publicacion = publicacion,
                                        esPropia = true,
                                        usuarioIdActual = actual.usuario.id,
                                        onLikeClick = { viewModel.toggleLike(publicacion.id) },
                                        onEliminarClick = { viewModel.eliminarPublicacion(publicacion.id) },
                                        onReemplazarClick = if (viewModel.permiteEditarBitacora) {
                                            {
                                                fotoAReemplazar = publicacion.id
                                                launcherFotoMatrix.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            }
                                        } else null
                                    )
                                }
                            }
                        }
                    }
                } else if (pestanaSocial == PESTANA_AMIGOS && subPestanaAmigos == 0) {
                    // Amigos confirmados; las solicitudes se consultan en el selector interno.
                    if (amigos.isEmpty()) {
                        EstadoVacioPerfil(
                            icono = "👥",
                            titulo = "Aún no tienes amigos agregados",
                            descripcion = "Toca el perfil de cualquier persona para enviarle una solicitud de amistad."
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            amigos.forEach { amigo ->
                                TarjetaAmigoSocial(
                                    amigo = amigo,
                                    onAbrirChat = {
                                        onAbrirChatConUsuario?.invoke(amigo.id, amigo.nombre)
                                            ?: onAbrirChat?.invoke(amigo.id, amigo.nombre)
                                    },
                                    onIniciarVideollamada = {
                                        onIniciarVideollamada?.invoke(amigo.id, amigo.nombre, amigo.foto)
                                    },
                                    onVerPerfil = {
                                        onVerPerfilAmigo?.invoke(amigo.id)
                                    },
                                    onEliminar = {
                                        viewModel.eliminarAmigo(amigo.id)
                                    }
                                )
                            }
                        }
                    }
                } else if (pestanaSocial == PESTANA_AMIGOS && subPestanaAmigos == 1) {
                    // Solicitudes dentro de la sección Amigos.
                    if (solicitudes.isEmpty()) {
                        EstadoVacioPerfil(
                            icono = "📩",
                            titulo = "Sin solicitudes pendientes",
                            descripcion = "Cuando alguien te envíe una solicitud de amistad aparecerá aquí para que la aceptes."
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            solicitudes.forEach { solicitud ->
                                TarjetaSolicitudAmistad(
                                    solicitud = solicitud,
                                    onAceptar = { viewModel.aceptarSolicitud(solicitud) },
                                    onRechazar = { viewModel.rechazarSolicitud(solicitud.remitenteId) }
                                )
                            }
                        }
                    }
                } else if (pestanaSocial == PESTANA_CARTAS) {
                    CartasContenido(
                        estado = estadoCartas,
                        onRecargar = cartasViewModel::recargar,
                        onAbrir = cartasViewModel::abrir,
                        onEliminar = cartasViewModel::eliminar,
                        onConsumirMensaje = cartasViewModel::consumirMensaje
                    )
                } else if (pestanaSocial == PESTANA_LIBRERIA) {
                    LibreriaContenido(
                        estado = estadoLibreria,
                        onPublicar = libreriaViewModel::publicar,
                        onEliminar = libreriaViewModel::eliminar,
                        onCompartirEnMapa = libreriaViewModel::compartirEnMapa,
                        onAbrirPdf = libreriaViewModel::abrirPdf,
                        onRecargar = libreriaViewModel::recargar,
                        onConsumirMensaje = libreriaViewModel::consumirMensaje
                    )
                } else {
                    // Pestaña de Mensajes Directos Recibidos
                    if (mensajesRecibidos.isEmpty()) {
                        EstadoVacioPerfil(
                            icono = "💬",
                            titulo = "Bandeja de mensajes directos",
                            descripcion = "Aquí aparecen tus conversaciones privadas y mensajes directos 1-a-1."
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            mensajesRecibidos.forEach { item ->
                                TarjetaMensajeRecibido(
                                    item = item,
                                    onAbrirChat = {
                                        onAbrirChat?.invoke(item.chatId, "Chat: ${item.remitenteNombre}")
                                    }
                                )
                            }
                        }
                    }
                }
                }
            }

            // ====================================================
            // DIÁLOGOS MODALES TÁCTICOS (AJUSTES; la visibilidad se cambia ahí)
            // ====================================================
            if (mostrarAjustes) {
                // Ajuste local del teléfono (no se guarda en el servidor): se aplica al instante.
                val contextoAjustes = androidx.compose.ui.platform.LocalContext.current
                var compartirPorCercania by androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(
                        com.renea.arete_social.data.local.ajustes.AjustesPases.compartirActivado(contextoAjustes)
                    )
                }
                var minutosInactividad by androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(
                        com.renea.arete_social.data.local.ajustes.AjustesInactividadUbicacion.minutosInactividad(contextoAjustes)
                    )
                }
                var soloTextoEnDatos by androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(
                        com.renea.arete_social.data.local.ajustes.AjustesRed.soloTextoEnDatosMoviles(contextoAjustes)
                    )
                }
                var relayActivo by androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(
                        com.renea.arete_social.data.local.ajustes.AjustesRed.relayActivo(contextoAjustes)
                    )
                }
                DialogoAjustesPerfil(
                    nombre = nombre,
                    onNombreCambia = { nombre = it },
                    descripcion = descripcion,
                    onDescripcionCambia = { descripcion = it },
                    visibilidad = actual.usuario.estadoVisibilidad,
                    onVisibilidadCambia = { viewModel.actualizarVisibilidad(it) },
                    perfilPrivado = actual.usuario.perfilPrivado,
                    onPerfilPrivadoCambia = { viewModel.actualizarPerfilPrivado(it) },
                    compartirPorCercania = compartirPorCercania,
                    onCompartirPorCercaniaCambia = {
                        compartirPorCercania = it
                        com.renea.arete_social.data.local.ajustes.AjustesPases.definirCompartir(contextoAjustes, it)
                    },
                    minutosInactividad = minutosInactividad,
                    onMinutosInactividadCambia = {
                        minutosInactividad = it
                        com.renea.arete_social.data.local.ajustes.AjustesInactividadUbicacion.definirMinutosInactividad(contextoAjustes, it)
                    },
                    soloTextoEnDatosMoviles = soloTextoEnDatos,
                    relayActivo = relayActivo,
                    onRelayActivoCambia = {
                        relayActivo = it
                        com.renea.arete_social.data.local.ajustes.AjustesRed.definirRelayActivo(contextoAjustes, it)
                    },
                    onSoloTextoEnDatosMovilesCambia = {
                        soloTextoEnDatos = it
                        com.renea.arete_social.data.local.ajustes.AjustesRed.definirSoloTextoEnDatosMoviles(contextoAjustes, it)
                    },
                    guardando = actual.guardando,
                    onGuardar = {
                        viewModel.actualizarPerfil(nombre, descripcion)
                        mostrarAjustes = false
                    },
                    onEditarGustos = {
                        mostrarAjustes = false
                        mostrarPerfilInicial = true
                    },
                    onGestionarIdentidad = onGestionarIdentidad?.let { callback ->
                        {
                            mostrarAjustes = false
                            callback()
                        }
                    },
                    onCerrarSesion = {
                        mostrarAjustes = false
                        onCerrarSesion()
                    },
                    onEliminarCuenta = {
                        mostrarAjustes = false
                        onEliminarCuenta()
                    },
                    onDismiss = { mostrarAjustes = false }
                )
            }
        }
    }
    }
}

@Composable
private fun EstadoVacioPerfil(icono: String, titulo: String, descripcion: String) {
    val illustration = when (icono) {
        "👥" -> R.drawable.ui_profile_friends
        "📩" -> R.drawable.ui_profile_mail
        "✧" -> R.drawable.ui_profile_note
        else -> R.drawable.ui_profile_chat
    }
    AreteIllustratedEmptyState(illustration, titulo, descripcion)
}
