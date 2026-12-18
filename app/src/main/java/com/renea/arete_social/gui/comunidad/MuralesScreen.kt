package com.renea.arete_social.gui.comunidad

import com.renea.arete_social.gui.theme.pixelCorners
import com.renea.arete_social.gui.theme.AreteIllustratedEmptyState
import com.renea.arete_social.R
import android.Manifest
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.renea.arete_social.gui.media.ImportarImagen
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.renea.arete_social.data.local.mural.RepositorioMuralesLocal
import com.renea.arete_social.domain.model.CambioFotoPublicacion
import androidx.compose.runtime.key
import com.renea.arete_social.domain.model.Comunidad
import com.renea.arete_social.domain.model.MotivoReporte
import com.renea.arete_social.domain.model.PublicacionMural
import com.renea.arete_social.domain.model.TipoReporte
import com.renea.arete_social.domain.repository.RepositorioModeracion
import com.renea.arete_social.gui.moderacion.DialogoReportar
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import com.renea.arete_social.domain.util.formatearFechaHoraMural

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuralesScreen(
    repositorio: RepositorioMuralesLocal,

    usuarioId: String,
    autorNombre: String,
    comunidades: List<Comunidad>,
    modifier: Modifier = Modifier,
    muralAbiertoExterno: Boolean? = null,
    onCambioMural: ((abierto: Boolean, comunidadId: String?, titulo: String) -> Unit)? = null,
    ocultarEncabezado: Boolean = false,
    repositorioModeracion: RepositorioModeracion? = null,
    comunidadIdFija: String? = null
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    var comunidadId by rememberSaveable(comunidadIdFija) { mutableStateOf<String?>(comunidadIdFija) }
    var muralAbierto by rememberSaveable(comunidadIdFija) { mutableStateOf(comunidadIdFija != null) }
    var texto by remember { mutableStateOf("") }
    var publicaciones by remember(comunidadId, muralAbierto) { mutableStateOf<List<PublicacionMural>>(emptyList()) }
    var fotoBytes by remember(comunidadId, muralAbierto) { mutableStateOf<ByteArray?>(null) }
    var cargando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var importacion by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var importando by remember { mutableStateOf(false) }

    fun recargar() {
        val destino = comunidadId
        scope.launch {
            cargando = true
            error = null
            try {
                val lista = withContext(Dispatchers.IO) { repositorio.listar(destino) }
                if (comunidadId == destino && muralAbierto) publicaciones = lista
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (comunidadId == destino && muralAbierto) error = e.message ?: "No se pudieron cargar las publicaciones."
            } finally {
                cargando = false
            }
        }
    }

    val selectorFoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val destino = comunidadId
            importacion?.cancel()
            importando = true
            importacion = scope.launch {
                try {
                    val bytes = ImportarImagen.jpeg(context, uri, 1600, 1024 * 1024, 82)
                    if (comunidadId == destino && muralAbierto) {
                        fotoBytes = bytes
                        aviso = "Foto lista para publicar."
                        error = null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (comunidadId == destino && muralAbierto) error = e.message ?: "No se pudo leer la foto."
                } finally {
                    importando = false
                }
            }
        }
    }

    val directorioCamara = remember(context) { File(context.cacheDir, "mural-camara") }
    var nombreCaptura by rememberSaveable(comunidadId, muralAbierto) { mutableStateOf<String?>(null) }
    val captura = nombreCaptura?.let { File(directorioCamara, it) }
    DisposableEffect(captura, activity) {
        onDispose {
            if (activity?.isChangingConfigurations != true) captura?.delete()
        }
    }

    val contratoCamara = remember {
        object : ActivityResultContracts.TakePicture() {
            override fun createIntent(context: Context, input: Uri): Intent =
                super.createIntent(context, input).apply {
                    clipData = ClipData.newRawUri("Foto del mural", input)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }
        }
    }
    val camaraLauncher = rememberLauncherForActivityResult(contratoCamara) { guardada ->
        val captura = nombreCaptura?.let { File(directorioCamara, it) }
        if (captura != null) {
            if (!guardada) {
                captura.delete()
                nombreCaptura = null
            } else {
                scope.launch {
                    try {
                        val bytes = ImportarImagen.jpeg(1600, 1024 * 1024, 82) { captura.inputStream() }
                        if (nombreCaptura == captura.name && muralAbierto) {
                            fotoBytes = bytes
                            aviso = "Foto tomada. Lista para publicar."
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        if (nombreCaptura == captura.name) error = "No se pudo procesar la foto de cámara."
                    } finally {
                        captura.delete()
                        if (nombreCaptura == captura.name) nombreCaptura = null
                    }
                }
            }
        }
    }

    fun capturarFoto() {
        if (nombreCaptura != null) return
        var temporal: File? = null
        runCatching {
            if (!directorioCamara.isDirectory && !directorioCamara.mkdirs()) {
                throw IOException("No se pudo crear el directorio de cámara")
            }
            // El sistema puede terminar el proceso mientras la cámara externa está abierta.
            val limite = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
            directorioCamara.listFiles()?.forEach { archivo ->
                if (archivo.lastModified() < limite) archivo.delete()
            }
            val archivo = File.createTempFile("captura-", ".jpg", directorioCamara)
            temporal = archivo
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.mural.camara", archivo)
            nombreCaptura = archivo.name
            camaraLauncher.launch(uri)
        }.onFailure {
            temporal?.delete()
            nombreCaptura = null
            error = "No se pudo abrir la cámara."
        }
    }

    val permisoCamaraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concedido ->
        if (concedido) {
            capturarFoto()
        } else {
            error = "Se necesita permiso de cámara para tomar fotos."
        }
    }

    fun lanzarCamara() {
        val permiso = Manifest.permission.CAMERA
        if (ContextCompat.checkSelfPermission(context, permiso) == PackageManager.PERMISSION_GRANTED) {
            capturarFoto()
        } else {
            permisoCamaraLauncher.launch(permiso)
        }
    }

    LaunchedEffect(muralAbiertoExterno) {
        if (muralAbiertoExterno != null) {
            muralAbierto = muralAbiertoExterno
        }
    }

    val cicloVida = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(comunidadId, muralAbierto, cicloVida, repositorio) {
        if (!muralAbierto) return@LaunchedEffect
        val destino = comunidadId
        cicloVida.repeatOnLifecycle(Lifecycle.State.STARTED) {
            repositorio.observar(destino)
                .catch { error = "No se pudieron cargar las publicaciones." }
                .collect { publicaciones = it }
        }
    }

    PullToRefreshBox(
        isRefreshing = cargando && muralAbierto,
        onRefresh = { if (muralAbierto) recargar() },
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
        if (!muralAbierto) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
                item { ParcheInfoCard(R.drawable.ui_parche_wall, "Murales",
                    "Elige un espacio para ver y compartir publicaciones.") }
                item {
                    MuralSelectorCard(
                        icono = "🏛️", titulo = "Mural Aréte", subtitulo = "Publicaciones guardadas en este teléfono",
                        seleccionado = false, onClick = {
                            comunidadId = null
                            muralAbierto = true
                            aviso = null
                            error = null
                            onCambioMural?.invoke(true, null, "Mural Aréte")
                        }
                    )
                }
                if (comunidades.isNotEmpty()) {
                    item {
                        Text(
                            "MURALES DE TUS COMUNIDADES",
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    }
                    items(comunidades, key = { "comunidad-${it.id}" }) { comunidad ->
                        MuralSelectorCard(
                            icono = "👥", titulo = comunidad.nombre,
                            subtitulo = "Publicaciones compartidas dentro de esta comunidad",
                            seleccionado = false,
                            onClick = {
                                comunidadId = comunidad.id
                                muralAbierto = true
                                aviso = null
                                error = null
                                onCambioMural?.invoke(true, comunidad.id, comunidad.nombre)
                            }
                        )
                    }
                } else {
                    item {
                        AreteIllustratedEmptyState(R.drawable.ui_profile_book, "Murales de tus comunidades",
                            "Cuando formes parte de una comunidad, su mural aparecerá aquí.")
                    }
                }
            }
        } else {
            val tituloMural = if (comunidadId == null) "Mural Aréte" else comunidades.firstOrNull { it.id == comunidadId }?.nombre ?: "Mural de comunidad"
            if (!ocultarEncabezado) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        modifier = Modifier.size(42.dp).clickable {
                            muralAbierto = false
                            fotoBytes = null
                            error = null
                            aviso = null
                            onCambioMural?.invoke(false, null, "Parchate")
                        }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("‹", fontSize = 30.sp, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(tituloMural, color = MaterialTheme.colorScheme.onSurface, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(if (comunidadId == null) "Mural principal de Aréte" else "Mural de comunidad", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
            ) {
                Column(Modifier.padding(12.dp)) {
                    OutlinedTextField(
                        value = texto, onValueChange = { texto = it.take(2000) },
                        modifier = Modifier.fillMaxWidth(), placeholder = { Text("¿Qué quieres compartir?") }, minLines = 2
                    )
                    if (fotoBytes != null) Text("✓ Foto adjunta", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                    aviso?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        val listo = !cargando && nombreCaptura == null && !importando
                        Button(onClick = { selectorFoto.launch("image/*") }, enabled = listo) { Text("🖼️ Galería") }
                        Button(onClick = { lanzarCamara() }, enabled = listo) { Text("📷 Cámara") }
                        Button(enabled = listo && (texto.isNotBlank() || fotoBytes != null), onClick = {
                            val bytes = fotoBytes
                            val destino = comunidadId
                            val borrador = texto
                            scope.launch {
                                cargando = true
                                error = null
                                aviso = null
                                try {
                                    withContext(Dispatchers.IO) {
                                        if (bytes != null) repositorio.publicarFoto(usuarioId, autorNombre, bytes, destino, borrador)
                                        else repositorio.publicarTexto(usuarioId, autorNombre, borrador, destino)
                                    }
                                    if (comunidadId == destino && muralAbierto) {
                                        texto = ""
                                        fotoBytes = null
                                        aviso = "Guardado en este teléfono."
                                        recargar()
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    if (comunidadId == destino && muralAbierto) {
                                        error = e.message ?: "No se pudo publicar. Comprueba que perteneces a esa comunidad."
                                    }
                                } finally {
                                    cargando = false
                                }
                            }
                        }) { Text("Publicar") }
                    }
                }
            }
            if (cargando) CircularProgressIndicator(Modifier.size(26.dp).align(Alignment.CenterHorizontally))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (!cargando && publicaciones.isEmpty()) item {
                    AreteIllustratedEmptyState(R.drawable.ui_parche_wall, "Todavía no hay publicaciones",
                        "Comparte algo en este mural.")
                }
                items(publicaciones, key = { it.id }) { post ->
                    val destino = post.comunidadId
                    val esPropia = post.autorId == usuarioId
                    PublicacionMuralCard(
                        post = post,
                        esPropia = esPropia,
                        onEditar = if (esPropia && destino != null) {
                            { texto, foto -> repositorio.editar(destino, post.id, usuarioId, texto, foto) }
                        } else null,
                        onRetirar = if (esPropia && destino != null) {
                            { repositorio.retirar(destino, post.id, usuarioId) }
                        } else null,
                        onDescargarFoto = if (destino != null) {
                            { revision -> repositorio.descargarFoto(destino, post.id, revision) }
                        } else null,
                        onReportar = if (repositorioModeracion != null && post.autorId != usuarioId) {
                            { motivo, descripcion ->
                                scope.launch {
                                    val resultado = runCatching {
                                        repositorioModeracion.enviarReporte(
                                            reportadoId = post.autorId,
                                            tipo = TipoReporte.PUBLICACION,
                                            referenciaId = post.id,
                                            motivo = motivo,
                                            descripcion = descripcion
                                        ).getOrThrow()
                                    }
                                    val mensaje = resultado.fold(
                                        onSuccess = { "Reporte enviado." },
                                        onFailure = { it.message ?: "No se pudo enviar el reporte." }
                                    )
                                    android.widget.Toast.makeText(context, mensaje, android.widget.Toast.LENGTH_LONG).show()
                                }
                            }
                        } else null
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun MuralSelectorCard(
    icono: String,
    titulo: String,
    subtitulo: String,
    seleccionado: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (seleccionado) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth().pixelCorners(MaterialTheme.colorScheme.primary.copy(alpha = .25f)).border(
            1.dp,
            if (seleccionado) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.28f),
            RoundedCornerShape(20.dp)
        ).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(15.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) { Text(icono, fontSize = 23.sp) }
            Column(Modifier.weight(1f)) {
                Text(titulo, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                Spacer(Modifier.height(3.dp))
                Text(subtitulo, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp)
            }
            Text("›", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 27.sp)
        }
    }
}

@Composable
private fun PublicacionMuralCard(
    post: PublicacionMural,
    esPropia: Boolean = true,
    onEditar: (suspend (String, CambioFotoPublicacion) -> Unit)? = null,
    onRetirar: (suspend () -> Unit)? = null,
    onDescargarFoto: (suspend (Long) -> Boolean)? = null,
    onReportar: ((motivo: MotivoReporte, descripcion: String) -> Unit)? = null
) {
    var mostrarDialogoReportar by remember { mutableStateOf(false) }

    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(post.autorNombre.ifBlank { "Alguien de Aréte" }, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    post.creadaEn?.let { fecha ->
                        Text(formatearFechaHoraMural(fecha), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                    if (esPropia && (post.pendiente || post.replicada)) {
                        Text(
                            if (post.pendiente) "Pendiente de réplica" else "Réplica confirmada",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                }
                if (onEditar != null && onRetirar != null) {
                    EditarPublicacionComunitaria(post.contenido, post.imagenUrl != null, onEditar, onRetirar)
                }
                // Botón reportar solo en publicaciones ajenas
                if (!esPropia && onReportar != null) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .clickable { mostrarDialogoReportar = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("🚩", fontSize = 16.sp)
                    }
                }
            }
            if (post.contenido.isNotBlank()) Text(post.contenido, modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurface)
            post.imagenUrl?.let { AsyncImage(model = it, contentDescription = "Foto del mural", modifier = Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(14.dp))) }
            val revision = post.revisionFotoLanPendiente
            if (revision != null && onDescargarFoto != null) {
                key(revision) { DescargarFotoComunitaria { onDescargarFoto(revision) } }
            }
        }
    }

    if (mostrarDialogoReportar && onReportar != null) {
        DialogoReportar(
            titulo = "Reportar publicación",
            nombreObjetivo = post.autorNombre.ifBlank { "este usuario" },
            mostrarOpcionBloquear = false,
            onDismiss = { mostrarDialogoReportar = false },
            onConfirmar = { motivo, descripcion, _ ->
                mostrarDialogoReportar = false
                onReportar(motivo, descripcion)
            }
        )
    }
}
