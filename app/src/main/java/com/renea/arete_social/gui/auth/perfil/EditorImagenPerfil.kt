package com.renea.arete_social.gui.auth.perfil

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal data class RegionRecortePx(
    val x: Int,
    val y: Int,
    val ancho: Int,
    val alto: Int
)

/**
 * Cálculos geométricos puros 1:1 (WYSIWYG) entre la vista previa con `ContentScale.Crop`
 * y el recorte final del bitmap. Sin dependencias de Android para poder probarlos en JVM.
 */
internal object CalculadoraRecorteImagen {

    fun escalaBase(
        anchoImagen: Int,
        altoImagen: Int,
        anchoVisor: Int,
        altoVisor: Int
    ): Float {
        if (anchoImagen <= 0 || altoImagen <= 0 || anchoVisor <= 0 || altoVisor <= 0) return 1f
        return max(anchoVisor.toFloat() / anchoImagen, altoVisor.toFloat() / altoImagen)
    }

    fun limitarDesplazamiento(
        anchoImagen: Int,
        altoImagen: Int,
        anchoVisor: Int,
        altoVisor: Int,
        escala: Float,
        dx: Float,
        dy: Float
    ): Pair<Float, Float> {
        if (anchoImagen <= 0 || altoImagen <= 0 || anchoVisor <= 0 || altoVisor <= 0) return 0f to 0f
        val real = escalaBase(anchoImagen, altoImagen, anchoVisor, altoVisor) * escala
        val maxX = max(0f, (anchoImagen * real - anchoVisor) / 2f)
        val maxY = max(0f, (altoImagen * real - altoVisor) / 2f)
        return dx.coerceIn(-maxX, maxX) to dy.coerceIn(-maxY, maxY)
    }

    /**
     * Aplica zoom alrededor del punto [centroX]/[centroY] del visor y traslada por [panX]/[panY],
     * devolviendo `(nuevaEscala, nuevoDx, nuevoDy)` ya acotados al área válida de la imagen.
     */
    fun transformarConCentro(
        anchoImagen: Int,
        altoImagen: Int,
        anchoVisor: Int,
        altoVisor: Int,
        escalaActual: Float,
        dxActual: Float,
        dyActual: Float,
        zoomDelta: Float,
        panX: Float,
        panY: Float,
        centroX: Float,
        centroY: Float,
        escalaMin: Float = 1f,
        escalaMax: Float = 5f
    ): Triple<Float, Float, Float> {
        val nuevaEscala = (escalaActual * zoomDelta).coerceIn(escalaMin, escalaMax)
        val factor = if (escalaActual > 0f) nuevaEscala / escalaActual else 1f
        val relX = centroX - anchoVisor / 2f
        val relY = centroY - altoVisor / 2f
        val brutoX = (dxActual - relX) * factor + relX + panX
        val brutoY = (dyActual - relY) * factor + relY + panY
        val (limX, limY) = limitarDesplazamiento(anchoImagen, altoImagen, anchoVisor, altoVisor, nuevaEscala, brutoX, brutoY)
        return Triple(nuevaEscala, limX, limY)
    }

    fun calcularRegionRecorte(
        anchoImagen: Int,
        altoImagen: Int,
        anchoVisor: Int,
        altoVisor: Int,
        escala: Float,
        dx: Float,
        dy: Float
    ): RegionRecortePx {
        val real = escalaBase(anchoImagen, altoImagen, anchoVisor, altoVisor) * escala
        val anchoVisible = min(anchoVisor / real, anchoImagen.toFloat())
        val altoVisible = min(altoVisor / real, altoImagen.toFloat())
        val centroX = anchoImagen / 2f - dx / real
        val centroY = altoImagen / 2f - dy / real

        val x = (centroX - anchoVisible / 2f)
            .coerceIn(0f, max(0f, anchoImagen - anchoVisible))
            .roundToInt()
        val y = (centroY - altoVisible / 2f)
            .coerceIn(0f, max(0f, altoImagen - altoVisible))
            .roundToInt()
        val w = anchoVisible.roundToInt().coerceIn(1, anchoImagen - x)
        val h = altoVisible.roundToInt().coerceIn(1, altoImagen - y)
        return RegionRecortePx(x = x, y = y, ancho = w, alto = h)
    }
}

