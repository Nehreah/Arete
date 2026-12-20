package com.renea.arete_social.feature.encuentros

import com.renea.arete_social.data.local.encuentros.RepositorioEncuentrosLocal
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.EncuentroRemoto
import com.renea.arete_social.domain.model.EstadoEncuentro
import com.renea.arete_social.domain.model.ModoRuta
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.domain.model.RutaEncuentro
import com.renea.arete_social.domain.model.SolicitudEncuentro
import com.renea.arete_social.domain.model.Ubicacion
import com.renea.arete_social.domain.repository.RepositorioEncuentros
import com.renea.arete_social.domain.ruta.CalculadorRuta
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// ── Fakes mínimos: no llaman a red ni Android ──────────────────────────

private object FakeRepo : RepositorioEncuentros {
    override suspend fun solicitar(amigoId: String, encuentroId: String) = Unit
    override suspend fun responder(encuentroId: String, acepta: Boolean) = EstadoEncuentro.ACTIVO
    override suspend fun terminar(encuentroId: String) = Unit
    override suspend fun publicarUbicacion(encuentroId: String, ubicacion: Ubicacion) = Unit
    override suspend fun obtenerAbiertos(): List<EncuentroRemoto> = emptyList()
    override suspend fun obtener(encuentroId: String): EncuentroRemoto? = null
    override suspend fun ubicacionDe(encuentroId: String, usuarioId: String): Ubicacion? = null
}

private object FakeCalculador : CalculadorRuta {
    override suspend fun calcular(origen: Ubicacion, destino: Ubicacion, modo: ModoRuta) =
        RutaEncuentro(puntos = listOf(origen, destino), distanciaMetros = 0.0, porCalles = false)
}

class GestorEncuentrosTest {

    @Before
    fun setUp() {
        GestorEncuentros.detener()
        GestorEncuentros.terminarEncuentro()
        // Iniciar con dependencias mínimas (sin router ni red real)
        GestorEncuentros.iniciar(
            repositorio = FakeRepo,
            calculador = FakeCalculador,
            miId = "yo-123",
            nombreDe = { null }
        )
    }

    @After
    fun tearDown() {
        GestorEncuentros.terminarEncuentro()
        GestorEncuentros.detener()
        GestorEncuentros.timeoutConfirmacionMs = 12_000L
        GestorEncuentros.reintentoRespuestaMs = 3_500L
    }

    @Test
    fun `la invitacion conserva su id al reintentar tras recuperar el enlace local`() = runBlocking {
        val amigo = "amistad-ble"
        val salientes = Channel<PaqueteMesh>(Channel.UNLIMITED)
        val enlaceDisponible = CompletableDeferred<Boolean>()
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns MutableSharedFlow()
        coEvery { router.enviarPorTransporte(amigo, any(), setOf("ble", "wifi")) } coAnswers {
            val disponible = enlaceDisponible.isCompleted
            salientes.send(secondArg())
            disponible
        }
        GestorEncuentros.detener()
        GestorEncuentros.iniciar(
            FakeRepo, FakeCalculador, "yo-ble", { null }, router,
            recuperarEnlaceLocal = { destino ->
                assertEquals(amigo, destino)
                enlaceDisponible.await()
            }
        )

        withTimeout(5_000L) {
            GestorEncuentros.solicitarEncuentro(amigo, "Amistad")
            val primerIntento = salientes.receive()
            assertEquals(EstadoEncuentro.PENDIENTE, GestorEncuentros.sesionActiva.value?.estado)
            enlaceDisponible.complete(true)
            val reintento = salientes.receive()
            fun idEncuentro(paquete: PaqueteMesh) = Json.parseToJsonElement(paquete.contenido)
                .jsonObject.getValue("encuentroId").jsonPrimitive.content
            assertEquals(idEncuentro(primerIntento), idEncuentro(reintento))
            assertEquals(idEncuentro(reintento), GestorEncuentros.sesionActiva.value?.id)
        }
    }

