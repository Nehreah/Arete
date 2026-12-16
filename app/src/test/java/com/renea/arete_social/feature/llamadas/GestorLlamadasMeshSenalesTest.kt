package com.renea.arete_social.feature.llamadas

import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.domain.model.EstadoPublicoMichi
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.domain.model.SenalLlamada
import com.renea.arete_social.feature.auth.GestorAmistades
import com.renea.arete_social.testutils.FakeSharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GestorLlamadasMeshSenalesTest {

    private class FakeRouter : MessageRouter {
        val entrantes = MutableSharedFlow<PaqueteMesh>(extraBufferCapacity = 16)
        val reenviados = mutableListOf<PaqueteMesh>()
        override suspend fun enrutar(paquete: PaqueteMesh, origenMac: String?) {}
        override suspend fun reenviar(paquete: PaqueteMesh) { reenviados += paquete }
        override fun paquetesEntrantes(chatId: String): Flow<PaqueteMesh> = emptyFlow()
        override fun todosLosPaquetesEntrantes(): Flow<PaqueteMesh> = entrantes
        override fun paquetesParaMi(miId: String): Flow<PaqueteMesh> = emptyFlow()
        override val peersConectados: StateFlow<Int> = MutableStateFlow(1).asStateFlow()
        override fun registrarPeer(peer: PeerConnection) {}
        override fun removerPeer(dispositivoId: String) {}
    }

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var gestor: GestorLlamadasYAudio
    private lateinit var router: FakeRouter

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        GestorAmistades.limpiar()
        GestorAmistades.inicializar(usuarioId = "invitado-local-receptor", prefsOverride = FakeSharedPreferences())
        router = FakeRouter()
        gestor = GestorLlamadasYAudio(
            context = null,
            repositorioMensajes = null,
            repositorioUsuarios = null,
            usuarioIdActualProveedor = { "invitado-local-receptor" }
        )
    }

    @After
    fun tearDown() {
        gestor.cerrar()
        GestorAmistades.limpiar()
        com.renea.arete_social.feature.auth.GestorPerfilEfemero.limpiar()
        Dispatchers.resetMain()
    }

    @Test
    fun `paquete SOLICITUD_AMISTAD en senales-mesh no se descarta y registra solicitud`() = kotlinx.coroutines.runBlocking {
        gestor.conectarConMesh(messageRouter = router)
        withContext(Dispatchers.IO) { delay(50) }

        val senal = SenalLlamada(
            id = "sol-1",
            tipo = "SOLICITUD_AMISTAD",
            remitenteId = "invitado-local-emisor",
            destinatarioId = "invitado-local-receptor",
            payload = buildJsonObject {
                put("remitenteNombre", "Emisor")
                put("remitenteFoto", "")
            }
        )
        val contenido = "[SENAL:${Json.encodeToString(SenalLlamada.serializer(), senal)}]"

        router.entrantes.emit(
            PaqueteMesh(
                id = "pkt-sol-1",
                chatId = ProtocoloCanalesMesh.CANAL_SENALES_MESH,
                remitenteId = "invitado-local-emisor",
                destinatarioId = "invitado-local-receptor",
                contenido = contenido,
                timestamp = System.currentTimeMillis()
            )
        )

        withContext(Dispatchers.IO) {
            repeat(20) {
                if (GestorAmistades.tieneSolicitud("invitado-local-emisor")) return@withContext
                delay(25)
            }
        }
        assertTrue(GestorAmistades.tieneSolicitud("invitado-local-emisor"))
    }

    @Test
    fun `la baja del estado Michi prevalece sobre una lectura GATT atrasada`() {
        val remitente = "invitado-local-emisor"
        val estados = mutableListOf<String?>()
        gestor.onEstadoMascotaRecibido = { id, estado, _ ->
            assertEquals(remitente, id)
            estados.add(estado)
        }
        val revision = System.currentTimeMillis()
        val vigente = EstadoPublicoMichi(revision, "En camino", revision + 3_600_000L)
        val lecturaGatt = requireNotNull(EstadoPublicoMichi.decodificarGatt(vigente.codificarGatt()))
        gestor.recibirEstadoMascotaAutenticado(remitente, lecturaGatt)
        gestor.recibirEstadoMascotaAutenticado(remitente, EstadoPublicoMichi(revision + 1, "", 0L))
        gestor.recibirEstadoMascotaAutenticado(remitente, lecturaGatt)
        assertEquals(listOf("En camino", null), estados)
    }

    @Test
    fun `ignora PUB_PERFIL aunque venga de una amistad`() = kotlinx.coroutines.runBlocking {
        val amigo = "invitado-local-emisor"
        GestorAmistades.agregarAmigo(amigo)
        gestor.conectarConMesh(messageRouter = router)
        withTimeout(2_000L) { router.entrantes.subscriptionCount.first { it > 0 } }

        val senalFoto = SenalLlamada(
            id = "sig-pub-1",
            tipo = "PUB_PERFIL",
            remitenteId = amigo,
            destinatarioId = null,
            payload = buildJsonObject {
                put("id", "pub-foto-42")
                put("autorNombre", "Emisor")
                put("tipo", "FOTO_MATRIX")
                put("contenido", "/data/user/0/otro/files/foto.jpg")
                put("fotoHash", "abc123hash")
                put("timestamp", System.currentTimeMillis().toString())
            }
        )
        router.entrantes.emit(
            PaqueteMesh(
                id = "pkt-pub-1",
                chatId = ProtocoloCanalesMesh.CANAL_SENALES_MESH,
                remitenteId = amigo,
                destinatarioId = null,
                contenido = "[SENAL:${Json.encodeToString(SenalLlamada.serializer(), senalFoto)}]",
                timestamp = System.currentTimeMillis()
            )
        )

        val otro = "invitado-local-otro"
        val solicitud = SenalLlamada(
            id = "sig-solicitud",
            tipo = "SOLICITUD_AMISTAD",
            remitenteId = otro,
            destinatarioId = "invitado-local-receptor",
            payload = buildJsonObject { put("remitenteNombre", "Otro") }
        )
        router.entrantes.emit(
            PaqueteMesh(
                id = "pkt-solicitud",
                chatId = ProtocoloCanalesMesh.CANAL_SENALES_MESH,
                remitenteId = otro,
                destinatarioId = "invitado-local-receptor",
                contenido = "[SENAL:${Json.encodeToString(SenalLlamada.serializer(), solicitud)}]"
            )
        )
        withTimeout(2_000L) { GestorAmistades.solicitudes.first { lista -> lista.any { it.remitenteId == otro } } }
        assertTrue(com.renea.arete_social.feature.auth.GestorPerfilEfemero.publicaciones.value.none {
            it.id == "pub-foto-42"
        })
    }

    @Test
    fun `solicitud de amistad repetida no vuelve a disparar notificacion`() = kotlinx.coroutines.runBlocking {
        gestor.conectarConMesh(messageRouter = router)
        withContext(Dispatchers.IO) { delay(50) }

        val senal = SenalLlamada(
            id = "sol-rep-1",
            tipo = "SOLICITUD_AMISTAD",
            remitenteId = "invitado-local-emisor",
            destinatarioId = "invitado-local-receptor",
            payload = buildJsonObject {
                put("remitenteNombre", "Emisor")
                put("remitenteFoto", "")
            }
        )
        val contenido = "[SENAL:${Json.encodeToString(SenalLlamada.serializer(), senal)}]"

        router.entrantes.emit(
            PaqueteMesh(
                id = "pkt-sol-rep-1",
                chatId = ProtocoloCanalesMesh.CANAL_SENALES_MESH,
                remitenteId = "invitado-local-emisor",
                destinatarioId = "invitado-local-receptor",
                contenido = contenido,
                timestamp = System.currentTimeMillis()
            )
        )

        withContext(Dispatchers.IO) {
            repeat(20) {
                if (gestor.notificacionActiva.value != null) return@withContext
                delay(25)
            }
        }
        assertTrue(gestor.notificacionActiva.value != null)
        gestor.descartarNotificacion()

        // Llega un segundo paquete con la misma solicitud de amistad (reintento u otro canal)
        val senal2 = senal.copy(id = "sol-rep-2")
        router.entrantes.emit(
            PaqueteMesh(
                id = "pkt-sol-rep-2",
                chatId = ProtocoloCanalesMesh.CANAL_SENALES_MESH,
                remitenteId = "invitado-local-emisor",
                destinatarioId = "invitado-local-receptor",
                contenido = "[SENAL:${Json.encodeToString(SenalLlamada.serializer(), senal2)}]",
                timestamp = System.currentTimeMillis()
            )
        )
        withContext(Dispatchers.IO) { delay(150) }
        assertEquals(null, gestor.notificacionActiva.value)
    }

    @Test
    fun `conectarConMesh no notifica mensajes regulares para evitar duplicar a RepositorioMensajesHibrido`() = kotlinx.coroutines.runBlocking {
        gestor.conectarConMesh(messageRouter = router)
        withContext(Dispatchers.IO) { delay(50) }

        router.entrantes.emit(
            PaqueteMesh(
                id = "pkt-chat-1",
                chatId = "local-dm-abc",
                remitenteId = "invitado-local-emisor",
                destinatarioId = "invitado-local-receptor",
                contenido = "Hola desde mesh",
                timestamp = System.currentTimeMillis()
            )
        )
        withContext(Dispatchers.IO) { delay(150) }
        assertEquals(null, gestor.notificacionActiva.value)
    }
}
