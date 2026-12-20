package com.renea.arete_social.data.network.wifi

import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import androidx.core.content.FileProvider
import com.renea.arete_social.data.local.media.AlmacenArchivosComunidad
import com.renea.arete_social.domain.model.ArchivoComunidad
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer

class ArchivosComunidadFileProvider : FileProvider() {
    private val almacen by lazy { AlmacenArchivosComunidad(requireNotNull(context)) }
    private val lector by lazy {
        val hilo = HandlerThread("LecturaArchivoComunidad").apply { start() }
        Handler(hilo.looper)
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("El archivo compartido es de solo lectura.")
        val archivo = archivoCifrado(uri) ?: return super.openFile(uri, mode)
            ?: throw FileNotFoundException("Archivo comunitario no disponible.")
        val canal = abrirCifrado(archivo)
        try {
            val tamano = canal.size()
            val gestor = requireNotNull(context).getSystemService(StorageManager::class.java)
            return gestor.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, object : ProxyFileDescriptorCallback() {
                override fun onGetSize(): Long = tamano

                override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                    try {
                        canal.position(offset)
                        val buffer = ByteBuffer.wrap(data, 0, size)
                        while (buffer.hasRemaining() && canal.read(buffer) > 0) {
                            // Llenar el búfer hasta que termine el archivo.
                        }
                        return buffer.position()
                    } catch (e: IOException) {
                        throw ErrnoException("leer archivo comunitario", OsConstants.EIO, e)
                    }
                }

                override fun onRelease() {
                    canal.close()
                }
            }, lector)
        } catch (e: Exception) {
            canal.close()
            throw FileNotFoundException("No se pudo abrir el archivo comunitario.").apply { initCause(e) }
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val original = super.query(uri, projection, selection, selectionArgs, sortOrder)
        val archivo = archivoCifrado(uri) ?: return original
        return original.use { cursor ->
            val columnas = cursor.columnNames
            MatrixCursor(columnas).apply {
                if (cursor.moveToFirst()) {
                    addRow(columnas.mapIndexed { indice, columna ->
                        if (columna == OpenableColumns.SIZE) abrirCifrado(archivo).use { it.size() }
                        else cursor.getString(indice)
                    })
                }
            }
        }
    }

    private fun abrirCifrado(archivo: File) = try {
        almacen.abrir(archivo)
    } catch (e: Exception) {
        throw FileNotFoundException("No se pudo leer el archivo comunitario cifrado.").apply { initCause(e) }
    }

    private fun archivoCifrado(uri: Uri): File? {
        val partes = uri.pathSegments
        if (partes.lastOrNull()?.endsWith(ArchivoComunidad.SUFIJO_CIFRADO_LOCAL) != true) return null
        if (partes.size != 3 || partes[0] != "archivos_comunidad" ||
            !ID_COMUNIDAD.matches(partes[1]) || !NOMBRE_CIFRADO.matches(partes[2])
        ) throw FileNotFoundException("Ruta de archivo comunitario inválida.")
        val base = File(requireNotNull(context).filesDir.canonicalFile, "media/comunidades")
        val archivo = File(File(base, partes[1]), partes[2])
        if (archivo.canonicalFile != archivo || !archivo.isFile) throw FileNotFoundException("Archivo comunitario no disponible.")
        return archivo
    }

    companion object {
        private val ID_COMUNIDAD = Regex("[a-zA-Z0-9_-]{1,64}")
        private val NOMBRE_CIFRADO = Regex("[a-zA-Z0-9_-]{1,64}(?:\\.[0-9a-f]{64}\\.replica)?\\.dat\\.cif")
    }
}
