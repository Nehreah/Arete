package com.renea.arete_social.data.mesh.sync

import android.graphics.Bitmap
import com.renea.arete_social.data.community.EpochKeyManager
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.local.room.dao.CommunityDao
import com.renea.arete_social.data.local.room.entity.CommunityEntity
import com.renea.arete_social.data.local.room.entity.CommunityMemberEntity
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.FotoPublicacionLan
import com.renea.arete_social.domain.model.PublicacionMuro
import com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(manifest = Config.NONE, sdk = [34])
class MiniaturaPublicacionMuroTest {
    @Test
    fun `la foto se adapta al presupuesto de un post privado con texto multibyte`() {
        val comunidadId = "ab".repeat(32)
        val manager = CommunityMeshSyncManager(
            database = mockk(),
            messageRouter = mockk(),
            miUsuarioIdProveedor = { "ana" },
            clavesEpoca = EpochKeyManager()
        )
        val foto = generarFotoCompleja()
        val amplio = requireNotNull(MiniaturaPublicacionMuro.generar(foto, 6_000))
        val texto = "漢".repeat(2_000)
        val borrador = PublicacionMuro(id = "post", autorId = "ana", texto = texto)

        val preparada = manager.prepararPublicacionNueva(comunidadId, false, borrador, foto)
        val adjunto = requireNotNull(preparada.imagenUri)
        assertEquals(texto, preparada.texto)
        assertTrue(adjunto.length < amplio.length)
        assertNotNull(MiniaturaPublicacionMuro.decodificar(adjunto))
        assertEquals(FotoPublicacionLan(AlmacenMediaPerfil.calcularHashSha256(foto), foto.size), preparada.fotoLan)
        val soloMiniatura = manager.prepararPublicacionNueva(
            comunidadId, false, borrador, foto, anunciarFotoLan = false
        )
        assertNotNull(soloMiniatura.imagenUri)
        assertNull(soloMiniatura.fotoLan)
    }

    @Test
    fun `la publicacion nueva falla si no se puede adjuntar la foto`() {
        val manager = CommunityMeshSyncManager(
            database = mockk(),
            messageRouter = mockk(),
            miUsuarioIdProveedor = { "ana" },
            clavesEpoca = EpochKeyManager()
        )
        val comunidadId = "ab".repeat(32)
        val borrador = PublicacionMuro(id = "post", autorId = "ana", texto = "Texto")
        assertThrows(IllegalArgumentException::class.java) {
            manager.prepararPublicacionNueva(comunidadId, false, borrador, byteArrayOf(1, 2, 3))
        }
        assertNull(manager.prepararPublicacionNueva(comunidadId, false, borrador, null).imagenUri)
    }

    @Test
    fun `el avatar recibido solo se vincula si coincide con la revision vigente`() = runTest {
        AlmacenMediaPerfil.inicializar(RuntimeEnvironment.getApplication())
        val comunidadId = "ab".repeat(32)
        val jpeg = requireNotNull(MiniaturaPublicacionMuro.generarJpeg(generarFotoCompleja(), 4_000))
        val hash = AlmacenMediaPerfil.calcularHashSha256(jpeg)
        val dao = mockk<CommunityDao>()
        val db = mockk<AppLocalDatabase>()
        val comunidad = CommunityEntity(comunidadId, "Nombre", "Descripción", "dueno", tipo = "ABIERTA")
        every { db.communityDao() } returns dao
        coEvery { dao.getCommunity(comunidadId) } returns comunidad.copy(fotoHash = "cd".repeat(32))
        coEvery { dao.guardarRutaAvatarVigente(comunidadId, hash, any()) } returns 1
        val manager = CommunityMeshSyncManager(
            database = db, messageRouter = mockk(), miUsuarioIdProveedor = { "ana" },
            clavesEpoca = EpochKeyManager(), ioDispatcher = StandardTestDispatcher(testScheduler)
        )
        fun respuesta(binario: ByteArray) = PaqueteMesh(
            id = "avatar", chatId = "community:sync:$comunidadId", remitenteId = "beto", destinatarioId = "ana",
            contenido = "COMM_AVATAR_RESP:$hash:" + java.util.Base64.getEncoder().encodeToString(binario)
        )

        assertFalse(manager.procesarPaqueteMesh(respuesta(jpeg)))
        coEvery { dao.getCommunity(comunidadId) } returns comunidad.copy(fotoHash = hash)
        val otrosBytes = jpeg.copyOf().apply { this[lastIndex] = 0 }
        assertFalse(manager.procesarPaqueteMesh(respuesta(otrosBytes)))
        coVerify(exactly = 0) { dao.guardarRutaAvatarVigente(any(), any(), any()) }
        assertTrue(manager.procesarPaqueteMesh(respuesta(jpeg)))
        coVerify(exactly = 1) {
            dao.guardarRutaAvatarVigente(comunidadId, hash, match { it.endsWith("com_avatar_$hash.jpg") })
        }
    }

