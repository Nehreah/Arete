package com.renea.arete_social.data.mesh.sync

import com.renea.arete_social.domain.model.FotoPublicacionLan

import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import java.util.Base64

internal object MiniaturaPublicacionMuro {
    const val MAX_BYTES_FOTO = FotoPublicacionLan.MAX_BYTES
    const val MAX_BYTES_JPEG = 6_000
    const val PREFIJO = "data:image/jpeg;base64,"
    private val MAX_CARACTERES = PREFIJO.length + MAX_BYTES_JPEG / 3 * 4

    fun generar(foto: ByteArray, presupuestoBytes: Int): String? =
        generarJpeg(foto, presupuestoBytes)?.let { PREFIJO + Base64.getEncoder().encodeToString(it) }

    fun generarJpeg(foto: ByteArray, presupuestoBytes: Int): ByteArray? {
        val limite = minOf(presupuestoBytes, MAX_BYTES_JPEG)
        if (limite <= 0 || foto.size !in 1..MAX_BYTES_FOTO || !AlmacenMediaPerfil.esImagenValida(foto)) return null

        // Priorizar resolución y bajar la calidad antes de reducir el tamaño de la imagen.
        for (lado in listOf(160, 120, 88, 64, 48)) {
            for (calidad in listOf(72, 56, 40)) {
                val jpeg = AlmacenMediaPerfil.generarMiniaturaBytes(foto, lado, lado, calidad)
                if (jpeg === foto || jpeg.size !in 3..limite || !esJpeg(jpeg)) continue
                return jpeg
            }
        }
        return null
    }

    fun decodificar(uri: String): ByteArray? {
        if (!uri.startsWith(PREFIJO) || uri.length > MAX_CARACTERES) return null
        return runCatching { Base64.getDecoder().decode(uri.removePrefix(PREFIJO)) }
            .getOrNull()
            ?.takeIf { it.size in 3..MAX_BYTES_JPEG && esJpeg(it) && AlmacenMediaPerfil.esImagenValida(it) }
    }

    private fun esJpeg(bytes: ByteArray) = bytes[0] == 0xff.toByte() &&
        bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte()
}