    @Test
    fun `se acepta una invitacion con desfase de reloj breve y se descarta una caducada`() = runBlocking {
        val yo = "yo-reloj"
        val amigo = "amistad-reloj"
        val entrantes = MutableSharedFlow<PaqueteMesh>()
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns entrantes
        GestorEncuentros.detener()
        GestorEncuentros.iniciar(FakeRepo, FakeCalculador, yo, { null }, router)

        fun invitacion(id: String, desfaseMs: Long) =
            paqueteEncuentro("ENCUENTRO_SOLICITUD", id, amigo, yo).copy(contenido = buildJsonObject {
                put("type", "ENCUENTRO_SOLICITUD")
                put("encuentroId", id)
                put("remitenteId", amigo)
                put("targetId", yo)
                put("timestamp", System.currentTimeMillis() + desfaseMs)
            }.toString())

        withTimeout(5_000L) {
            entrantes.subscriptionCount.first { it > 0 }
            entrantes.emit(invitacion("caducada", -125_000L))
            entrantes.emit(invitacion("demasiado-adelantada", 60_000L))
            entrantes.emit(invitacion("vigente", 10_000L))
            val recibidas = GestorEncuentros.solicitudesRecibidas.first { it.isNotEmpty() }
            assertEquals(listOf("vigente"), recibidas.map { it.id })
        }
    }

    @Test
    fun `cancelar mientras se envia la confirmacion no reactiva el encuentro`() = runBlocking {
        val yo = "solicitante"
        val amigo = "invitado"
        val entrantes = MutableSharedFlow<PaqueteMesh>()
        val idEnviado = CompletableDeferred<String>()
        val confirmando = CompletableDeferred<Unit>()
        val permitirConfirmacion = CompletableDeferred<Unit>()
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns entrantes
        coEvery { router.enviarPorTransporte(amigo, any(), setOf("ble", "wifi")) } coAnswers {
            val cuerpo = Json.parseToJsonElement(secondArg<PaqueteMesh>().contenido).jsonObject
            when (cuerpo.getValue("type").jsonPrimitive.content) {
                "ENCUENTRO_SOLICITUD" -> idEnviado.complete(cuerpo.getValue("encuentroId").jsonPrimitive.content)
                "ENCUENTRO_CONFIRMACION" -> {
                    confirmando.complete(Unit)
                    permitirConfirmacion.await()
                }
            }
            true
        }
        GestorEncuentros.detener()
        GestorEncuentros.iniciar(FakeRepo, FakeCalculador, yo, { null }, router)
        GestorEncuentros.actualizarMiUbicacion(Ubicacion(4.60, -74.07))

        withTimeout(5_000L) {
            entrantes.subscriptionCount.first { it > 0 }
            GestorEncuentros.solicitarEncuentro(amigo, "Amistad")
            val id = idEnviado.await()
            val respuesta = paqueteEncuentro("ENCUENTRO_RESPUESTA", id, amigo, yo)
            entrantes.emit(respuesta)
            confirmando.await()
            GestorEncuentros.terminarEncuentro()
            permitirConfirmacion.complete(Unit)
            // El flujo sin búfer solo recibe el siguiente paquete al acabar el anterior.
            entrantes.emit(respuesta.copy(id = "respuesta-repetida"))
            assertNull(GestorEncuentros.sesionActiva.value)
        }
    }