    @Test
    fun `solo un recibo de miembro para la publicacion guardada confirma su replica`() = runTest {
        val comunidadId = "ac".repeat(32)
        val canal = "${CommunityMeshSyncManager.CHAT_PREFIX}$comunidadId"
        val dao = mockk<CommunityDao>()
        val db = mockk<AppLocalDatabase>()
        val router = mockk<MessageRouter>()
        val recibo = slot<PaqueteMesh>()
        val publicada = PublicacionMuro(id = "post", autorId = "ana", texto = "Hola")
        every { db.communityDao() } returns dao
        coEvery { dao.getCommunity(comunidadId) } returns CommunityEntity(comunidadId, "Nombre", "", "ana", tipo = "ABIERTA")
        coEvery { dao.getMember(comunidadId, "beto") } returns CommunityMemberEntity(comunidadId, "beto", "MEMBER", joinedAtOwnerSeq = 1)
        coEvery { dao.getMember(comunidadId, "tercero") } returns null
        coEvery { router.enviarADestino("ana", capture(recibo)) } coAnswers {
            assertEquals(publicada, GestorMuroComunidades.obtenerPublicaciones(comunidadId).single())
            true
        }
        val dispatcher = StandardTestDispatcher(testScheduler)
        val lector = CommunityMeshSyncManager(db, router, { "beto" }, ioDispatcher = dispatcher)
        val autora = CommunityMeshSyncManager(db, router, { "ana" }, ioDispatcher = dispatcher)
        GestorMuroComunidades.inicializar(RuntimeEnvironment.getApplication())
        GestorMuroComunidades.limpiarTodo()
        try {
            assertTrue(lector.procesarPaqueteMesh(PaqueteMesh(
                id = "publicacion",
                chatId = canal,
                remitenteId = "ana",
                contenido = "${CommunityMeshSyncManager.PREFIX_POST_NEW}$comunidadId|" +
                    Json.encodeToString(PublicacionMuro.serializer(), publicada),
                firma = "firma"
            )))
            assertEquals("beto", recibo.captured.remitenteId)
            assertEquals("ana", recibo.captured.destinatarioId)

            // El autor tiene su propio almacén; el fixture comparte el singleton de preferencias.
            GestorMuroComunidades.limpiarTodo()
            val pendiente = publicada.copy(pendiente = true)
            GestorMuroComunidades.guardarPublicacion(comunidadId, pendiente)
            val firmado = recibo.captured.copy(firma = "firma")
            assertFalse(autora.procesarPaqueteMesh(firmado.copy(remitenteId = "tercero")))
            assertTrue(autora.procesarPaqueteMesh(firmado.copy(
                contenido = "${CommunityMeshSyncManager.PREFIX_POST_RECEIPT}post|${"0".repeat(64)}"
            )))
            assertEquals(pendiente, GestorMuroComunidades.obtenerPublicaciones(comunidadId).single())

            assertTrue(autora.procesarPaqueteMesh(firmado))
            assertTrue(autora.procesarPaqueteMesh(firmado))
            assertEquals(
                publicada.copy(replicada = true),
                GestorMuroComunidades.obtenerPublicaciones(comunidadId).single()
            )
        } finally {
            GestorMuroComunidades.limpiarTodo()
        }
    }

    private fun generarFotoCompleja(): ByteArray {
        val azar = Random(12)
        val lado = 320
        val colores = IntArray(lado * lado) { 0xff000000.toInt() or azar.nextInt(0x1000000) }
        val bitmap = Bitmap.createBitmap(colores, lado, lado, Bitmap.Config.ARGB_8888)
        return try {
            ByteArrayOutputStream().use { salida ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, salida))
                salida.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }
}
