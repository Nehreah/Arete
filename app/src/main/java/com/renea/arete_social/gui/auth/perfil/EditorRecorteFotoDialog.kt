package com.renea.arete_social.gui.auth.perfil

import android.net.Uri
import androidx.compose.runtime.Composable

/**
 * Diálogo interactivo WYSIWYG para recortar, escalar, rotar y centrar
 * la foto de perfil antes de guardarla y subirla.
 */
@Composable
fun EditorRecorteFotoDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onFotoRecortada: (bytes: ByteArray, extension: String) -> Unit
) {
    EditorImagenPerfilDialog(
        uri = uri,
        titulo = "Foto de perfil",
        subtitulo = "Arrastra para centrar · Pellizca o usa el control para zoom",
        textoConfirmar = "Guardar foto",
        aspecto = 1f,
        formaGuia = FormaGuiaRecorte.CIRCULAR,
        anchoSalidaMaxPx = 512,
        calidadJpeg = 90,
        onDismiss = onDismiss,
        onImagenLista = onFotoRecortada
    )
}