    @Test
    fun `solo el solicitante puede retirar la invitacion pendiente y esta no reaparece`() = runBlocking {
        val yo = "invitado"
        val amigo = "solicitante"
        val id = "encuentro-retirado"
        val entrantes = MutableSharedFlow<PaqueteMesh>()
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns entrantes
        GestorEncuentros.detener()
        GestorEncuentros.iniciar(FakeRepo, FakeCalculador, yo, { null }, router)

        withTimeout(5_000L) {
            entrantes.subscriptionCount.first { it > 0 }
            val invitacion = paqueteEncuentro("ENCUENTRO_SOLICITUD", id, amigo, yo)
            entrantes.emit(invitacion)
            GestorEncuentros.solicitudesRecibidas.first { it.singleOrNull()?.id == id }

            entrantes.emit(paqueteEncuentro("ENCUENTRO_TERMINAR", id, "otra-persona", yo))
            entrantes.emit(invitacion.copy(id = "invitacion-repetida"))
            assertEquals(id, GestorEncuentros.solicitudesRecibidas.value.single().id)

            entrantes.emit(paqueteEncuentro("ENCUENTRO_TERMINAR", id, amigo, yo))
            GestorEncuentros.solicitudesRecibidas.first { it.isEmpty() }
            entrantes.emit(invitacion.copy(id = "invitacion-tardia"))
            entrantes.emit(invitacion.copy(id = "invitacion-tardia-repetida"))
            assertTrue(GestorEncuentros.solicitudesRecibidas.value.isEmpty())
            assertNull(GestorEncuentros.sesionActiva.value)
        }
    }

    private fun paqueteEncuentro(tipo: String, id: String, remitente: String, destino: String): PaqueteMesh =
        PaqueteMesh(
            id = "$tipo-$remitente",
            chatId = ProtocoloCanalesMesh.CANAL_ENCUENTROS_MESH,
            remitenteId = remitente,
            destinatarioId = destino,
            contenido = buildJsonObject {
                put("type", tipo)
                put("encuentroId", id)
                put("remitenteId", remitente)
                put("targetId", destino)
                put("timestamp", System.currentTimeMillis())
                if (tipo == "ENCUENTRO_RESPUESTA") put("acepta", true)
            }.toString()
        )

    @Test
    fun `aceptar el id de la invitacion permite compartir coordenadas y calcular la ruta`() = runBlocking {
        val yo = "solicitante"
        val amigo = "invitado"
        val repositorio = RepositorioEncuentrosLocal { yo }
        val entrantes = MutableSharedFlow<PaqueteMesh>()
        val salientes = Channel<PaqueteMesh>(Channel.UNLIMITED)
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns entrantes
        coEvery { router.enviarPorTransporte(amigo, any(), setOf("ble", "wifi")) } coAnswers {
            salientes.send(secondArg())
            true
        }
        GestorEncuentros.detener()
        GestorEncuentros.iniciar(repositorio, FakeCalculador, yo, { null }, router)
        val origen = Ubicacion(4.5981, -74.076)
        GestorEncuentros.actualizarMiUbicacion(origen)

        withTimeout(5_000L) {
            entrantes.subscriptionCount.first { it > 0 }
            GestorEncuentros.solicitarEncuentro(amigo, "Ana")
            val invitacion = salientes.receive()
            val id = Json.parseToJsonElement(invitacion.contenido).jsonObject
                .getValue("encuentroId").jsonPrimitive.content
            assertEquals(id, repositorio.obtenerAbiertos().single().id)
            assertEquals(id, GestorEncuentros.sesionActiva.value?.id)
            assertNull(GestorEncuentros.sesionActiva.value?.ruta)

            entrantes.emit(invitacion.copy(
                id = "aceptacion",
                remitenteId = amigo,
                destinatarioId = yo,
                contenido = buildJsonObject {
                    put("type", "ENCUENTRO_RESPUESTA")
                    put("encuentroId", id)
                    put("remitenteId", amigo)
                    put("targetId", yo)
                    put("acepta", true)
                }.toString()
            ))
            val confirmacion = Json.parseToJsonElement(salientes.receive().contenido).jsonObject
            assertEquals("ENCUENTRO_CONFIRMACION", confirmacion.getValue("type").jsonPrimitive.content)
            assertEquals(id, confirmacion.getValue("encuentroId").jsonPrimitive.content)
            val ubicacionPropia = Json.parseToJsonElement(salientes.receive().contenido).jsonObject
            assertEquals("ENCUENTRO_UBICACION", ubicacionPropia.getValue("type").jsonPrimitive.content)
            assertEquals(id, ubicacionPropia.getValue("encuentroId").jsonPrimitive.content)

            entrantes.emit(invitacion.copy(
                id = "ubicacion",
                remitenteId = amigo,
                destinatarioId = yo,
                contenido = buildJsonObject {
                    put("type", "ENCUENTRO_UBICACION")
                    put("encuentroId", id)
                    put("remitenteId", amigo)
                    put("targetId", yo)
                    put("lat", 4.6158)
                    put("lon", -74.0688)
                }.toString()
            ))
            val sesion = GestorEncuentros.sesionActiva.first { it?.ruta != null }!!
            val puntos = requireNotNull(sesion.ruta).puntos
            assertEquals(EstadoEncuentro.ACTIVO, repositorio.obtener(id)?.estado)
            assertEquals(EstadoEncuentro.ACTIVO, sesion.estado)
            assertEquals(origen, puntos.first())
            assertEquals(4.6158, puntos.last().latitud, 0.0001)
            assertEquals(-74.0688, puntos.last().longitud, 0.0001)
        }
    }

