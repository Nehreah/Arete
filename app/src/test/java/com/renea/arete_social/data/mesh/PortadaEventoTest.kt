package com.renea.arete_social.data.mesh

import android.graphics.Bitmap
import androidx.room.withTransaction
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.local.room.dao.EventDao
import com.renea.arete_social.data.local.room.entity.EventEntity
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalCoroutinesApi::class)
class PortadaEventoTest {
    @Test
    fun verificaElHashYDescartaUnaPortadaRetiradaAntesDeCompletarLaDescarga() = runTest {
        AlmacenMediaPerfil.inicializar(RuntimeEnvironment.getApplication())
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val foto = try {
            ByteArrayOutputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it))
                it.toByteArray()
            }
        } finally { bitmap.recycle() }
        val hash = AlmacenMediaPerfil.calcularHashSha256(foto)
        val dao = mockk<EventDao>()
        val db = mockk<AppLocalDatabase>(relaxed = true)
        val router = mockk<MessageRouter>()
        val entrada = MutableSharedFlow<PaqueteMesh>()
        every { db.eventDao() } returns dao
        every { router.todosLosPaquetesEntrantes() } returns entrada
        every { router.peersLocalesConectados } returns kotlinx.coroutines.flow.MutableStateFlow(0)
        coEvery { router.enviarADestino("beto", any()) } returns true
        var evento = EventEntity("evento", "beto", "Evento", "", 123, privacy = "PUBLIC",
            version = 2, fotoHash = hash, firmaOrganizador = "EVT2:firma")
        coEvery { dao.getEvent(evento.id) } answers { evento }
        coEvery { dao.guardarRutaPortadaVigente(evento.id, 2, hash, any()) } answers {
            val ruta = arg<String>(3)
            assertArrayEquals(foto, File(ruta).readBytes())
            1
        }
        mockkStatic("androidx.room.RoomDatabaseKt")
        coEvery { db.withTransaction(any<suspend () -> Any?>()) } coAnswers {
            secondArg<suspend () -> Any?>().invoke()
        }
        val gestor = GestorEventosBle(db, router, { "ana" }, { false }, scope = backgroundScope)
        suspend fun recibir(contenido: String) {
            entrada.emit(PaqueteMesh("paquete", ProtocoloCanalesMesh.CANAL_EVENT_SYNC, "beto", "ana", contenido))
            runCurrent()
        }
        val resumen = listOf(GestorEventosBle.EventoSummary(evento.id, 2, 123, "PUBLIC"))
        val jsonResumen = Json.encodeToString(ListSerializer(GestorEventosBle.EventoSummary.serializer()), resumen)
        val anuncio = GestorEventosBle.PREFIX_SUMMARY + Base64.getEncoder().encodeToString(jsonResumen.toByteArray())
        val ref = ProtocoloPortadaEvento.Referencia(evento.id, 2, hash)
        fun tramo(bytes: ByteArray) = ProtocoloPortadaEvento.TRAMO + Json.encodeToString(
            ProtocoloPortadaEvento.Tramo.serializer(),
            ProtocoloPortadaEvento.Tramo(ref, 0, bytes.size, Base64.getEncoder().encodeToString(bytes))
        )
        try {
            gestor.iniciar()
            runCurrent()
            recibir(anuncio)
            coVerify { router.enviarADestino("beto", match { it.contenido.startsWith(ProtocoloPortadaEvento.SOLICITUD) }) }
            recibir(tramo(foto.copyOf().also { it[it.lastIndex] = 0 }))
            coVerify(exactly = 0) { dao.guardarRutaPortadaVigente(any(), any(), any(), any()) }
            recibir(anuncio)
            recibir(tramo(foto))
            coVerify(exactly = 1) { dao.guardarRutaPortadaVigente(any(), any(), any(), any()) }
            recibir(anuncio)
            evento = evento.copy(version = 3, fotoHash = null)
            recibir(tramo(foto))
            coVerify(exactly = 1) { dao.guardarRutaPortadaVigente(any(), any(), any(), any()) }
            assertTrue(foto.size < ProtocoloPortadaEvento.BYTES_POR_TRAMO)
        } finally {
            gestor.detener()
            unmockkStatic("androidx.room.RoomDatabaseKt")
        }
    }
}
