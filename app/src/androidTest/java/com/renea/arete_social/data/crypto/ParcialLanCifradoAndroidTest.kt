package com.renea.arete_social.data.crypto

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.renea.arete_social.data.local.media.ParcialLanCifrado
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class ParcialLanCifradoAndroidTest {
    @Test
    fun reanudaUnParcialCifradoYRechazaUnTramoAlterado() {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val directorio = Files.createTempDirectory(contexto.cacheDir.toPath(), "parcial-lan-").toFile()
        val archivo = File(directorio, "prueba.part.cif")
        val tramo = ByteArray(8_000) { (it % 239).toByte() }
        val ultimo = ByteArray(53) { it.toByte() }
        try {
            val parcial = ParcialLanCifrado(contexto, tramo.size)
            parcial.guardar(archivo, 0, tramo)
            assertEquals(parcial.posicion(1), archivo.length())
            assertFalse(tramo.contentEquals(archivo.readBytes().copyOf(tramo.size)))

            val reabierto = ParcialLanCifrado(contexto, tramo.size)
            reabierto.guardar(archivo, 1, ByteArray(8_000))
            // Simula el tramo escrito pero aún no confirmado al interrumpirse la descarga.
            reabierto.guardar(archivo, 1, ultimo)
            val tamano = (tramo.size + ultimo.size).toLong()
            assertEquals(tamano + 2 * reabierto.sobrecargaPorTramo, archivo.length())
            assertArrayEquals(tramo + ultimo, reabierto.leerCompleto(archivo, 2, tamano, InputStream::readBytes))

            RandomAccessFile(archivo, "rw").use {
                it.seek(archivo.length() - 1)
                val ultimoByte = it.read()
                it.seek(archivo.length() - 1)
                it.write(ultimoByte xor 1)
            }
            assertThrows(IOException::class.java) {
                reabierto.leerCompleto(archivo, 2, tamano, InputStream::readBytes)
            }
        } finally {
            directorio.deleteRecursively()
        }
    }
}
