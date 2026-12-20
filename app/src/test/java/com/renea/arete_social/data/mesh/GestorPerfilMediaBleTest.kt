package com.renea.arete_social.data.mesh

import android.graphics.Bitmap
import android.graphics.Color
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.domain.model.EstadoMiniaturaPerfil
import com.renea.arete_social.domain.model.ProtocoloPerfilMediaBle
import com.renea.arete_social.domain.repository.ResolverPerfiles
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(manifest = Config.NONE, sdk = [34])
class GestorPerfilMediaBleTest {

    private class RouterMediaFalso : MessageRouter {
        val entrantes = MutableSharedFlow<PaqueteMesh>(extraBufferCapacity = 32)
        val enviados = mutableListOf<PaqueteMesh>()
        val conectados = MutableStateFlow(1)
        override suspend fun enrutar(paquete: PaqueteMesh, origenMac: String?) {}
        override suspend fun reenviar(paquete: PaqueteMesh) { enviados += paquete }
        override fun paquetesEntrantes(chatId: String): Flow<PaqueteMesh> = emptyFlow()
        override fun todosLosPaquetesEntrantes(): Flow<PaqueteMesh> = entrantes
        override fun paquetesParaMi(miId: String): Flow<PaqueteMesh> = emptyFlow()
        override val peersConectados: StateFlow<Int> = conectados.asStateFlow()
        override fun registrarPeer(peer: PeerConnection) {}
        override fun removerPeer(dispositivoId: String) {}
    }