internal enum class FormaGuiaRecorte {
    CIRCULAR,
    RECTANGULAR_PORTADA
}

private const val LADO_MAX_ENTRADA_PX = 2400
private const val ZOOM_MAXIMO_EDITOR = 5f

/**
 * Editor unificado WYSIWYG para ajustar, arrastrar, hacer zoom y rotar imágenes de avatar o portada.
 * Garantiza correspondencia exacta entre lo que se ve en el recuadro y el archivo JPEG generado.
 */
@Composable
internal fun EditorImagenPerfilDialog(
    uri: Uri,
    titulo: String,
    subtitulo: String,
    textoConfirmar: String,
    aspecto: Float,
    formaGuia: FormaGuiaRecorte,
    anchoSalidaMaxPx: Int,
    calidadJpeg: Int,
    onDismiss: () -> Unit,
    onImagenLista: (bytes: ByteArray, extension: String) -> Unit
) {
    val contexto = LocalContext.current
    val scope = rememberCoroutineScope()

    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var falloCarga by remember(uri) { mutableStateOf(false) }
    var escala by remember(uri) { mutableFloatStateOf(1f) }
    var desplazamiento by remember(uri) { mutableStateOf(Offset.Zero) }
    var visor by remember { mutableStateOf(IntSize.Zero) }
    var procesando by remember { mutableStateOf(false) }

    LaunchedEffect(uri) {
        val cargado = withContext(Dispatchers.IO) {
            runCatching { cargarBitmapAcotado(contexto, uri) }.getOrNull()
        }
        if (cargado != null) {
            bitmap = cargado
            falloCarga = false
        } else {
            falloCarga = true
        }
    }

    fun limitar(deseado: Offset, zoom: Float, bmpActual: Bitmap? = bitmap): Offset {
        val bmp = bmpActual ?: return Offset.Zero
        if (visor.width <= 0 || visor.height <= 0) return Offset.Zero
        val (lx, ly) = CalculadoraRecorteImagen.limitarDesplazamiento(
            anchoImagen = bmp.width,
            altoImagen = bmp.height,
            anchoVisor = visor.width,
            altoVisor = visor.height,
            escala = zoom,
            dx = deseado.x,
            dy = deseado.y
        )
        return Offset(lx, ly)
    }

    // Referencias actualizadas para gestos sin reiniciar el pointerInput en cada recomposición.
    val bitmapState by rememberUpdatedState(bitmap)
    val escalaState by rememberUpdatedState(escala)
    val despState by rememberUpdatedState(desplazamiento)
    val visorState by rememberUpdatedState(visor)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // ── Cabecera limpia ─────────────────────────────────────────
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = titulo,
                            color = MaterialTheme.colorScheme.onBackground,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = subtitulo,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                            .clickable(enabled = !procesando, onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        IconoCerrarVectorial(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                // ── Visor interactivo WYSIWYG ───────────────────────────────
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    val anchoMaximo = if (formaGuia == FormaGuiaRecorte.CIRCULAR) 336.dp else 440.dp
                    val formaVisor = RoundedCornerShape(24.dp)
                    val colorBorde = MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)
                    val colorPrimario = MaterialTheme.colorScheme.primary

                    Box(
                        modifier = Modifier
                            .widthIn(max = anchoMaximo)
                            .fillMaxWidth()
                            .aspectRatio(aspecto)
                            .clip(formaVisor)
                            .background(Color(0xFF111114))
                            .border(1.dp, colorBorde, formaVisor)
                            .onSizeChanged { nuevoVisor ->
                                visor = nuevoVisor
                                desplazamiento = limitar(desplazamiento, escala)
                            }
                            .pointerInput(uri) {
                                detectTransformGestures { centroid, pan, zoom, _ ->
                                    val bmp = bitmapState ?: return@detectTransformGestures
                                    val v = visorState
                                    if (v.width <= 0 || v.height <= 0) return@detectTransformGestures
                                    val (nuevaEscala, nx, ny) = CalculadoraRecorteImagen.transformarConCentro(
                                        anchoImagen = bmp.width,
                                        altoImagen = bmp.height,
                                        anchoVisor = v.width,
                                        altoVisor = v.height,
                                        escalaActual = escalaState,
                                        dxActual = despState.x,
                                        dyActual = despState.y,
                                        zoomDelta = zoom,
                                        panX = pan.x,
                                        panY = pan.y,
                                        centroX = centroid.x,
                                        centroY = centroid.y,
                                        escalaMin = 1f,
                                        escalaMax = ZOOM_MAXIMO_EDITOR
                                    )
                                    escala = nuevaEscala
                                    desplazamiento = Offset(nx, ny)
                                }
                            }
                            .pointerInput(uri) {
                                detectTapGestures(
                                    onDoubleTap = { tap ->
                                        val bmp = bitmapState ?: return@detectTapGestures
                                        val v = visorState
                                        if (v.width <= 0 || v.height <= 0) return@detectTapGestures
                                        if (escalaState > 1.25f) {
                                            escala = 1f
                                            desplazamiento = Offset.Zero
                                        } else {
                                            val zoomObj = 2f / escalaState.coerceAtLeast(0.5f)
                                            val (ne, nx, ny) = CalculadoraRecorteImagen.transformarConCentro(
                                                anchoImagen = bmp.width,
                                                altoImagen = bmp.height,
                                                anchoVisor = v.width,
                                                altoVisor = v.height,
                                                escalaActual = escalaState,
                                                dxActual = despState.x,
                                                dyActual = despState.y,
                                                zoomDelta = zoomObj,
                                                panX = 0f,
                                                panY = 0f,
                                                centroX = tap.x,
                                                centroY = tap.y,
                                                escalaMin = 1f,
                                                escalaMax = ZOOM_MAXIMO_EDITOR
                                            )
                                            escala = ne
                                            desplazamiento = Offset(nx, ny)
                                        }
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val bmpActual = bitmap
                        when {
                            bmpActual != null -> {
                                val imgBitmap = remember(bmpActual) { bmpActual.asImageBitmap() }
                                // Se dibuja directo en Canvas (sin Image/clipToBounds) para conservar
                                // accesible el 100 % de la foto original al arrastrar cualquier fragmento.
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val base = CalculadoraRecorteImagen.escalaBase(
                                        anchoImagen = bmpActual.width,
                                        altoImagen = bmpActual.height,
                                        anchoVisor = size.width.roundToInt(),
                                        altoVisor = size.height.roundToInt()
                                    )
                                    val real = base * escala
                                    val dstW = (bmpActual.width * real).roundToInt().coerceAtLeast(1)
                                    val dstH = (bmpActual.height * real).roundToInt().coerceAtLeast(1)
                                    val left = ((size.width - dstW) / 2f + desplazamiento.x).roundToInt()
                                    val top = ((size.height - dstH) / 2f + desplazamiento.y).roundToInt()
                                    drawImage(
                                        image = imgBitmap,
                                        dstOffset = IntOffset(left, top),
                                        dstSize = IntSize(dstW, dstH),
                                        filterQuality = FilterQuality.Medium
                                    )
                                }
                            }
                            falloCarga -> {
                                Text(
                                    text = "No se pudo abrir esta imagen.\nPrueba seleccionando otro archivo.",
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                            else -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(28.dp),
                                        color = colorPrimario,
                                        strokeWidth = 2.5.dp
                                    )
                                    Text(
                                        text = "Cargando imagen…",
                                        color = Color.White.copy(alpha = 0.75f),
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }

                        // Guías de encuadre según forma (Avatar circular 100% inscrito o Portada 16:10)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            when (formaGuia) {
                                FormaGuiaRecorte.CIRCULAR -> {
                                    val radio = size.minDimension / 2f
                                    val centro = Offset(size.width / 2f, size.height / 2f)
                                    val circulo = Path().apply {
                                        addOval(Rect(centro.x - radio, centro.y - radio, centro.x + radio, centro.y + radio))
                                    }
                                    clipPath(circulo, clipOp = ClipOp.Difference) {
                                        drawRect(color = Color.Black.copy(alpha = 0.62f))
                                    }
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.88f),
                                        radius = radio - 1.dp.toPx(),
                                        center = centro,
                                        style = Stroke(width = 1.6.dp.toPx())
                                    )
                                    val guia = Color.White.copy(alpha = 0.22f)
                                    val d = size.width / 3f
                                    drawLine(guia, Offset(d, 0f), Offset(d, size.height), strokeWidth = 0.8.dp.toPx())
                                    drawLine(guia, Offset(d * 2f, 0f), Offset(d * 2f, size.height), strokeWidth = 0.8.dp.toPx())
                                    drawLine(guia, Offset(0f, d), Offset(size.width, d), strokeWidth = 0.8.dp.toPx())
                                    drawLine(guia, Offset(0f, d * 2f), Offset(size.width, d * 2f), strokeWidth = 0.8.dp.toPx())
                                }

                                FormaGuiaRecorte.RECTANGULAR_PORTADA -> {
                                    val guia = Color.White.copy(alpha = 0.24f)
                                    for (i in 1..2) {
                                        val x = size.width * i / 3f
                                        val y = size.height * i / 3f
                                        drawLine(guia, Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.8.dp.toPx())
                                        drawLine(guia, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.8.dp.toPx())
                                    }
                                    // Marca sutil del borde donde descansan las pestañas flotantes del perfil (~12 % inferior)
                                    val yZonaPestanas = size.height * 0.88f
                                    drawRect(
                                        color = Color.Black.copy(alpha = 0.24f),
                                        topLeft = Offset(0f, yZonaPestanas),
                                        size = androidx.compose.ui.geometry.Size(size.width, size.height - yZonaPestanas)
                                    )
                                    drawLine(
                                        color = Color.White.copy(alpha = 0.50f),
                                        start = Offset(0f, yZonaPestanas),
                                        end = Offset(size.width, yZonaPestanas),
                                        strokeWidth = 1.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = if (formaGuia == FormaGuiaRecorte.CIRCULAR) {
                            "Lo que ves dentro del círculo será tu foto de perfil · Doble toque para acercar"
                        } else {
                            "La franja inferior punteada queda detrás de las pestañas · Doble toque para acercar"
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center
                    )
                }

                // ── Controles intuitivos de zoom, rotación y restablecimiento ──
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Zoom",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Slider(
                                value = escala,
                                onValueChange = { nuevo ->
                                    escala = nuevo
                                    desplazamiento = limitar(desplazamiento, nuevo)
                                },
                                valueRange = 1f..ZOOM_MAXIMO_EDITOR,
                                enabled = bitmap != null && !procesando,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = "${(escala * 100).roundToInt()}%",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(enabled = bitmap != null && !procesando) {
                                        bitmap?.let { orig ->
                                            bitmap = girarBitmap90(orig)
                                            escala = 1f
                                            desplazamiento = Offset.Zero
                                        }
                                    },
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconoGirarVectorial(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(
                                        text = "Girar 90°",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(enabled = bitmap != null && !procesando) {
                                        escala = 1f
                                        desplazamiento = Offset.Zero
                                    },
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    IconoCentrarVectorial(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(
                                        text = "Centrar",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // ── Acciones finales ────────────────────────────────────────
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !procesando,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Cancelar", fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            val origen = bitmap ?: return@Button
                            val tamanoVisor = visor
                            if (tamanoVisor.width <= 0 || tamanoVisor.height <= 0) return@Button
                            val zoom = escala
                            val pan = desplazamiento
                            procesando = true
                            scope.launch(Dispatchers.IO) {
                                val bytes = runCatching {
                                    generarImagenRecortada(
                                        origen = origen,
                                        visor = tamanoVisor,
                                        escala = zoom,
                                        desplazamiento = pan,
                                        anchoSalidaMaxPx = anchoSalidaMaxPx,
                                        calidadJpeg = calidadJpeg
                                    )
                                }.getOrNull()
                                withContext(Dispatchers.Main) {
                                    procesando = false
                                    if (bytes != null) {
                                        onImagenLista(bytes, "jpg")
                                    } else {
                                        falloCarga = true
                                    }
                                }
                            }
                        },
                        enabled = !procesando && bitmap != null && visor.width > 0,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .weight(1.35f)
                            .height(48.dp)
                    ) {
                        Text(
                            text = if (procesando) "Guardando…" else textoConfirmar,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IconoGirarVectorial(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val trazo = 1.6.dp.toPx()
        val pad = 2.dp.toPx()
        drawArc(
            color = color,
            startAngle = -60f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(pad, pad),
            size = androidx.compose.ui.geometry.Size(size.width - pad * 2f, size.height - pad * 2f),
            style = Stroke(width = trazo, cap = StrokeCap.Round)
        )
        val p = Path().apply {
            moveTo(size.width * 0.72f, pad)
            lineTo(size.width * 0.88f, size.height * 0.28f)
            lineTo(size.width * 0.58f, size.height * 0.28f)
        }
        drawPath(p, color = color, style = Stroke(width = trazo, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun IconoCentrarVectorial(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val trazo = 1.55.dp.toPx()
        val r = size.minDimension * 0.34f
        drawCircle(color = color, radius = r, center = Offset(cx, cy), style = Stroke(trazo))
        drawCircle(color = color, radius = 1.5.dp.toPx(), center = Offset(cx, cy))
        val tick = 2.5.dp.toPx()
        drawLine(color, Offset(cx, 0f), Offset(cx, tick), trazo, StrokeCap.Round)
        drawLine(color, Offset(cx, size.height - tick), Offset(cx, size.height), trazo, StrokeCap.Round)
        drawLine(color, Offset(0f, cy), Offset(tick, cy), trazo, StrokeCap.Round)
        drawLine(color, Offset(size.width - tick, cy), Offset(size.width, cy), trazo, StrokeCap.Round)
    }
}

/**
 * Carga la imagen limitando su resolución máxima para evitar errores de memoria y respetando la orientación EXIF.
 */
private fun cargarBitmapAcotado(contexto: Context, uri: Uri): Bitmap? {
    if (Build.VERSION.SDK_INT >= 28) {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(contexto.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val mayor = max(info.size.width, info.size.height)
            if (mayor > LADO_MAX_ENTRADA_PX) {
                val factor = LADO_MAX_ENTRADA_PX.toFloat() / mayor
                decoder.setTargetSize(
                    (info.size.width * factor).roundToInt().coerceAtLeast(1),
                    (info.size.height * factor).roundToInt().coerceAtLeast(1)
                )
            }
        }
    }
    val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contexto.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, limites) }
    var muestreo = 1
    while (max(limites.outWidth, limites.outHeight) / muestreo > LADO_MAX_ENTRADA_PX) muestreo *= 2
    val opciones = BitmapFactory.Options().apply { inSampleSize = muestreo }
    return contexto.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opciones) }
}

private fun girarBitmap90(origen: Bitmap): Bitmap {
    val matriz = Matrix().apply { postRotate(90f) }
    return Bitmap.createBitmap(origen, 0, 0, origen.width, origen.height, matriz, true)
}

private fun generarImagenRecortada(
    origen: Bitmap,
    visor: IntSize,
    escala: Float,
    desplazamiento: Offset,
    anchoSalidaMaxPx: Int,
    calidadJpeg: Int
): ByteArray {
    val region = CalculadoraRecorteImagen.calcularRegionRecorte(
        anchoImagen = origen.width,
        altoImagen = origen.height,
        anchoVisor = visor.width,
        altoVisor = visor.height,
        escala = escala,
        dx = desplazamiento.x,
        dy = desplazamiento.y
    )
    val recorte = Bitmap.createBitmap(origen, region.x, region.y, region.ancho, region.alto)
    val anchoFinal = min(anchoSalidaMaxPx, recorte.width).coerceAtLeast(1)
    val altoFinal = (anchoFinal * visor.height.toFloat() / visor.width).roundToInt().coerceAtLeast(1)
    val finalBitmap = if (recorte.width != anchoFinal || recorte.height != altoFinal) {
        Bitmap.createScaledBitmap(recorte, anchoFinal, altoFinal, true)
    } else {
        recorte
    }
    if (finalBitmap !== recorte && recorte !== origen) {
        recorte.recycle()
    }
    return ByteArrayOutputStream().use { salida ->
        finalBitmap.compress(Bitmap.CompressFormat.JPEG, calidadJpeg, salida)
        if (finalBitmap !== origen) {
            finalBitmap.recycle()
        }
        salida.toByteArray()
    }
}