    @Test
    fun `solicitarEncuentro establece sesion pendiente con datos del amigo`() {
        assertNull(GestorEncuentros.sesionActiva.value)

        GestorEncuentros.solicitarEncuentro(
            amigoId = "amigo-123",
            amigoNombre = "Carlos"
        )

        val sesion = GestorEncuentros.sesionActiva.value
        assertNotNull(sesion)
        assertEquals("amigo-123", sesion?.amigoId)
        assertEquals("Carlos", sesion?.amigoNombre)
        // La nueva API crea la sesión como PENDIENTE (el amigo aún no aceptó)
        assertEquals(EstadoEncuentro.PENDIENTE, sesion?.estado)
        assertEquals(ModoRuta.WALKING, sesion?.modo)
        assertTrue("soySolicitante debe ser true", sesion?.soySolicitante == true)
    }

    @Test
    fun `alternarModoRuta cicla correctamente entre modos de transporte`() {
        GestorEncuentros.solicitarEncuentro("amigo-1", "Ana")

        assertEquals(ModoRuta.WALKING, GestorEncuentros.sesionActiva.value?.modo)

        GestorEncuentros.alternarModoRuta()
        assertEquals(ModoRuta.BICYCLING, GestorEncuentros.sesionActiva.value?.modo)

        GestorEncuentros.alternarModoRuta()
        assertEquals(ModoRuta.DRIVING, GestorEncuentros.sesionActiva.value?.modo)

        GestorEncuentros.alternarModoRuta()
        assertEquals(ModoRuta.WALKING, GestorEncuentros.sesionActiva.value?.modo)
    }

    @Test
    fun `terminarEncuentro limpia la sesion activa`() {
        GestorEncuentros.solicitarEncuentro("amigo-2", "Beatriz")
        assertNotNull(GestorEncuentros.sesionActiva.value)

        GestorEncuentros.terminarEncuentro()
        assertNull(GestorEncuentros.sesionActiva.value)
    }

    @Test
    fun `calcularDistanciaMetros devuelve distancia haversine correcta`() {
        // Coordenadas conocidas: Bogotá Plaza de Bolívar (4.5981, -74.0760) a Museo Nacional (4.6158, -74.0688)
        // Distancia aproximada en línea recta: ~2.1 km (2100 m)
        val plazaBolivar = Ubicacion(4.5981, -74.0760, 0L)
        val museoNacional = Ubicacion(4.6158, -74.0688, 0L)

        val distancia = GestorEncuentros.calcularDistanciaMetros(plazaBolivar, museoNacional)

        // Verificamos que esté entre 2000m y 2200m
        assertTrue("La distancia debe ser cercana a 2.1 km pero fue $distancia", distancia in 2000.0..2200.0)
    }

