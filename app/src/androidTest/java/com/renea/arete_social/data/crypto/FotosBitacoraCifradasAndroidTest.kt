package com.renea.arete_social.data.crypto

import android.graphics.Bitmap
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil.Coil
import coil.ImageLoader
import coil.fetch.Fetcher
import coil.intercept.Interceptor
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.gui.media.CargadorFotosProtegidas
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class FotosBitacoraCifradasAndroidTest {
    @Test
    fun migraLaFotoSinCambiarSuRutaYLaLeeDesdeLaAppYElTransporte() = runBlocking<Unit> {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val almacen = AlmacenMediaPerfil
        val carpeta = Files.createTempDirectory(contexto.cacheDir.toPath(), "fotos-bitacora-").toFile()
        val cuenta = "cuenta-prueba"
        val bytes = foto()
        val url = "data:image/png;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        try {
            almacen.inicializarConDirectorio(carpeta)
            val ruta = checkNotNull(almacen.guardarFotoBitacora(cuenta, url))
            val archivo = File(ruta)
            assertArrayEquals(bytes, archivo.readBytes())

            almacen.inicializarConDirectorio(carpeta, contexto)
            assertEquals(ruta, almacen.guardarFotoBitacora(cuenta, ruta))
            assertFalse(bytes.contentEquals(archivo.readBytes()))
            val hash = almacen.calcularHashSha256(bytes)
            assertArrayEquals(bytes, almacen.leerFotoBitacoraLan(cuenta, hash))
            assertNull(almacen.leerFotoBitacoraLan("otra-cuenta", hash))

            val miniatura = checkNotNull(almacen.obtenerOGenerarHashMiniatura(ruta, esAvatar = true))
            val archivoMiniatura = checkNotNull(almacen.obtenerMediaPropiaSeguraBle(miniatura))
            assertFalse(almacen.esImagenValida(archivoMiniatura.readBytes()))
            assertEquals(miniatura, almacen.calcularHashSha256(checkNotNull(almacen.leerImagenLocal(archivoMiniatura.path, 50 * 1024))))
            val resultado = Coil.imageLoader(contexto).execute(ImageRequest.Builder(contexto).data(ruta).build())
            assertTrue(resultado is SuccessResult)
            assertEquals(20, (resultado as SuccessResult).drawable.intrinsicWidth)

            val alterado = archivo.readBytes()
            alterado[alterado.lastIndex] = (alterado.last().toInt() xor 1).toByte()
            archivo.writeBytes(alterado)
            assertNull(almacen.leerFotoBitacoraLan(cuenta, hash))
        } finally {
            almacen.inicializarConDirectorio(File(contexto.filesDir, "media/perfil"), contexto)
            carpeta.deleteRecursively()
        }
    }

    @Test
    fun cifraFotosRecibidasYNoLasMuestraFueraDeSuCuenta() = runBlocking<Unit> {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val almacen = AlmacenMediaPerfil
        val carpeta = Files.createTempDirectory(contexto.cacheDir.toPath(), "recibidas-bitacora-").toFile()
        val bytes = foto()
        val hash = almacen.calcularHashSha256(bytes)
        var cuenta = "a"
        val cargador = CargadorFotosProtegidas(almacen::esArchivoFotoProtegida) { archivo ->
            almacen.leerFotoProtegidaParaMostrar(archivo, cuenta)
        }
        val loader = ImageLoader.Builder(contexto).components {
            add(cargador as Fetcher.Factory<File>)
            add(cargador as Interceptor)
        }.build()
        try {
            almacen.inicializarConDirectorio(carpeta)
            val archivoA = checkNotNull(almacen.guardarFotoBitacoraRecibida("a", hash, bytes))
            assertArrayEquals(bytes, archivoA.readBytes())

            almacen.inicializarConDirectorio(carpeta, contexto)
            val solicitudA = ImageRequest.Builder(contexto).data(archivoA.absolutePath).build()
            assertTrue(loader.execute(solicitudA) is SuccessResult)
            assertFalse(bytes.contentEquals(archivoA.readBytes()))
            assertNull(almacen.obtenerMediaPropiaSeguraBle(hash))

            cuenta = "b"
            assertTrue(loader.execute(solicitudA) is ErrorResult)
            val archivoB = checkNotNull(almacen.guardarFotoBitacoraRecibida("b", hash, bytes))
            assertFalse(bytes.contentEquals(archivoB.readBytes()))
            assertArrayEquals(bytes, almacen.leerFotoProtegidaParaMostrar(archivoB, "b"))
            archivoA.copyTo(archivoB, overwrite = true)
            assertNull(almacen.leerFotoProtegidaParaMostrar(archivoB, "b"))
        } finally {
            loader.shutdown()
            almacen.inicializarConDirectorio(File(contexto.filesDir, "media/perfil"), contexto)
            carpeta.deleteRecursively()
        }
    }

    private fun foto(): ByteArray {
        val bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(0xff003388.toInt()) }
        return ByteArrayOutputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            bitmap.recycle()
            it.toByteArray()
        }
    }

    @Test
    fun protegeFotosDelMuralNuevasYLegadasSinCambiarLosBytesQueLeeLan() = runBlocking<Unit> {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val almacen = AlmacenMediaPerfil
        val carpeta = Files.createTempDirectory(contexto.cacheDir.toPath(), "fotos-mural-").toFile()
        val bytes = foto()
        try {
            almacen.inicializarConDirectorio(carpeta)
            val legada = File(almacen.guardarFotoMural(bytes))
            assertArrayEquals(bytes, legada.readBytes())

            almacen.inicializarConDirectorio(carpeta, contexto)
            val nueva = File(almacen.guardarFotoMural(bytes))
            assertFalse(bytes.contentEquals(nueva.readBytes()))
            assertArrayEquals(bytes, almacen.leerImagenLocal(nueva.path, bytes.size))
            val solicitud = ImageRequest.Builder(contexto).data(legada.path).build()
            assertTrue(Coil.imageLoader(contexto).execute(solicitud) is SuccessResult)
            assertFalse(bytes.contentEquals(legada.readBytes()))
            assertArrayEquals(bytes, almacen.leerImagenLocal(legada.path, bytes.size))

            almacen.borrarFotoMural(legada.path)
            assertFalse(legada.exists())
            assertTrue(nueva.exists())
        } finally {
            almacen.inicializarConDirectorio(File(contexto.filesDir, "media/perfil"), contexto)
            carpeta.deleteRecursively()
        }
    }
}
