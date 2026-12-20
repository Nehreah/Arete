package com.renea.arete_social.gui.auth.perfil

import android.net.Uri
import coil.ImageLoader
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.intercept.Interceptor
import coil.request.CachePolicy
import coil.request.ImageResult
import coil.request.Options
import okio.Buffer
import java.io.File
import java.io.IOException

internal class CargadorFotosBitacora(
    private val esGestionada: (File) -> Boolean,
    private val leer: (File) -> ByteArray?
) : Fetcher.Factory<File>, Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val solicitud = chain.request
        val archivo = when (val dato = solicitud.data) {
            is File -> dato
            is String -> File(dato.removePrefix("file://")).takeIf(File::isAbsolute)
            is Uri -> if (dato.scheme == "file") dato.path?.let(::File) else null
            else -> null
        }
        if (archivo == null || !esGestionada(archivo)) return chain.proceed(solicitud)
        // Cada lectura debe volver a comprobar la cuenta, incluso después de un cambio de sesión.
        return chain.proceed(
            solicitud.newBuilder()
                .memoryCachePolicy(CachePolicy.DISABLED)
                .diskCachePolicy(CachePolicy.DISABLED)
                .build()
        )
    }

    override fun create(data: File, options: Options, imageLoader: ImageLoader): Fetcher? {
        if (!esGestionada(data)) return null
        return Fetcher {
            val bytes = leer(data) ?: throw IOException("No se pudo abrir la foto de Bitácora.")
            SourceResult(ImageSource(Buffer().write(bytes), options.context), null, DataSource.MEMORY)
        }
    }
}
