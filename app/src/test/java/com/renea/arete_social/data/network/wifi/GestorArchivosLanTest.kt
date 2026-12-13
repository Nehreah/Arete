package com.renea.arete_social.data.network.wifi

import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.util.toHex
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class GestorArchivosLanTest {
    @get:Rule val carpeta = TemporaryFolder()

    @Test
    fun conservaElArchivoAnteriorYReanudaDesdeElTramoGuardado() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val contexto = object : android.content.ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getFilesDir(): File = carpeta.root
        }
        val entrada = MutableSharedFlow<PaqueteMesh>(extraBufferCapacity = 4)
        val solicitudes = mutableListOf<String>()
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns entrada
        coEvery { router.enviarPorTransporte("leo", any(), setOf("wifi")) } answers {
            solicitudes += secondArg<PaqueteMesh>().contenido
            true
        }
        val destino = File(carpeta.root, "media/comunidades/comunidad/archivo.dat")
        destino.parentFile?.mkdirs()
        destino.writeText("anterior")
        val datos = ByteArray(8_024) { (it % 255).toByte() }
        val hash = MessageDigest.getInstance("SHA-256").digest(datos).toHex()
        fun tramo(indice: Int, bytes: ByteArray, hashAnunciado: String = hash) = PaqueteMesh(
            id = "archivo-$indice", chatId = "com-files-lan:comunidad", remitenteId = "leo",
            destinatarioId = "ana", contenido = "CHUNK_FILE:comunidad:archivo:$indice:2:$hashAnunciado:" +
                Base64.getEncoder().encodeToString(bytes)
        )
        fun gestor() = GestorArchivosLan(contexto, router, { "ana" }, { _, _ -> true }, dispatcher)
        val primero = gestor()
        val segundo = gestor()
        try {
            primero.iniciar()
            primero.descargarArchivo("comunidad", "archivo", "leo")
            runCurrent()
            entrada.emit(tramo(0, datos.copyOfRange(0, 8_000)))
            runCurrent()
            assertEquals("anterior", destino.readText())
            primero.detener()
            runCurrent()

            segundo.iniciar()
            segundo.descargarArchivo("comunidad", "archivo", "leo")
            runCurrent()
            assertEquals("REQ_FILE:comunidad:archivo:1:$hash", solicitudes.last())
            entrada.emit(tramo(1, datos.copyOfRange(8_000, datos.size), "0".repeat(64)))
            runCurrent()
            assertEquals("anterior", destino.readText())
            entrada.emit(tramo(1, datos.copyOfRange(8_000, datos.size)))
            runCurrent()
            assertArrayEquals(datos, destino.readBytes())
        } finally {
            primero.detener()
            segundo.detener()
        }
    }
}