    @Test
    fun `calcularTiempoEstimadoMinutos calcula tiempos coherentes por modo`() {
        val distancia = 2100.0 // ~2.1 km

        val tiempoPie = GestorEncuentros.calcularTiempoEstimadoMinutos(distancia, ModoRuta.WALKING)
        val tiempoBici = GestorEncuentros.calcularTiempoEstimadoMinutos(distancia, ModoRuta.BICYCLING)
        val tiempoAuto = GestorEncuentros.calcularTiempoEstimadoMinutos(distancia, ModoRuta.DRIVING)

        // A pie: ~2100 / 1.4 = 1500 seg = 25 min
        assertEquals(25, tiempoPie)
        // En bici: ~2100 / 4.5 = 466 seg = ~7 min
        assertEquals(7, tiempoBici)
        // En auto: ~2100 / 8.5 = 247 seg = ~4 min
        assertEquals(4, tiempoAuto)
    }

    @Test
    fun `interpolarPuntos devuelve lista de puntos incluyendo extremos`() {
        val origen = Ubicacion(4.0, -74.0, 0L)
        val destino = Ubicacion(5.0, -73.0, 0L)

        val puntos = GestorEncuentros.interpolarPuntos(origen, destino, pasos = 4)

        assertEquals(5, puntos.size)
        assertEquals(4.0, puntos.first().latitud, 0.0001)
        assertEquals(5.0, puntos.last().latitud, 0.0001)
    }

    @Test
    fun `invitado permanece pendiente sin enviar coordenadas hasta recibir confirmacion de extremo a extremo`() = runBlocking {
        val yo = "invitado-1"
        val amigo = "solicitante-1"
        val entrantes = MutableSharedFlow<PaqueteMesh>()
        val salientes = Channel<PaqueteMesh>(Channel.UNLIMITED)
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns entrantes
        coEvery { router.enviarPorTransporte(amigo, any(), setOf("ble", "wifi")) } coAnswers {
            salientes.send(secondArg())
            true
        }

        GestorEncuentros.detener()
        GestorEncuentros.iniciar(FakeRepo, FakeCalculador, yo, { "Solicitante" }, router)
        val miPos = Ubicacion(4.60, -74.07)
        GestorEncuentros.actualizarMiUbicacion(miPos)

        withTimeout(5_000L) {
            entrantes.subscriptionCount.first { it > 0 }
            val encuentroId = "enc-confirm-1"
            val solicitud = SolicitudEncuentro(encuentroId, amigo, "Solicitante", System.currentTimeMillis())
            GestorEncuentros.responderSolicitud(solicitud, acepta = true)

            val respuesta = Json.parseToJsonElement(salientes.receive().contenido).jsonObject
            assertEquals("ENCUENTRO_RESPUESTA", respuesta.getValue("type").jsonPrimitive.content)
            val sesionPendiente = GestorEncuentros.sesionActiva.first { it?.id == encuentroId }!!
            assertEquals(EstadoEncuentro.PENDIENTE, sesionPendiente.estado)
            assertTrue("No debe haber emitido ubicación antes de confirmación", salientes.tryReceive().isFailure)

            // Confirmación del solicitante -> recién aquí pasa a ACTIVO y comparte su GPS
            entrantes.emit(
                PaqueteMesh(
                    id = "conf-1",
                    chatId = com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_ENCUENTROS_MESH,
                    remitenteId = amigo,
                    destinatarioId = yo,
                    contenido = buildJsonObject {
                        put("type", "ENCUENTRO_CONFIRMACION")
                        put("encuentroId", encuentroId)
                        put("remitenteId", amigo)
                        put("remitenteNombre", "Solicitante")
                        put("targetId", yo)
                    }.toString()
                )
            )
            val sesionActiva = GestorEncuentros.sesionActiva.first { it?.estado == EstadoEncuentro.ACTIVO }!!
            assertEquals(encuentroId, sesionActiva.id)
            val ubicacion = Json.parseToJsonElement(salientes.receive().contenido).jsonObject
            assertEquals("ENCUENTRO_UBICACION", ubicacion.getValue("type").jsonPrimitive.content)
            assertEquals(encuentroId, ubicacion.getValue("encuentroId").jsonPrimitive.content)
        }
    }

