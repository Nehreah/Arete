package com.renea.arete_social.data.mesh

import android.graphics.Bitmap
import android.graphics.Color
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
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
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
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
        override suspend fun enrutar(paquete: PaqueteMesh, origenMac: String?) {}
        override suspend fun reenviar(paquete: PaqueteMesh) { enviados += paquete }
        override fun paquetesEntrantes(chatId: String): Flow<PaqueteMesh> = emptyFlow()
        override fun todosLosPaquetesEntrantes(): Flow<PaqueteMesh> = entrantes
        override fun paquetesParaMi(miId: String): Flow<PaqueteMesh> = emptyFlow()
        override val peersConectados: StateFlow<Int> = MutableStateFlow(1).asStateFlow()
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