    private fun crearImagenSintetica(color: Int): ByteArray {
        val img = java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 16) {
            for (y in 0 until 16) {
                img.setRGB(x, y, color and 0xFFFFFF)
            }
        }
        val out = ByteArrayOutputStream()
        javax.imageio.ImageIO.write(img, "png", out)
        return out.toByteArray()
    }

    @Test
    fun `una transferencia pausada no retiene el flujo comun y avanza durante el juego`() = runTest {
        val tempDir = Files.createTempDirectory("arete_media_ingreso").toFile()
        AlmacenMediaPerfil.inicializarConDirectorio(tempDir)
        val router = RouterMediaFalso()
        val resolver = mockk<ResolverPerfiles>(relaxed = true)
        val mio = AlmacenMediaPerfil.guardarImagen(crearImagenSintetica(Color.BLUE), esAvatar = true)
        val gestor = GestorPerfilMediaBle(
            router, resolver, miIdProveedor = { "yo" },
            puedeServirMedio = { hash, par -> hash == mio.hashMiniatura && par == "amigo" },
            mismoUsuario = { a, b -> a == b }, scope = backgroundScope,
            relojMonotono = { testScheduler.currentTime }
        )
        gestor.configurarModoTiempoReal(true)
        gestor.notificarActividadChat()
        gestor.iniciar()
        val recibidos = mutableListOf<String>()
        backgroundScope.launch {
            router.todosLosPaquetesEntrantes().collect {
                if (it.chatId != ProtocoloPerfilMediaBle.CHAT_ID) recibidos += it.id
            }
        }

        try {
            runCurrent()
            val peticion = PaqueteMesh(
                id = "solicitud", chatId = ProtocoloPerfilMediaBle.CHAT_ID, remitenteId = "amigo",
                destinatarioId = "yo", contenido = ProtocoloPerfilMediaBle.pedir(mio.hashMiniatura), ttl = 1
            )
            router.entrantes.emit(peticion)
            runCurrent()
            assertTrue(router.enviados.isEmpty())

            val bytes = crearImagenSintetica(Color.RED)
            val hash = AlmacenMediaPerfil.calcularHashSha256(bytes)
            gestor.solicitarMedia("amigo", hash)
            val trozo = peticion.copy(
                id = "trozo-entrante", contenido = ProtocoloPerfilMediaBle.codificarTrozo(hash, 0, 1, bytes)
            )
            withTimeout(100L) {
                repeat(180) { router.entrantes.emit(peticion.copy(id = "otra-$it")) }
                runCurrent()
                router.entrantes.emit(trozo)
                router.entrantes.emit(peticion.copy(id = "mensaje", chatId = "local-dm-yo-amigo"))
                router.entrantes.emit(peticion.copy(id = "recibo", chatId = "recibo-dm"))
            }
            runCurrent()
            assertEquals(listOf("mensaje", "recibo"), recibidos)
            coVerify { resolver.actualizarRutaMediaPar("amigo", hash, any()) }
            assertTrue(router.enviados.none { ProtocoloPerfilMediaBle.parsearTrozo(it.contenido) != null })

            advanceTimeBy(1_600L)
            runCurrent()
            val trozos = router.enviados.mapNotNull { ProtocoloPerfilMediaBle.parsearTrozo(it.contenido) }
            assertEquals(listOf(mio.hashMiniatura), trozos.map { it.hashSha256 })

            gestor.detener()
            advanceTimeBy(4_000L)
            runCurrent()
            assertEquals(1, router.enviados.count { ProtocoloPerfilMediaBle.parsearTrozo(it.contenido) != null })
        } finally {
            gestor.detener()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `reconexion pide solo fragmentos faltantes sin mezclar dos autores del mismo hash`() = runTest {
        val temp = Files.createTempDirectory("arete-media-reintento").toFile()
        AlmacenMediaPerfil.inicializarConDirectorio(temp)
        val router = RouterMediaFalso()
        val resolver = mockk<ResolverPerfiles>(relaxed = true)
        val gestor = GestorPerfilMediaBle(
            router, resolver, miIdProveedor = { "yo" }, puedeServirMedio = { _, _ -> false },
            mismoUsuario = { a, b -> a == b }, scope = backgroundScope, relojMonotono = { testScheduler.currentTime }
        )
        val bytes = crearImagenSintetica(Color.BLUE)
        val hash = AlmacenMediaPerfil.calcularHashSha256(bytes)
        val primera = bytes.copyOfRange(0, bytes.size / 2)
        val segunda = bytes.copyOfRange(bytes.size / 2, bytes.size)
        fun trozo(autor: String, indice: Int, contenido: ByteArray) = PaqueteMesh(
            id = "$autor-$indice", chatId = ProtocoloPerfilMediaBle.CHAT_ID, remitenteId = autor,
            destinatarioId = "yo", contenido = ProtocoloPerfilMediaBle.codificarTrozo(hash, indice, 2, contenido), ttl = 1
        )
        try {
            gestor.iniciar()
            runCurrent()
            gestor.solicitarMedia("ana", hash)
            gestor.solicitarMedia("beto", hash)
            runCurrent()
            assertEquals(listOf("ana", "beto"), router.enviados.map { it.destinatarioId })

            router.entrantes.emit(trozo("ana", 0, primera))
            router.entrantes.emit(trozo("beto", 1, segunda))
            runCurrent()
            coVerify(exactly = 0) { resolver.actualizarRutaMediaPar(any(), any(), any()) }
            assertNull(AlmacenMediaPerfil.obtenerArchivoPorHashExacto(hash))
            assertEquals(EstadoMiniaturaPerfil.Descargando(1, 2), gestor.observarDescargas("yo", "ana").first()[hash])
            assertTrue(gestor.observarDescargas("otra-cuenta", "ana").first().isEmpty())

            router.conectados.value = 0
            advanceTimeBy(6_000)
            runCurrent()
            assertEquals(2, router.enviados.size)
            router.conectados.value = 1
            advanceTimeBy(1_000)
            runCurrent()
            val faltantes = router.enviados.drop(2).associate {
                it.destinatarioId to ProtocoloPerfilMediaBle.parsearFaltantes(it.contenido)?.indices
            }
            assertEquals(mapOf("ana" to listOf(1), "beto" to listOf(0)), faltantes)

            router.entrantes.emit(trozo("ana", 1, segunda))
            runCurrent()
            coVerify(exactly = 1) { resolver.actualizarRutaMediaPar("ana", hash, any()) }
            coVerify(exactly = 0) { resolver.actualizarRutaMediaPar("beto", hash, any()) }
            assertTrue(bytes.contentEquals(requireNotNull(AlmacenMediaPerfil.obtenerArchivoPorHashExacto(hash)).readBytes()))
            assertTrue(gestor.observarDescargas("yo", "ana").first().isEmpty())
            advanceTimeBy(21_000)
            runCurrent()
            assertEquals(EstadoMiniaturaPerfil.Fallo, gestor.observarDescargas("yo", "beto").first()[hash])
        } finally {
            gestor.detener()
            temp.deleteRecursively()
        }
    }

    @Test
    fun `no re-sirve cache recibida de terceros ni entrega propios no autorizados`() = runTest {
        val tempDir = Files.createTempDirectory("arete_media_acl").toFile()
        val job = SupervisorJob()
        val scope = CoroutineScope(job + UnconfinedTestDispatcher(testScheduler))
        try {
            AlmacenMediaPerfil.inicializarConDirectorio(tempDir)
            val router = RouterMediaFalso()
            val resolver = mockk<ResolverPerfiles>(relaxed = true)
            val propiosPermitidos = mutableSetOf<String>()
            val solicitantesAutorizados = mutableSetOf("amigo")

            val gestor = GestorPerfilMediaBle(
                router = router,
                resolverPerfiles = resolver,
                miIdProveedor = { "yo" },
                puedeServirMedio = { hash, solicitante ->
                    hash in propiosPermitidos && solicitante in solicitantesAutorizados
                },
                mismoUsuario = { a, b -> a == b },
                scope = scope
            ).also { it.iniciar() }

            // 1. Medio propio vs medio recibido de tercero (en caché local)
            val mio = AlmacenMediaPerfil.guardarImagen(crearImagenSintetica(Color.BLUE), esAvatar = true)
            propiosPermitidos += mio.hashMiniatura

            val bytesTercero = AlmacenMediaPerfil.generarMiniaturaBytes(crearImagenSintetica(Color.RED), 96, 96, 70)
            val hashTercero = AlmacenMediaPerfil.calcularHashSha256(bytesTercero)
            val guardadoTercero = AlmacenMediaPerfil.guardarBytesConHash(bytesTercero, hashTercero, esMiniatura = true)

            assertTrue(
                "Los medios recibidos deben almacenarse aislados en recibidos/",
                guardadoTercero.parentFile?.name == "recibidos"
            )
            assertNull(
                "obtenerMediaPropiaSeguraBle jamás debe devolver un medio recibido en caché",
                AlmacenMediaPerfil.obtenerMediaPropiaSeguraBle(hashTercero)
            )
            assertNotNull(AlmacenMediaPerfil.obtenerMediaPropiaSeguraBle(mio.hashMiniatura))

            // Incluso si el callback de audiencia no filtrara hashTercero, AlmacenMediaPerfil impide re-servir caché ajena
            propiosPermitidos += hashTercero
            router.entrantes.emit(
                PaqueteMesh(
                    id = "req-cached",
                    chatId = ProtocoloPerfilMediaBle.CHAT_ID,
                    remitenteId = "amigo",
                    destinatarioId = "yo",
                    contenido = ProtocoloPerfilMediaBle.pedir(hashTercero),
                    ttl = 1
                )
            )
            assertTrue("No debe re-servir caché recibida de terceros", router.enviados.isEmpty())

            // Un desconocido pide nuestra foto privada: rechazado
            router.entrantes.emit(
                PaqueteMesh(
                    id = "req-unauth",
                    chatId = ProtocoloPerfilMediaBle.CHAT_ID,
                    remitenteId = "extranio",
                    destinatarioId = "yo",
                    contenido = ProtocoloPerfilMediaBle.pedir(mio.hashMiniatura),
                    ttl = 1
                )
            )
            assertTrue(router.enviados.isEmpty())

            // Un amigo autorizado pide nuestra foto propia: servida en chunks
            router.entrantes.emit(
                PaqueteMesh(
                    id = "req-auth",
                    chatId = ProtocoloPerfilMediaBle.CHAT_ID,
                    remitenteId = "amigo",
                    destinatarioId = "yo",
                    contenido = ProtocoloPerfilMediaBle.pedir(mio.hashMiniatura),
                    ttl = 1
                )
            )
            runCurrent()
            assertTrue(router.enviados.isNotEmpty())
            assertEquals("amigo", router.enviados.first().destinatarioId)

            // Si la miniatura ya está verificada en disco, solicitarMedia enlaza la ruta sin pedir por red
            router.enviados.clear()
            gestor.solicitarMedia("tercero", hashTercero)
            assertTrue(router.enviados.isEmpty())
            coVerify { resolver.actualizarRutaMediaPar("tercero", hashTercero, guardadoTercero.absolutePath) }

            gestor.detener()
        } finally {
            job.cancel()
            tempDir.deleteRecursively()
        }
    }
}