    @Test
    fun `respuesta fallida o sin confirmacion no deja sesion colgada ni bloqueados participan`() = runBlocking {
        val yo = "invitado-2"
        val amigo = "solicitante-2"
        val bloqueado = "bloqueado-9"
        val entrantes = MutableSharedFlow<PaqueteMesh>()
        val salientes = Channel<PaqueteMesh>(Channel.UNLIMITED)
        var permitirRed = false
        var habilitado = true
        val router = mockk<MessageRouter>()
        every { router.todosLosPaquetesEntrantes() } returns entrantes
        coEvery { router.enviarPorTransporte(any(), any(), setOf("ble", "wifi")) } coAnswers {
            if (!permitirRed) false
            else {
                salientes.send(secondArg())
                true
            }
        }

        GestorEncuentros.detener()
        GestorEncuentros.reintentoRespuestaMs = 30L
        GestorEncuentros.timeoutConfirmacionMs = 120L
        GestorEncuentros.iniciar(
            repositorio = FakeRepo,
            calculador = FakeCalculador,
            miId = yo,
            nombreDe = { "Amigo" },
            router = router,
            puedeEncontrarseCon = { uid -> habilitado && uid != bloqueado }
        )

        withTimeout(5_000L) {
            entrantes.subscriptionCount.first { it > 0 }

            // 1. Invitación de un bloqueado debe ignorarse
            entrantes.emit(
                PaqueteMesh(
                    id = "sol-bloqueado",
                    chatId = com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_ENCUENTROS_MESH,
                    remitenteId = bloqueado,
                    destinatarioId = yo,
                    contenido = buildJsonObject {
                        put("type", "ENCUENTRO_SOLICITUD")
                        put("encuentroId", "enc-bloq")
                        put("remitenteId", bloqueado)
                        put("targetId", yo)
                        put("timestamp", System.currentTimeMillis())
                    }.toString()
                )
            )
            kotlinx.coroutines.delay(50)
            assertTrue(GestorEncuentros.solicitudesRecibidas.value.isEmpty())

            // 2. Si el transporte rechaza al responder, la sesión no pasa a ACTIVO ni PENDIENTE
            val sol = SolicitudEncuentro("enc-fail", amigo, "Solicitante", System.currentTimeMillis())
            GestorEncuentros.responderSolicitud(sol, acepta = true)
            GestorEncuentros.aviso.first { it != null }
            assertNull(GestorEncuentros.sesionActiva.value)

            // 3. Si el transporte envía respuesta pero nunca llega ENCUENTRO_CONFIRMACION, expira sin filtrar GPS
            permitirRed = true
            GestorEncuentros.actualizarMiUbicacion(Ubicacion(4.60, -74.07))
            GestorEncuentros.consumirAviso()
            GestorEncuentros.responderSolicitud(sol, acepta = true)
            GestorEncuentros.aviso.first { it?.contains("confirmación", ignoreCase = true) == true }
            assertNull(GestorEncuentros.sesionActiva.value)
            val tiposEnviados = buildList {
                while (true) {
                    val m = salientes.tryReceive().getOrNull() ?: break
                    add(Json.parseToJsonElement(m.contenido).jsonObject.getValue("type").jsonPrimitive.content)
                }
            }
            assertTrue(tiposEnviados.none { it == "ENCUENTRO_UBICACION" })
        }
    }
}
