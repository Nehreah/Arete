package com.renea.arete_social.data.mesh

import com.renea.arete_social.data.crypto.EstadoVerificacionIdentidad
import com.renea.arete_social.data.crypto.GestorIdentidadEcdsa
import com.renea.arete_social.data.crypto.PinesIdentidad
import com.renea.arete_social.testutils.FakeSharedPreferences
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/**
 * Pruebas de caracterización del motor de enrutamiento Mesh ([MessageRouterMesh]).
 *
 * Valida:
 * 1. Deduplicación por ID único (evitar tormentas de retransmisión).
 * 2. Filtrado de eco propio recibido desde la red.
 * 3. Descarte de paquetes con estructura inválida (ID vacío, longitud desmedida, reloj desfasado).
 * 4. Descarte de paquetes con más de 24h de antigüedad (anti-replay persistente).
 * 5. Entrega local selectiva (mensajes dirigidos a mí o broadcast vs dirigidos a otros nodos).
 * 6. Decremento y corte de TTL (paquetes con TTL <= 1 no se retransmiten).
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MessageRouterMeshTest {

    private val miUsuarioId = "mi-usuario-id-123"

    private fun crearRouter(
        miId: String? = miUsuarioId,
        chatGrupalRestringido: suspend (String) -> Boolean = { false }
    ): MessageRouterMesh {
        // pinesIdentidad es ahora un parámetro requerido (no-nullable). Inyectamos
        // una instancia con FakeSharedPreferences para mantener los tests en JVM pura.
        return MessageRouterMesh(
            usuarioIdProveedor = { miId },
            gestorIdentidad = null, // Sin criptografía estricta: validamos solo ruteo
            pinesIdentidad = PinesIdentidad(prefsOverride = FakeSharedPreferences()),
            resolverClaveRemota = null,
            chatGrupalRestringido = chatGrupalRestringido
        )
    }

    @Test
    fun `un chat restringido no sale a la malla ni se convierte en historial`() = runTest {
        val chatRestringido = "comunidad-privada"
        val router = crearRouter(chatGrupalRestringido = { it == chatRestringido })
        val salientes = mutableListOf<PaqueteMesh>()
        val entrantes = mutableListOf<PaqueteMesh>()
        router.registrarPeer(crearPeerFake(onEnviar = { salientes.add(it) }))
        router.guardarDifusionLocal = { paquete, _ -> entrantes.add(paquete) }

        val propio = crearPaquete(chatId = chatRestringido, remitenteId = miUsuarioId)
        val ajeno = crearPaquete(chatId = chatRestringido)
        assertFalse(router.reenviarConConfirmacion(propio))
        router.enrutar(ajeno, origenMac = "AA:12")

        assertTrue(salientes.isEmpty())
        assertTrue(entrantes.isEmpty())
    }

    @Test
    fun `publicaciones legadas no se entregan ni se retransmiten`() = runTest {
        val router = crearRouter()
        val salientes = mutableListOf<PaqueteMesh>()
        val entrantes = mutableListOf<PaqueteMesh>()
        val guardados = mutableListOf<PaqueteMesh>()
        router.registrarPeer(crearPeerFake(onEnviar = { salientes.add(it) }))
        router.guardarDifusionLocal = { paquete, _ -> guardados.add(paquete) }
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entrantes.add(it) }
        }

        val contenidos = listOf("""{"type":"PUB_PERFIL"}""", """[SENAL:{"tipo":"PUB_PERFIL"}]""")
        for (contenido in contenidos) {
            val paquete = crearPaquete(chatId = ProtocoloCanalesMesh.CANAL_SENALES_MESH, contenido = contenido)
            router.enrutar(paquete, origenMac = "AA:12")
        }

        assertTrue(guardados.isEmpty())
        assertTrue(entrantes.isEmpty())
        assertTrue(salientes.isEmpty())
        job.cancel()
    }

    @Test
    fun `una difusion puede reintentar el guardado tras un fallo de disco`() = runTest {
        val router = crearRouter()
        val paquete = crearPaquete()
        var intentos = 0
        val entregados = mutableListOf<PaqueteMesh>()
        router.guardarDifusionLocal = { _, _ ->
            intentos++
            check(intentos > 1) { "Disco no disponible" }
        }
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }
        router.enrutar(paquete, origenMac = "AA:12")
        assertTrue(entregados.isEmpty())
        router.enrutar(paquete, origenMac = "AA:12")
        router.enrutar(paquete, origenMac = "AA:13")
        assertEquals(2, intentos)
        assertEquals(listOf(paquete), entregados)
        job.cancel()
    }

    private fun crearPaquete(
        id: String = UUID.randomUUID().toString(),
        chatId: String = "chat-general",
        remitenteId: String = "amigo-456",
        destinatarioId: String? = null,
        contenido: String = "Hola mesh",
        ttl: Int = 3,
        timestamp: Long = System.currentTimeMillis(),
        firma: String? = null,
        clavePublicaRemitente: String? = null
    ): PaqueteMesh {
        return PaqueteMesh(
            id = id,
            chatId = chatId,
            remitenteId = remitenteId,
            destinatarioId = destinatarioId,
            contenido = contenido,
            ttl = ttl,
            saltosRealizados = 0,
            timestamp = timestamp,
            firma = firma,
            clavePublicaRemitente = clavePublicaRemitente
        )
    }

    @Test
    fun `deduplicacion - mismo paquete recibido dos veces solo se entrega una vez`() = runTest {
        val router = crearRouter()
        val paquete = crearPaquete()
        val entregados = mutableListOf<PaqueteMesh>()

        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }

        router.enrutar(paquete, origenMac = "AA:BB:CC:DD:EE:01")
        router.enrutar(paquete, origenMac = "AA:BB:CC:DD:EE:02") // Mismo ID por otra ruta

        assertEquals("Solo debe emitirse una copia del paquete", 1, entregados.size)
        assertEquals(paquete.id, entregados[0].id)
        job.cancel()
    }

    @Test
    fun `relay confirma un directo solo despues de la ingesta y permite reintentar un fallo`() = runTest {
        val contacto = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val idContacto = "amigo-456"
        val clave = requireNotNull(contacto.obtenerClavePublicaBase64())
        val pines = PinesIdentidad(prefsOverride = FakeSharedPreferences()).apply {
            fijar(idContacto, clave, EstadoVerificacionIdentidad.VERIFICADO)
        }
        val router = crearRouterConCripto(
            gestorIdentidad = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences()),
            pinesIdentidad = pines,
            resolverClaveRemota = null
        )
        val original = crearPaquete(chatId = "local-dm-123", remitenteId = idContacto, destinatarioId = miUsuarioId)
        val firmado = original.copy(firma = contacto.firmar(original.datosFirmados()), clavePublicaRemitente = clave)
        var intentos = 0
        router.recibirDirecto = {
            assertEquals(firmado, it)
            ++intentos == 2
        }

        assertFalse(router.recibirDesdeRelay(firmado.copy(contenido = "firma inválida")))
        assertEquals(0, intentos)
        assertFalse(router.recibirDesdeRelay(firmado))
        assertTrue(router.recibirDesdeRelay(firmado))
        assertEquals(2, intentos)
    }

    @Test
    fun `la presencia entrante GATT se atribuye solo tras validar firma y destinatario`() = runTest {
        val contacto = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val idContacto = "amigo-456"
        val clave = requireNotNull(contacto.obtenerClavePublicaBase64())
        val router = crearRouterConCripto(
            gestorIdentidad = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences()),
            pinesIdentidad = PinesIdentidad(prefsOverride = FakeSharedPreferences())
        )
        val ping = crearPaquete(
            chatId = "DIRECTO", remitenteId = idContacto, destinatarioId = miUsuarioId,
            contenido = "[PING_DIRECTO:VISIBLE]", ttl = 1
        )
        val firmado = ping.copy(firma = contacto.firmar(ping.datosFirmados()), clavePublicaRemitente = clave)
        val enlace = "AA:BB:CC:DD:EE:01"

        assertFalse(router.verificarPresenciaGatt(firmado.copy(destinatarioId = "otra-sesion"), enlace))
        assertEquals(null, router.usuarioAutenticadoDe(enlace))
        assertTrue(router.verificarPresenciaGatt(firmado, enlace))
        assertEquals(idContacto, router.usuarioAutenticadoDe(enlace))
        assertFalse(router.verificarPresenciaGatt(firmado, enlace))
    }

    @Test
    fun `eco propio - paquete con mi propio remitenteId proveniente de la red es ignorado`() = runTest {
        val router = crearRouter()
        val paquetePropioEco = crearPaquete(remitenteId = miUsuarioId)
        val entregados = mutableListOf<PaqueteMesh>()

        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }

        router.enrutar(paquetePropioEco, origenMac = "AA:BB:CC:DD:EE:01")

        assertTrue("El eco de un paquete propio debe ser ignorado", entregados.isEmpty())
        job.cancel()
    }

    @Test
    fun `estructura valida - descarta paquetes con id vacio o demasiado largo`() = runTest {
        val router = crearRouter()
        val entregados = mutableListOf<PaqueteMesh>()

        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }

        val paqueteIdVacio = crearPaquete(id = "")
        val paqueteIdLargo = crearPaquete(id = "X".repeat(65))

        router.enrutar(paqueteIdVacio, origenMac = "AA:BB:CC:01")
        router.enrutar(paqueteIdLargo, origenMac = "AA:BB:CC:01")

        assertTrue("Paquetes con ID inválido deben ser descartados", entregados.isEmpty())
        job.cancel()
    }

    @Test
    fun `estructura valida - descarta paquetes con contenido que supera el maximo permitido`() = runTest {
        val router = crearRouter()
        val entregados = mutableListOf<PaqueteMesh>()

        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }

        val paqueteGigante = crearPaquete(contenido = "A".repeat(PaqueteMesh.MAX_CONTENIDO_MESH_CHARS + 1))
        router.enrutar(paqueteGigante, origenMac = "AA:BB:CC:01")

        assertTrue("Paquetes desproporcionados deben ser descartados", entregados.isEmpty())
        job.cancel()
    }

    @Test
    fun `estructura valida - descarta paquetes con timestamp muy adelantado en el futuro`() = runTest {
        val router = crearRouter()
        val entregados = mutableListOf<PaqueteMesh>()

        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }

        val timestampFuturo = System.currentTimeMillis() + PaqueteMesh.TOLERANCIA_FUTURO_MS + 60_000L
        val paqueteRelojFuturo = crearPaquete(timestamp = timestampFuturo)

        router.enrutar(paqueteRelojFuturo, origenMac = "AA:BB:CC:01")

        assertTrue("Paquetes del futuro fuera de tolerancia deben ser descartados", entregados.isEmpty())
        job.cancel()
    }

    @Test
    fun `las cargas LAN comparten presupuesto sin demorar un mensaje corto`() = runTest {
        val router = crearRouter()
        val salidas = mutableListOf<Pair<String, Long>>()
        router.registrarPeer(crearPeerFake(id = "wifi:vecina", usuario = "vecina") {
            salidas.add(it.id to testScheduler.currentTime)
        })
        val archivo = crearPaquete(
            id = "archivo", chatId = "${ProtocoloCanalesMesh.CANAL_ARCHIVOS_LAN_PREFIX}comunidad",
            contenido = "CHUNK_FILE_V2:prueba", destinatarioId = "vecina"
        )
        val foto = crearPaquete(
            id = "foto", chatId = ProtocoloCanalesMesh.CANAL_FOTOS_BITACORA_LAN,
            contenido = "[MEDIA_CHUNK:prueba]", destinatarioId = "vecina"
        )
        launch { router.enviarPorTransporte("vecina", archivo, setOf("wifi")) }
        launch { router.enviarPorTransporte("vecina", foto, setOf("wifi")) }
        testScheduler.runCurrent()
        assertTrue(router.enviarPorTransporte("vecina", crearPaquete(id = "mensaje", destinatarioId = "vecina")))
        assertEquals(listOf("mensaje" to 0L), salidas)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("mensaje" to 0L, "archivo" to 125L, "foto" to 250L), salidas)
    }

    @Test
    fun `las fotos de bitacora de mayor calidad solo salen y entran por LAN dirigida`() = runTest {
        val router = crearRouter()
        val salidas = mutableListOf<String>()
        val recibidos = mutableListOf<PaqueteMesh>()
        val escucha = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { recibidos.add(it) }
        }
        val canal = ProtocoloCanalesMesh.CANAL_FOTOS_BITACORA_LAN
        val salida = crearPaquete(chatId = canal, remitenteId = miUsuarioId, destinatarioId = "vecina", ttl = 1)
        router.registrarPeer(crearPeerFake(id = "ble:vecina", usuario = "vecina") { salidas += "ble" })
        assertFalse(router.enviarPorTransporte("vecina", salida))
        assertFalse(router.reenviarLocal(salida))
        router.registrarPeer(crearPeerFake(id = "wifi:vecina", usuario = "vecina") { salidas += "wifi" })
        assertTrue(router.enviarPorTransporte("vecina", salida))
        assertEquals(listOf("wifi"), salidas)

        val entrada = crearPaquete(chatId = canal, remitenteId = "vecina", destinatarioId = miUsuarioId, ttl = 1)
        router.enrutar(entrada, origenMac = "AA:BB:CC:01")
        router.enrutar(entrada.copy(destinatarioId = "tercera"), origenMac = "wifi:vecina")
        assertTrue(recibidos.isEmpty())
        router.enrutar(entrada, origenMac = "wifi:vecina")
        assertEquals(listOf(entrada), recibidos)
        escucha.cancel()
    }

    @Test
    fun `el desfase de reloj se admite en los canales de juego registrados y no en un canal parecido`() = runTest {
        val router = crearRouter()
        val entregados = mutableListOf<PaqueteMesh>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }
        val canales = listOf("miausnake-match", "ahorcado-match")
        val timestampFuturo = System.currentTimeMillis() + PaqueteMesh.TOLERANCIA_FUTURO_MS + 60_000L

        for (canal in canales + "ahorcado-match-otro") {
            router.enrutar(
                crearPaquete(chatId = canal, destinatarioId = miUsuarioId, ttl = 1, timestamp = timestampFuturo),
                origenMac = "AA:BB:CC:01"
            )
        }

        assertEquals(canales, entregados.map { it.chatId })
        assertTrue(canales.all(ProtocoloCanalesMesh::esCanalP2P))
        assertFalse(ProtocoloCanalesMesh.esCanalP2P("ahorcado-match-otro"))
        job.cancel()
    }

    @Test
    fun `anti-replay - descarta paquetes con timestamp mayor a 24 horas en el pasado`() = runTest {
        val router = crearRouter()
        val entregados = mutableListOf<PaqueteMesh>()

        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }

        // Simula un replay attack: paquete de hace 25 horas reinyectado en la red
        val timestampAntiguo = System.currentTimeMillis() - (25 * 3600 * 1000L)
        val paqueteAntiguo = crearPaquete(timestamp = timestampAntiguo)

        router.enrutar(paqueteAntiguo, origenMac = "AA:BB:CC:01")

        assertTrue(
            "Paquetes de más de 24h de antigüedad deben ser descartados (ventana anti-replay persistente)",
            entregados.isEmpty()
        )
        job.cancel()
    }

    @Test
    fun `entrega local - paquete broadcast o dirigido a mi se entrega en paquetesEntrantes`() = runTest {
        val router = crearRouter()
        val entregados = mutableListOf<PaqueteMesh>()

        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }

        val paqueteBroadcast = crearPaquete(destinatarioId = null)
        val paqueteParaMi = crearPaquete(destinatarioId = miUsuarioId)
        val paqueteParaOtro = crearPaquete(destinatarioId = "tercero-789")

        router.enrutar(paqueteBroadcast, origenMac = "AA:BB:CC:01")
        router.enrutar(paqueteParaMi, origenMac = "AA:BB:CC:02")
        router.enrutar(paqueteParaOtro, origenMac = "AA:BB:CC:03")

        assertEquals(2, entregados.size)
        assertTrue(entregados.any { it.id == paqueteBroadcast.id })
        assertTrue(entregados.any { it.id == paqueteParaMi.id })
        assertFalse(entregados.any { it.id == paqueteParaOtro.id })

        job.cancel()
    }

    private fun crearPeerFake(
        id: String = "peer-vecino-1",
        usuario: String = "usuario-$id",
        acepta: Boolean = true,
        onEnviar: (PaqueteMesh) -> Unit
    ): PeerConnection {
        return object : PeerConnection {
            override val dispositivo: Dispositivo = Dispositivo(
                id = id,
                nombre = id,
                señal = -50,
                ultimaConexion = System.currentTimeMillis(),
                usuarioId = usuario,
                distanciaMetros = 2.0,
                macAddress = id
            )
            override suspend fun conectar(): Boolean = true
            override suspend fun desconectar() {}
            override suspend fun enviar(paquete: PaqueteMesh): Boolean {
                onEnviar(paquete)
                return acepta
            }
            override fun observarPaquetes(): Flow<PaqueteMesh> = emptyFlow()
            override fun estaConectado(): Boolean = true
        }
    }

    @Test
    fun `envio dirigido agota rutas locales antes del relay y conserva el paquete`() = runTest {
        val router = crearRouter()
        val destino = "contacto"
        val enviados = mutableListOf<Pair<String, PaqueteMesh>>()
        router.registrarPeer(crearPeerFake("internet:relay", destino) { enviados.add("internet" to it) })
        router.registrarPeer(crearPeerFake("ble", destino, acepta = false) { enviados.add("ble" to it) })
        router.registrarPeer(crearPeerFake("wifi:local", destino, acepta = false) { enviados.add("wifi" to it) })
        val paquete = crearPaquete(remitenteId = miUsuarioId, destinatarioId = destino)

        assertFalse(router.enviarPorTransporte(destino, paquete, setOf("wifi", "ble")))
        assertEquals(listOf("wifi" to paquete, "ble" to paquete), enviados)
        enviados.clear()
        assertTrue(router.enviarPorTransporte(destino, paquete, canalesPermitidos = null))
        assertEquals(listOf("wifi" to paquete, "ble" to paquete, "internet" to paquete), enviados)
    }

    @Test
    fun `juego solo intenta las rutas locales autenticadas del destinatario`() = runTest {
        val router = crearRouter()
        val destino = "contacto"
        val enviados = mutableListOf<String>()
        router.registrarPeer(crearPeerFake("wifi:otro", "tercero") { enviados.add("tercero") })
        router.registrarPeer(crearPeerFake("internet:relay", destino) { enviados.add("relay") })
        router.registrarPeer(crearPeerFake("ble", destino) { enviados.add("ble") })
        val paquete = crearPaquete(
            chatId = ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH,
            remitenteId = miUsuarioId,
            destinatarioId = destino,
            ttl = 1
        )

        assertFalse(router.enviarPorTransporte(destino, paquete))
        assertFalse(router.reenviarLocal(paquete))
        assertFalse(router.reenviarConConfirmacion(paquete))
        assertTrue(enviados.isEmpty())

        assertTrue(router.registrarSesionGattAutenticada("ble", destino, "clave"))
        assertTrue(router.enviarPorTransporte(destino, paquete))
        assertEquals(listOf("ble"), enviados)
        enviados.clear()

        router.registrarPeer(crearPeerFake("wifi:destino", destino, acepta = false) { enviados.add("wifi") })
        assertTrue(router.enviarPorTransporte(destino, paquete))
        assertEquals(listOf("wifi", "ble"), enviados)
    }

    @Test
    fun `reemplazar una ruta wifi avisa incluso si no cambia el numero de pares`() = runTest {
        val router = crearRouter()
        val rutas = mutableListOf<MessageRouterMesh.RutaLocalDisponible>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.rutasLocalesDisponibles.collect { rutas.add(it) }
        }
        val peerWifi = crearPeerFake("wifi:contacto", "contacto") {}
        router.registrarPeer(peerWifi)
        router.registrarPeer(peerWifi)
        router.registrarPeer(crearPeerFake("wifi:contacto", "contacto") {})
        assertEquals(1, router.peersConectados.value)
        router.registrarPeer(crearPeerFake("internet:relay", "contacto") {})
        router.registrarPeer(crearPeerFake("ble", "contacto") {})
        val rutaWifi = MessageRouterMesh.RutaLocalDisponible(miUsuarioId, "contacto", "wifi")
        assertEquals(listOf(rutaWifi, rutaWifi), rutas)
        job.cancel()
    }

    @Test
    fun `retransmision - paquete con ttl mayor a 1 se retransmite decrementando ttl`() = runTest {
        val router = crearRouter()
        val paquetesEnviadosAPeer = mutableListOf<PaqueteMesh>()

        val peerFake = crearPeerFake { paquetesEnviadosAPeer.add(it) }

        router.registrarPeer(peerFake)
        val paquete = crearPaquete(ttl = 3, destinatarioId = "tercero-789")

        router.enrutar(paquete, origenMac = "origen-mac-0")

        assertEquals("Debe retransmitirse al peer vecino", 1, paquetesEnviadosAPeer.size)
        val retransmitido = paquetesEnviadosAPeer[0]
        assertEquals("TTL debe decrementar en 1", 2, retransmitido.ttl)
        assertEquals("Saltos debe incrementar en 1", 1, retransmitido.saltosRealizados)
    }

    @Test
    fun `retransmision - paquete con ttl igual a 1 no se retransmite`() = runTest {
        val router = crearRouter()
        val paquetesEnviadosAPeer = mutableListOf<PaqueteMesh>()

        val peerFake = crearPeerFake { paquetesEnviadosAPeer.add(it) }

        router.registrarPeer(peerFake)
        val paqueteAgotado = crearPaquete(ttl = 1, destinatarioId = "tercero-789")

        router.enrutar(paqueteAgotado, origenMac = "origen-mac-0")

        assertTrue("Paquete con TTL agotado no debe retransmitirse", paquetesEnviadosAPeer.isEmpty())
    }

    private fun crearRouterConCripto(
        miId: String? = miUsuarioId,
        gestorIdentidad: GestorIdentidadEcdsa,
        pinesIdentidad: PinesIdentidad,
        resolverClaveRemota: ((String) -> String?)? = null
    ): MessageRouterMesh {
        return MessageRouterMesh(
            usuarioIdProveedor = { miId },
            gestorIdentidad = gestorIdentidad,
            pinesIdentidad = pinesIdentidad,
            resolverClaveRemota = resolverClaveRemota
        )
    }

    @Test
    fun `seguridad - paquete ajeno sin firma valida es descartado`() = runTest {
        val gestorPropio = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val pines = PinesIdentidad(prefsOverride = FakeSharedPreferences())
        val router = crearRouterConCripto(
            gestorIdentidad = gestorPropio,
            pinesIdentidad = pines
        )

        val entregados = mutableListOf<PaqueteMesh>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }

        // Paquete ajeno con firma basura
        val paqueteFalso = crearPaquete(
            remitenteId = "atacante-1",
            firma = "firma_invalida_totalmente",
            clavePublicaRemitente = "clave_invalida"
        )

        router.enrutar(paqueteFalso, origenMac = "AA:BB:CC:01")

        assertTrue("Paquete ajeno con firma inválida debe ser descartado", entregados.isEmpty())
        job.cancel()
    }

    @Test
    fun `H-06 TOFU - paquete con clave discordante es descartado sin degradar ni envenenar pin existente`() = runTest {
        val gestorPropio = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val gestorAmigo = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val gestorAtacante = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())

        val claveAmigo = gestorAmigo.obtenerClavePublicaBase64()!!
        val claveAtacante = gestorAtacante.obtenerClavePublicaBase64()!!

        val pines = PinesIdentidad(prefsOverride = FakeSharedPreferences())
        val amigoId = "amigo-456"

        // El amigo ya tiene un pin VERIFICADO
        pines.fijar(amigoId, claveAmigo, EstadoVerificacionIdentidad.VERIFICADO)

        val router = crearRouterConCripto(
            gestorIdentidad = gestorPropio,
            pinesIdentidad = pines,
            resolverClaveRemota = { id -> if (id == amigoId) claveAmigo else null }
        )

        val entregados = mutableListOf<PaqueteMesh>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }

        // El atacante crea un paquete suplantando a amigo-456 con su propia clave privada y pública
        val paqueteBase = crearPaquete(remitenteId = amigoId)
        val firmaAtacante = gestorAtacante.firmar(paqueteBase.datosFirmados())!!
        val paqueteAtacante = paqueteBase.copy(
            firma = firmaAtacante,
            clavePublicaRemitente = claveAtacante
        )

        router.enrutar(paqueteAtacante, origenMac = "AA:BB:CC:01")

        assertTrue("El paquete con clave discordante debe ser descartado", entregados.isEmpty())
        assertEquals("El pin del amigo no debe ser envenenado por el atacante", claveAmigo, pines.obtener(amigoId))
        assertEquals(
            "El estado de verificación debe mantenerse VERIFICADO sin degradación",
            EstadoVerificacionIdentidad.VERIFICADO,
            pines.obtenerEstado(amigoId)
        )

        // Ahora el amigo legítimo envía un paquete
        val paqueteLegitimoBase = crearPaquete(remitenteId = amigoId)
        val firmaLegitima = gestorAmigo.firmar(paqueteLegitimoBase.datosFirmados())!!
        val paqueteLegitimo = paqueteLegitimoBase.copy(
            firma = firmaLegitima,
            clavePublicaRemitente = claveAmigo
        )

        router.enrutar(paqueteLegitimo, origenMac = "AA:BB:CC:02")

        assertEquals("El paquete legítimo debe ser entregado", 1, entregados.size)
        assertEquals(paqueteLegitimo.id, entregados[0].id)

        job.cancel()
    }

    @Test
    fun `S-02 TOFU - paquete con clave discordante en identidad NO_VERIFICADO es rechazado y no sobreescribe el pin`() = runTest {
        val gestorPropio = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val gestorAmigo = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val gestorAtacante = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())

        val claveAmigo = gestorAmigo.obtenerClavePublicaBase64()!!
        val claveAtacante = gestorAtacante.obtenerClavePublicaBase64()!!

        val pines = PinesIdentidad(prefsOverride = FakeSharedPreferences())
        val amigoId = "amigo-local-999"

        // Amigo local en modo descentralizado (NO_VERIFICADO)
        pines.fijar(amigoId, claveAmigo, EstadoVerificacionIdentidad.NO_VERIFICADO)

        val router = crearRouterConCripto(
            gestorIdentidad = gestorPropio,
            pinesIdentidad = pines,
            resolverClaveRemota = null
        )

        val entregados = mutableListOf<PaqueteMesh>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }

        // Atacante intenta suplantar al amigo local usando una clave diferente
        val paqueteBase = crearPaquete(remitenteId = amigoId)
        val firmaAtacante = gestorAtacante.firmar(paqueteBase.datosFirmados())!!
        val paqueteAtacante = paqueteBase.copy(
            firma = firmaAtacante,
            clavePublicaRemitente = claveAtacante
        )

        router.enrutar(paqueteAtacante, origenMac = "AA:BB:CC:99")

        assertTrue("El paquete atacante con clave cambiada debe ser descartado", entregados.isEmpty())
        assertEquals("El pin original del amigo NO debe ser sobreescrito", claveAmigo, pines.obtener(amigoId))
        assertEquals(
            "El estado de la identidad debe marcarse como ALERTA_CONFLICTO",
            EstadoVerificacionIdentidad.ALERTA_CONFLICTO,
            pines.obtenerEstado(amigoId)
        )
        assertTrue("El router debe registrar la alerta TOFU activa", router.tieneAlertaTofu(amigoId))

        job.cancel()
    }

    @Test
    fun `H-06 TOFU - primer contacto en conflicto directo con resolutor remoto fija clave oficial remota y rechaza atacante`() = runTest {
        val gestorPropio = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val gestorAmigo = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val gestorAtacante = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())

        val claveAmigo = gestorAmigo.obtenerClavePublicaBase64()!!
        val claveAtacante = gestorAtacante.obtenerClavePublicaBase64()!!

        val pines = PinesIdentidad(prefsOverride = FakeSharedPreferences())
        val nuevoContactoId = "nuevo-contacto-777"

        // El resolutor conoce la clave oficial del nuevo contacto
        val router = crearRouterConCripto(
            gestorIdentidad = gestorPropio,
            pinesIdentidad = pines,
            resolverClaveRemota = { id -> if (id == nuevoContactoId) claveAmigo else null }
        )

        val entregados = mutableListOf<PaqueteMesh>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            router.todosLosPaquetesEntrantes().collect { entregados.add(it) }
        }

        // Atacante intenta primer contacto malicioso
        val paqueteBase = crearPaquete(remitenteId = nuevoContactoId)
        val firmaAtacante = gestorAtacante.firmar(paqueteBase.datosFirmados())!!
        val paqueteAtacante = paqueteBase.copy(
            firma = firmaAtacante,
            clavePublicaRemitente = claveAtacante
        )

        router.enrutar(paqueteAtacante, origenMac = "AA:BB:CC:01")

        assertTrue("Paquete de primer contacto ilegítimo debe ser descartado", entregados.isEmpty())
        assertEquals(
            "Se debe haber fijado la clave remota oficial, NO la del atacante",
            claveAmigo,
            pines.obtener(nuevoContactoId)
        )

        job.cancel()
    }

    @Test
    fun `enviarADestino respeta feature flag y entrega unicamente al peer registrado`() = runTest {
        val router = crearRouter()
        val paquetesDestino = mutableListOf<PaqueteMesh>()
        val paquetesOtro = mutableListOf<PaqueteMesh>()
        val peerDestino = crearPeerFake("peer-destino-mac") { paquetesDestino.add(it) }
        val peerOtro = crearPeerFake("peer-otro-mac") { paquetesOtro.add(it) }
        router.registrarPeer(peerDestino)
        router.registrarPeer(peerOtro)

        val paquete = crearPaquete(destinatarioId = "peer-destino-mac", ttl = 1)

        // 1. Con flag inactivo: debe retornar false (no envía dirigido)
        com.renea.arete_social.domain.model.FeatureFlags.SYNC_ENVIO_DIRIGIDO = false
        val enviadoSinFlag = router.enviarADestino("peer-destino-mac", paquete)
        assertFalse(enviadoSinFlag)
        assertTrue(paquetesDestino.isEmpty())

        // 2. Con flag activo: entrega unicamente a peerDestino
        com.renea.arete_social.domain.model.FeatureFlags.SYNC_ENVIO_DIRIGIDO = true
        try {
            val enviadoConFlag = router.enviarADestino("peer-destino-mac", paquete)
            assertTrue(enviadoConFlag)
            assertEquals(1, paquetesDestino.size)
            assertEquals(paquete.id, paquetesDestino.first().id)
            assertTrue(paquetesOtro.isEmpty())
        } finally {
            com.renea.arete_social.domain.model.FeatureFlags.SYNC_ENVIO_DIRIGIDO = false
        }
    }

    @Test
    fun `reiniciar limpia peers conectados y claves sospechosas`() = runTest {
        val gestorPropio = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val gestorAmigo = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val gestorAtacante = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val pines = PinesIdentidad(prefsOverride = FakeSharedPreferences())
        pines.fijar("amigo-rotacion", gestorAmigo.obtenerClavePublicaBase64()!!, EstadoVerificacionIdentidad.VERIFICADO)

        val router = MessageRouterMesh(
            usuarioIdProveedor = { miUsuarioId },
            gestorIdentidad = gestorPropio,
            pinesIdentidad = pines,
            resolverClaveRemota = null
        )
        router.registrarPeer(crearPeerFake("peer-1") {})
        assertEquals(1, router.peersConectados.value)

        // Provocar clave sospechosa
        val pBase = crearPaquete(remitenteId = "amigo-rotacion")
        val pAtacante = pBase.copy(
            firma = gestorAtacante.firmar(pBase.datosFirmados()),
            clavePublicaRemitente = gestorAtacante.obtenerClavePublicaBase64()
        )
        router.enrutar(pAtacante, origenMac = "AA:BB:CC:02")
        assertTrue(router.tieneAlertaTofu("amigo-rotacion"))

        router.reiniciar()
        assertEquals(0, router.peersConectados.value)
        assertFalse(router.tieneAlertaTofu("amigo-rotacion"))
    }

    @Test
    fun `gestorIdentidadEcdsa cambiarUsuario null descarga las claves de memoria`() {
        val gestor = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        gestor.cambiarUsuario("usuario-sesion-1")
        assertTrue(gestor.estaDisponible())

        gestor.cambiarUsuario(null)
        assertFalse(gestor.estaDisponible())
    }

    @Test
    fun `paquetes rapidos de Miau Snake usan HMAC1 de sesion ECDH y rechazan manipulacion`() = runTest {
        val gestorA = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val gestorB = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val gestorMal = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())

        val pinesA = PinesIdentidad(prefsOverride = FakeSharedPreferences())
        val pinesB = PinesIdentidad(prefsOverride = FakeSharedPreferences())
        pinesA.fijar("user-b", gestorB.obtenerClavePublicaBase64()!!, EstadoVerificacionIdentidad.VERIFICADO)
        pinesB.fijar("user-a", gestorA.obtenerClavePublicaBase64()!!, EstadoVerificacionIdentidad.VERIFICADO)

        val routerA = MessageRouterMesh(
            usuarioIdProveedor = { "user-a" },
            gestorIdentidad = gestorA,
            pinesIdentidad = pinesA
        )
        val routerB = MessageRouterMesh(
            usuarioIdProveedor = { "user-b" },
            gestorIdentidad = gestorB,
            pinesIdentidad = pinesB
        )

        val crudo = PaqueteMesh(
            id = "turn-1",
            chatId = com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH,
            remitenteId = "user-a",
            destinatarioId = "user-b",
            contenido = "MSM1|miausnake|s1|user-a|m1|1|1000|LT|U",
            ttl = 1,
            timestamp = System.currentTimeMillis()
        )
        val firmado = routerA.firmarPaquete(crudo)
        assertTrue(firmado.firma?.startsWith("HMAC1:") == true)
        assertEquals("hmac1", firmado.clavePublicaRemitente)

        val recibidos = mutableListOf<PaqueteMesh>()
        val job = launch { routerB.todosLosPaquetesEntrantes().collect { recibidos.add(it) } }
        testScheduler.runCurrent()

        routerB.enrutar(firmado, origenMac = "AA:BB:CC:11")
        testScheduler.runCurrent()
        assertEquals(1, recibidos.size)

        // Paquete manipulado debe rechazarse
        val manipulado = firmado.copy(contenido = "MSM1|miausnake|s1|user-a|m1|1|1000|LT|D")
        routerB.enrutar(manipulado, origenMac = "AA:BB:CC:11")
        testScheduler.runCurrent()
        assertEquals(1, recibidos.size)

        // HMAC firmado por otra clave tampoco entra
        val hmacFalso = gestorMal.autenticarHmac(crudo.datosFirmados(), gestorB.obtenerClavePublicaBase64()!!)
        routerB.enrutar(firmado.copy(id = "turn-2", firma = hmacFalso), origenMac = "AA:BB:CC:12")
        testScheduler.runCurrent()
        assertEquals(1, recibidos.size)

        // Ráfaga sostenida de snapshots y giros (>35 paquetes seguidos) no debe ser descartada por rate-limit
        repeat(45) { i ->
            val rawSnap = PaqueteMesh(
                id = "snap-$i",
                chatId = com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH,
                remitenteId = "user-a",
                destinatarioId = "user-b",
                contenido = "MSM1|miausnake|s1|user-a|s$i|$i|1000|LS|R;100;1,1",
                ttl = 1,
                timestamp = System.currentTimeMillis()
            )
            routerB.enrutar(routerA.firmarPaquete(rawSnap), origenMac = "AA:BB:CC:11")
        }
        testScheduler.runCurrent()
        assertEquals(46, recibidos.size)

        job.cancel()
    }
}
