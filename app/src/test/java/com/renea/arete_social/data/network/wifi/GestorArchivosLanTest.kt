package com.renea.arete_social.data.network.wifi

import com.renea.arete_social.data.community.DescriptorArchivoComunitario
import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.ProgresoArchivoLan
import com.renea.arete_social.domain.util.toHex
import com.renea.arete_social.domain.model.ArchivoComunidad
import com.renea.arete_social.feature.comunidades.data.GestorMuroComunidades
import com.renea.arete_social.gui.comunidad.archivoComunitarioLocal
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun limpiaMarcadoresHuerfanosVencidosSinBorrarOriginalesNiTemporalesRecientes() = runTest {
        val contexto = object : android.content.ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getFilesDir(): File = carpeta.root
        }
        val directorio = File(carpeta.root, "media/comunidades/comunidad").apply { mkdirs() }
        val antiguo = System.currentTimeMillis() - 31 * 60_000L
        fun escribir(nombre: String, fecha: Long = antiguo) = File(directorio, nombre).apply {
            writeText("datos")
            assertTrue(setLastModified(fecha))
        }
        val huerfano = "arete-${"1".repeat(64)}.part.meta"
        val vencidos = listOf(escribir(huerfano), escribir("$huerfano.new"), escribir("$huerfano.bak"))
        val reanudable = "arete-${"2".repeat(64)}.part"
        val conservados = listOf(
            escribir("original.dat"),
            escribir("legado.part.meta"),
            escribir(reanudable),
            escribir("$reanudable.meta", System.currentTimeMillis())
        )
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns MutableSharedFlow()
        val gestor = GestorArchivosLan(contexto, router, { "ana" }, ioDispatcher = StandardTestDispatcher(testScheduler))

        try {
            gestor.iniciar()
            advanceTimeBy(15_000L)
            runCurrent()
            assertTrue(vencidos.none(File::exists))
            assertTrue(conservados.all(File::isFile))
        } finally {
            gestor.detener()
        }
    }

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
            assertEquals("REQ_FILE_V2:comunidad:archivo:1:$hash", solicitudes.last())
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

    @Test
    fun pideLaSiguienteVentanaSoloDespuesDeGuardarOchoTramosConsecutivos() = runTest {
        val contexto = object : android.content.ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getFilesDir(): File = carpeta.root
        }
        val entrada = MutableSharedFlow<PaqueteMesh>(extraBufferCapacity = 16)
        val solicitudes = mutableListOf<String>()
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns entrada
        coEvery { router.enviarPorTransporte("leo", any(), setOf("wifi")) } answers {
            solicitudes += secondArg<PaqueteMesh>().contenido
            true
        }
        val gestor = GestorArchivosLan(contexto, router, { "ana" }, { _, _ -> true }, StandardTestDispatcher(testScheduler))
        val datos = ByteArray(8 * 8_000 + 24) { (it % 251).toByte() }
        val hash = MessageDigest.getInstance("SHA-256").digest(datos).toHex()
        suspend fun enviar(indice: Int) {
            val bytes = datos.copyOfRange(indice * 8_000, minOf((indice + 1) * 8_000, datos.size))
            entrada.emit(PaqueteMesh(
                id = java.util.UUID.randomUUID().toString(), chatId = "com-files-lan:comunidad",
                remitenteId = "leo", destinatarioId = "ana",
                contenido = "CHUNK_FILE_V2:comunidad:archivo:$indice:9:$hash:" + Base64.getEncoder().encodeToString(bytes)
            ))
            runCurrent()
        }
        try {
            gestor.iniciar()
            gestor.descargarArchivo("comunidad", "archivo", "leo")
            runCurrent()
            assertEquals(listOf("REQ_FILE_V2:comunidad:archivo"), solicitudes)
            for (indice in 0..5) enviar(indice)
            enviar(7)
            assertEquals(1, solicitudes.size)
            enviar(6)
            assertEquals(1, solicitudes.size)
            enviar(7)
            assertEquals("REQ_FILE_V2:comunidad:archivo:8:$hash", solicitudes.last())
            enviar(8)
            val destino = File(carpeta.root, "media/comunidades/comunidad/archivo.dat")
            assertArrayEquals(datos, destino.readBytes())
        } finally {
            gestor.detener()
        }
    }

    @Test
    fun eligeElParQueAnuncioUnaCopiaYVerificaElHashFirmado() = runTest {
        val contexto = object : android.content.ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getFilesDir(): File = carpeta.root
        }
        val identidad = IdentityManager().apply {
            loadFromPhrase(listOf("abandon", "ability", "able", "about", "above", "absent",
                "absorb", "abstract", "absurd", "abuse", "access", "accident"))
        }
        val firmas = DescriptorArchivoComunitario(identidad)
        val datos = ByteArray(8_024) { (it % 239).toByte() }
        val archivo = firmas.firmar(ArchivoComunidad(
            id = "informe", comunidadId = "comunidad-firmada", nombre = "Informe.pdf", tamanoBytes = datos.size.toLong(),
            timestamp = 1_750_000_000_000L
        ), datos)
        assertTrue(firmas.verificar(archivo))
        val descriptor = requireNotNull(archivo.descriptor)
        val entrada = MutableSharedFlow<PaqueteMesh>(extraBufferCapacity = 16)
        val solicitudes = mutableListOf<Pair<String, String>>()
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns entrada
        every { router.canalesDePeer(any()) } returns setOf("wifi")
        coEvery { router.enviarPorTransporte(any(), any(), setOf("wifi")) } answers {
            solicitudes += firstArg<String>() to secondArg<PaqueteMesh>().contenido
            true
        }
        val gestor = GestorArchivosLan(
            contexto, router, { "ana" }, { _, _ -> true }, StandardTestDispatcher(testScheduler),
            verificarDescriptor = firmas::verificar, paresLanProveedor = { listOf("lider", "vecino") }
        )
        suspend fun recibir(peer: String, contenido: String) {
            entrada.emit(PaqueteMesh(
                id = java.util.UUID.randomUUID().toString(), chatId = "com-files-lan:comunidad-firmada",
                remitenteId = peer, destinatarioId = "ana", contenido = contenido
            ))
            runCurrent()
        }
        suspend fun anuncio(peer: String, ficha: ArchivoComunidad) {
            val json = kotlinx.serialization.json.Json.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(ArchivoComunidad.serializer()), listOf(ficha)
            )
            recibir(peer, "RESP_LIST:comunidad-firmada:$json")
        }
        suspend fun tramo(indice: Int, hash: String) {
            val bytes = if (indice == 0) datos.copyOfRange(0, 8_000) else datos.copyOfRange(8_000, datos.size)
            recibir("vecino", "CHUNK_FILE_V2:comunidad-firmada:informe:$indice:2:$hash:" + Base64.getEncoder().encodeToString(bytes))
        }
        try {
            gestor.iniciar()
            runCurrent()
            anuncio("lider", archivo.copy(nombre = "Manipulado.pdf"))
            assertTrue(GestorMuroComunidades.obtenerArchivos(archivo.comunidadId).isEmpty())
            gestor.solicitarInventarios(archivo.comunidadId)
            runCurrent()
            assertEquals(setOf("lider", "vecino"), solicitudes.filter { it.second.startsWith("REQ_LIST") }.map { it.first }.toSet())
            anuncio("vecino", archivo)
            assertEquals(listOf(archivo), GestorMuroComunidades.obtenerArchivos(archivo.comunidadId))
            gestor.descargarArchivo(archivo.comunidadId, archivo.id)
            runCurrent()
            assertEquals(
                listOf("vecino" to "REQ_FILE_V2:comunidad-firmada:informe:0:${descriptor.sha256}"),
                solicitudes.filter { it.second.startsWith("REQ_FILE") }
            )
            tramo(0, descriptor.sha256)
            assertEquals(ProgresoArchivoLan.Descargando(8_000, datos.size.toLong()), gestor.observarProgreso(archivo.comunidadId).first()[archivo.id])
            val directorio = File(carpeta.root, "media/comunidades/comunidad-firmada")
            val destino = File(directorio, "informe.${descriptor.sha256}.replica.dat")
            val legado = File(directorio, "informe.dat").apply { writeText("original o legado") }
            val replicaAnterior = File(directorio, "informe.${"a".repeat(64)}.replica.dat").apply { writeText("replica anterior") }
            val otraReplica = File(directorio, "otro.${"a".repeat(64)}.replica.dat").apply { writeText("otro archivo") }
            tramo(1, "0".repeat(64))
            assertFalse(destino.exists())
            assertTrue(replicaAnterior.isFile)
            tramo(1, descriptor.sha256)
            assertArrayEquals(datos, destino.readBytes())
            val guardado = GestorMuroComunidades.obtenerArchivos(archivo.comunidadId).single()
            assertEquals(destino, archivoComunitarioLocal(contexto, archivo.comunidadId, guardado))
            assertEquals("original o legado", legado.readText())
            assertTrue(otraReplica.isFile)
            assertFalse(replicaAnterior.exists())
            assertEquals(ProgresoArchivoLan.Completo, gestor.observarProgreso(archivo.comunidadId).first()[archivo.id])
        } finally {
            gestor.detener()
        }
    }
}
