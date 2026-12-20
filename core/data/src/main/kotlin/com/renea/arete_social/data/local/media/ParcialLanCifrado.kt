package com.renea.arete_social.data.local.media

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.GeneralSecurityException

class ParcialLanCifrado(contexto: Context, private val bytesPorTramo: Int) {
    private val cifrado = CifradoFotosBitacora(contexto.applicationContext)
    val sobrecargaPorTramo: Int get() = CifradoFotosBitacora.SOBRECARGA

    fun posicion(indice: Int): Long = indice.toLong() * (bytesPorTramo + sobrecargaPorTramo)

    fun guardar(archivo: File, indice: Int, bytes: ByteArray) {
        require(bytes.size in 1..bytesPorTramo)
        val protegido = cifrado.sellar(alcance(archivo, indice), bytes)
        RandomAccessFile(archivo, "rw").use { salida ->
            val posicion = posicion(indice)
            if (salida.length() < posicion) throw IOException("Faltan tramos del parcial LAN.")
            salida.setLength(posicion)
            salida.seek(posicion)
            salida.write(protegido)
            salida.fd.sync()
        }
    }

    fun <T> leerCompleto(archivo: File, totalTramos: Int, tamano: Long, leer: (InputStream) -> T): T {
        DataInputStream(archivo.inputStream()).use { entrada ->
            var indice = 0
            val tramos = object : InputStream() {
                private var actual = ByteArrayInputStream(ByteArray(0))

                override fun read(): Int {
                    if (!prepararTramo()) return -1
                    return actual.read()
                }

                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (len == 0) return 0
                    if (!prepararTramo()) return -1
                    return actual.read(b, off, len)
                }

                private fun prepararTramo(): Boolean {
                    if (actual.available() > 0) return true
                    if (indice == totalTramos) return false
                    val bytes = minOf(bytesPorTramo.toLong(), tamano - indice.toLong() * bytesPorTramo).toInt()
                    val protegido = ByteArray(bytes + sobrecargaPorTramo)
                    entrada.readFully(protegido)
                    val tramo = try {
                        cifrado.leer(alcance(archivo, indice), protegido)
                    } catch (e: GeneralSecurityException) {
                        throw IOException("No se pudo autenticar el tramo LAN.", e)
                    }
                    indice++
                    actual = ByteArrayInputStream(tramo)
                    return true
                }
            }
            return leer(tramos)
        }
    }

    private fun alcance(archivo: File, indice: Int): String = "lan/${archivo.parentFile?.name}/${archivo.name}/$indice"
}
