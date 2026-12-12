package com.renea.arete_social.data.network.wifi

import android.content.Context
import android.util.Base64
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.feature.comunidades.ArchivoComunidad
import com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades
import com.renea.arete_social.testutils.FakeSharedPreferences
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class GestorArchivosLanTest {

    private lateinit var tempDir: File
    private lateinit var context: Context
    private lateinit var router: MessageRouter
    private lateinit var entrantes: MutableSharedFlow<PaqueteMesh>

    @Before
    fun setUp() {
        mockkStatic(Base64::class)
        every { Base64.encodeToString(any(), any()) } answers {
            java.util.Base64.getEncoder().encodeToString(firstArg<ByteArray>())
        }
        every { Base64.decode(any<String>(), any()) } answers {
            java.util.Base64.getDecoder().decode(firstArg<String>())
        }

        tempDir = createTempDirectory("arete_lan_test").toFile()
        val fakePrefs = FakeSharedPreferences()
        context = mockk(relaxed = true)
        every { context.applicationContext } returns context
        every { context.filesDir } returns tempDir
        every { context.getSharedPreferences(any(), any()) } returns fakePrefs
        GestorMuroComunidades.inicializar(context)
        GestorMuroComunidades.limpiarTodo()

        entrantes = MutableSharedFlow(extraBufferCapacity = 32)
        router = mockk(relaxed = true)
        every { router.todosLosPaquetesEntrantes() } returns entrantes
    }

    @After
    fun tearDown() {
        unmockkStatic(Base64::class)
        tempDir.deleteRecursively()
    }

    @Test
    fun `rechaza REQ_LIST de no miembros y mantiene chunks dentro de MAX_CONTENIDO_MESH_CHARS`() = runTest {
        val commId = "comm_test_1"
        val archId = "arch_1"
        val dir = File(tempDir, "media/comunidades/$commId").apply { mkdirs() }
        val archivo = ByteArray(25_000) { 0x41 }
        File(dir, "$archId.dat").writeBytes(archivo)
        GestorMuroComunidades.guardarArchivo(
            commId,
            ArchivoComunidad(id = archId, comunidadId = commId, nombre = "doc.pdf", tamanoBytes = 25_000L, autorNombre = "Yo")
        )

        val paquetesEnviados = mutableListOf<PaqueteMesh>()
        coEvery { router.enviarPorTransporte(any(), capture(paquetesEnviados), setOf("wifi")) } returns true

        val dispatcher = kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        val gestor = GestorArchivosLan(
            context = context,
            router = router,
            miIdProveedor = { "mi-id" },
            esMiembroComunidad = { _, uid -> uid == "miembro-ok" },
            ioDispatcher = dispatcher
        )
        gestor.iniciar()
        advanceUntilIdle()

        // No miembro intenta solicitar lista
        entrantes.emit(
            PaqueteMesh(
                id = "req-unauth",
                chatId = "${GestorArchivosLan.CHAT_PREFIX}$commId",
                remitenteId = "intruso",
                contenido = "REQ_LIST:$commId"
            )
        )
        advanceUntilIdle()
        assertTrue(paquetesEnviados.isEmpty())

        // Miembro autorizado solicita archivo -> chunks emitidos caben dentro del límite mesh
        entrantes.emit(
            PaqueteMesh(
                id = "req-auth",
                chatId = "${GestorArchivosLan.CHAT_PREFIX}$commId",
                remitenteId = "miembro-ok",
                contenido = "REQ_FILE:$commId:$archId"
            )
        )
        advanceUntilIdle()
        assertTrue(paquetesEnviados.size >= 3)
        coVerify(exactly = 0) { router.enviarADestino(any(), any()) }
        val hash = com.renea.arete_social.data.local.media.AlmacenMediaPerfil.calcularHashSha256(archivo)
        assertTrue(paquetesEnviados.all { it.contenido.removePrefix("CHUNK_FILE:").split(':', limit = 6)[4] == hash })
        val cifrador = com.renea.arete_social.data.crypto.CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        cifrador.guardarClavePublicaConocida("miembro-ok", cifrador.obtenerClavePublicaPropia("miembro-ok"))
        val proteccion = com.renea.arete_social.data.mesh.ProteccionMesh(cifrador)
        assertTrue(
            "El chunk cifrado debe caber bajo MAX_CONTENIDO_MESH_CHARS",
            paquetesEnviados.all { proteccion.proteger(it) != null }
        )

        // Chunk no solicitado localmente no se escribe a disco
        val noSolicitado = "intruso".toByteArray()
        val b64 = java.util.Base64.getEncoder().encodeToString(noSolicitado)
        val hashNoSolicitado = com.renea.arete_social.data.local.media.AlmacenMediaPerfil.calcularHashSha256(noSolicitado)
        entrantes.emit(
            PaqueteMesh(
                id = "chunk-unsol",
                chatId = "${GestorArchivosLan.CHAT_PREFIX}$commId",
                remitenteId = "miembro-ok",
                contenido = "CHUNK_FILE:$commId:archivo_no_pedido:0:1:$hashNoSolicitado:$b64"
            )
        )
        advanceUntilIdle()
        assertFalse(File(dir, "archivo_no_pedido.dat").exists())

        gestor.detener()
    }
}
