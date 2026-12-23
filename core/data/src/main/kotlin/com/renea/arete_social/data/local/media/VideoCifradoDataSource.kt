package com.renea.arete_social.data.local.media

import android.media.MediaDataSource
import java.io.File
import java.io.RandomAccessFile

/**
 * [MediaDataSource] que descifra bloques de vídeo bajo demanda directamente desde el archivo
 * cifrado privado, sin escribir temporales en claro ni cargar el vídeo completo en memoria.
 */
class VideoCifradoDataSource(
    private val archivoCifrado: File,
    private val tamanoPlain: Long,
    private val chunkPlainBytes: Int,
    private val cek: ByteArray,
    private val aadBase: ByteArray
) : MediaDataSource() {

    private val sobrecarga = 28 // 12 IV + 16 GCM tag
    private val chunkCipherBytes = chunkPlainBytes + sobrecarga
    private val raf = RandomAccessFile(archivoCifrado, "r")
    private var indiceCacheado = -1
    private var tramoCacheado = ByteArray(0)

    override fun getSize(): Long = tamanoPlain

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= tamanoPlain) return -1
        if (size == 0) return 0

        val totalChunks = ((tamanoPlain + chunkPlainBytes - 1) / chunkPlainBytes).toInt()
        var leidos = 0
        var posActual = position

        while (leidos < size && posActual < tamanoPlain) {
            val idx = (posActual / chunkPlainBytes).toInt()
            if (idx >= totalChunks) break

            val tramo = obtenerTramo(idx, totalChunks)
            val offsetEnTramo = (posActual % chunkPlainBytes).toInt()
            if (offsetEnTramo >= tramo.size) break

            val copiar = minOf(size - leidos, tramo.size - offsetEnTramo)
            System.arraycopy(tramo, offsetEnTramo, buffer, offset + leidos, copiar)
            leidos += copiar
            posActual += copiar
        }
        return if (leidos == 0) -1 else leidos
    }

    private fun obtenerTramo(idx: Int, totalChunks: Int): ByteArray {
        if (idx == indiceCacheado) return tramoCacheado
        val plainEsperado = if (idx == totalChunks - 1) {
            (tamanoPlain - idx.toLong() * chunkPlainBytes).toInt()
        } else {
            chunkPlainBytes
        }
        val cipherLen = plainEsperado + sobrecarga
        val cipherPos = idx.toLong() * chunkCipherBytes
        val buf = ByteArray(cipherLen)
        raf.seek(cipherPos)
        raf.readFully(buf)

        val aadTramo = aadBase + "|$idx".toByteArray(Charsets.UTF_8)
        val plain = CifradorAdjuntoChat.descifrar(buf, cek, aadTramo)
        indiceCacheado = idx
        tramoCacheado = plain
        return plain
    }

    override fun close() {
        tramoCacheado = ByteArray(0)
        indiceCacheado = -1
        raf.close()
    }
}
