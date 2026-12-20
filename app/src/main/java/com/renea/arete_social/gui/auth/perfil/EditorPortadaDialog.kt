package com.renea.arete_social.gui.auth.perfil

import android.net.Uri
import androidx.compose.runtime.Composable

// Proporción aproximada de la portada en CabeceraSocialPerfil (ancho completo × 248 dp).
private const val ASPECTO_PORTADA = 16f / 10f

/**
 * Diálogo interactivo WYSIWYG para encuadrar, hacer zoom, girar y centrar
 * la imagen de portada del perfil antes de guardarla y subirla.
 */
@Composable
fun EditorPortadaDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onPortadaLista: (bytes: ByteArray, extension: String) -> Unit
) {
    EditorImagenPerfilDialog(
        uri = uri,
        titulo = "Foto de portada",
        subtitulo = "Arrastra para encuadrar · Pellizca o usa el control para zoom",
        textoConfirmar = "Guardar portada",
        aspecto = ASPECTO_PORTADA,
        formaGuia = FormaGuiaRecorte.RECTANGULAR_PORTADA,
        anchoSalidaMaxPx = 1200,
        calidadJpeg = 88,
        onDismiss = onDismiss,
        onImagenLista = onPortadaLista
    )
}
