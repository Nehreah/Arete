package com.renea.arete_social.gui.comunidad

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.renea.arete_social.domain.model.ArchivoComunidad
import java.io.File

class ArchivosComunidadFileProvider : FileProvider()

private val ID_ARCHIVO = Regex("[a-zA-Z0-9_-]{1,64}")

internal fun archivoComunitarioLocal(context: Context, comunidadId: String, archivo: ArchivoComunidad): File? {
    if (!ID_ARCHIVO.matches(comunidadId) || !ID_ARCHIVO.matches(archivo.id) ||
        archivo.comunidadId != comunidadId || archivo.url.isBlank()
    ) return null
    return runCatching {
        val base = context.filesDir.canonicalFile
        val directorio = File(base, "media/comunidades/$comunidadId")
        val local = File(archivo.url)
        if (!local.isAbsolute || directorio.canonicalFile != directorio) return@runCatching null
        val canonico = local.canonicalFile
        canonico.takeIf {
            it.parentFile == directorio && it.isFile &&
                (it.name == "${archivo.id}.dat" || it.name == archivo.nombreReplicaLan())
        }
    }.getOrNull()
}

internal fun intentAbrirArchivoComunitario(
    context: Context,
    comunidadId: String,
    archivo: ArchivoComunidad
): Intent? {
    val local = archivoComunitarioLocal(context, comunidadId, archivo) ?: return null
    val nombre = archivo.nombre.substringAfterLast('/').substringAfterLast('\\')
        .filterNot(Char::isISOControl).trim().take(240).takeUnless { it.isBlank() || it == "." || it == ".." }
        ?: local.name
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.comunidad.archivos", local, nombre)
    return Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, archivo.tipoMime.ifBlank { "application/octet-stream" })
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
