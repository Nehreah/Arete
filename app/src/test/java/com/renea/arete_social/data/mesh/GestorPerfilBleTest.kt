package com.renea.arete_social.data.mesh

import com.renea.arete_social.data.crypto.MAX_SOBRECOSTE_CIFRADO_ANONIMO_BYTES
import com.renea.arete_social.data.local.perfil.CachePerfilLocal
import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.domain.model.EstadoPerfilSnapshot
import com.renea.arete_social.domain.model.FeatureFlags
import com.renea.arete_social.domain.model.ProtocoloPerfilBle
import com.renea.arete_social.domain.model.ProtocoloPerfilV2
import com.renea.arete_social.domain.model.PublicacionPerfil
import com.renea.arete_social.domain.model.SeccionBitacoraDatos
import com.renea.arete_social.domain.model.SnapshotPerfil
import com.renea.arete_social.domain.model.TipoPublicacionPerfil
import com.renea.arete_social.domain.model.TipoSeccionPerfil
import com.renea.arete_social.testutils.FakeSharedPreferences
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GestorPerfilBleTest {

    private class RouterFalso : MessageRouter {
        val entrantes = MutableSharedFlow<PaqueteMesh>(extraBufferCapacity = 16)
        val enviados = mutableListOf<PaqueteMesh>()
        val peers = MutableStateFlow(1)
        override suspend fun enrutar(paquete: PaqueteMesh, origenMac: String?) {}
        override suspend fun reenviar(paquete: PaqueteMesh) { enviados += paquete }
        override fun paquetesEntrantes(chatId: String): Flow<PaqueteMesh> = emptyFlow()
        override fun todosLosPaquetesEntrantes(): Flow<PaqueteMesh> = entrantes
        override fun paquetesParaMi(miId: String): Flow<PaqueteMesh> = emptyFlow()
        override val peersConectados: StateFlow<Int> get() = peers.asStateFlow()
        override fun registrarPeer(peer: PeerConnection) {}
        override fun removerPeer(dispositivoId: String) {}
    }

    private var ahora = 1_000_000_000_000L
    private lateinit var router: RouterFalso
    private lateinit var cache: CachePerfilLocal
    private lateinit var scopeGestor: CoroutineScope
    private lateinit var job: Job

    @Before fun preparar() {
        router = RouterFalso()
        cache = CachePerfilLocal(FakeSharedPreferences(), reloj = { ahora })
        job = kotlinx.coroutines.SupervisorJob()
        scopeGestor = CoroutineScope(job + UnconfinedTestDispatcher())
    }

    @After fun limpiar() { job.cancel() }

    private var amigos: Set<String> = setOf("vecino")

    private fun gestor(miId: String = "yo") =
        GestorPerfilBle(router, cache, { miId }, { it in amigos }, { ahora }, scopeGestor).also { it.iniciar() }

    private fun paquete(remitente: String, dest: String?, contenido: String, chatId: String = ProtocoloPerfilBle.CHAT_ID) = PaqueteMesh(
        id = "p-${System.nanoTime()}", chatId = chatId,
        remitenteId = remitente, destinatarioId = dest, contenido = contenido, ttl = 1, timestamp = ahora
    )

    private fun miPerfil(privado: Boolean) {
        cache.actualizarMiPerfil("yo", "Ana", "hola", privado)
        cache.actualizarMisEstados("yo", emptyList())
    }

    @Test fun `mi perfil privado responde a una amistad con TTL 1 y dirigido`() = runTest {
        miPerfil(privado = true)
        gestor()
        router.entrantes.emit(paquete("vecino", null, ProtocoloPerfilBle.pedir("yo")))
        val r = router.enviados.single()
        assertEquals("vecino", r.destinatarioId)
        assertEquals(1, r.ttl)
        assertEquals(ProtocoloPerfilBle.CHAT_ID, r.chatId)
        assertNotNull(ProtocoloPerfilBle.decodificarDatos(r.contenido))
    }

    @Test fun `mi perfil publico responde a cualquiera cercano aunque no sea amistad`() = runTest {
        miPerfil(privado = false)
        gestor()
        router.entrantes.emit(paquete("desconocido", null, ProtocoloPerfilBle.pedir("yo")))
        val r = router.enviados.single()
        assertEquals("desconocido", r.destinatarioId)
        assertEquals(1, r.ttl)
        assertEquals(false, ProtocoloPerfilBle.decodificarDatos(r.contenido)!!.privado)
    }

    @Test fun `mi perfil privado responde a quien no es mi amistad unicamente con perfil privado y nombre`() = runTest {
        miPerfil(privado = true)
        gestor()
        router.entrantes.emit(paquete("desconocido", null, ProtocoloPerfilBle.pedir("yo")))
        val r = router.enviados.single()
        assertEquals("desconocido", r.destinatarioId)
        val decodificado = ProtocoloPerfilBle.decodificarDatos(r.contenido)
        assertNotNull(decodificado)
        assertEquals("yo", decodificado?.usuarioId)
        assertEquals("Ana", decodificado?.nombre)
        assertTrue(decodificado?.privado == true)
        assertTrue(decodificado?.descripcion.isNullOrBlank())
        assertTrue(decodificado?.estados.isNullOrEmpty())
        assertTrue(decodificado?.obras.isNullOrEmpty())
    }

    @Test fun `v2 anuncia y entrega bitacora privada solo a amistades`() = runTest {
        val syncV2Anterior = FeatureFlags.SYNC_V2
        FeatureFlags.SYNC_V2 = true
        try {
            miPerfil(privado = true)
            val nota = PublicacionPerfil(
                id = "nota-privada", usuarioId = "yo", tipo = TipoPublicacionPerfil.TEXTO_RETRO,
                contenido = "Nota de prueba", timestamp = ahora
            )
            cache.actualizarMisEstados("yo", listOf(nota))
            gestor().emitirPerfilActualizado()
            val anuncio = router.enviados.removeAt(0)
            assertNull(anuncio.destinatarioId)
            assertTrue(requireNotNull(ProtocoloPerfilV2.decodificarManifiesto(anuncio.contenido)).secciones.isEmpty())

            val peticionManifiesto = ProtocoloPerfilV2.pedirManifiesto("yo")
            router.entrantes.emit(paquete("desconocido", "yo", peticionManifiesto, ProtocoloPerfilV2.CHAT_ID_MANIFEST))
            val restringido = requireNotNull(ProtocoloPerfilV2.decodificarManifiesto(router.enviados.removeAt(0).contenido))
            assertTrue(restringido.esPrivado)
            assertTrue(restringido.secciones.isEmpty())

            val bitacora = TipoSeccionPerfil.BITACORA
            val peticionSeccion = ProtocoloPerfilV2.pedirSeccion("yo", bitacora, 1L)
            router.entrantes.emit(paquete("desconocido", "yo", peticionSeccion, ProtocoloPerfilV2.CHAT_ID_SECCIONES))
            assertTrue(router.enviados.isEmpty())

            router.entrantes.emit(paquete("vecino", "yo", peticionManifiesto, ProtocoloPerfilV2.CHAT_ID_MANIFEST))
            val respuesta = router.enviados.removeAt(0)
            assertEquals("vecino", respuesta.destinatarioId)
            val manifiesto = requireNotNull(ProtocoloPerfilV2.decodificarManifiesto(respuesta.contenido))
            assertEquals(false, manifiesto.esPrivado)
            assertTrue(bitacora.name in manifiesto.secciones)

            router.entrantes.emit(paquete("vecino", "yo", peticionSeccion, ProtocoloPerfilV2.CHAT_ID_SECCIONES))
            val enviado = router.enviados.single()
            assertEquals("vecino", enviado.destinatarioId)
            val seccion = requireNotNull(ProtocoloPerfilV2.parsearSeccion(enviado.contenido))
            val datos = Json.decodeFromString(SeccionBitacoraDatos.serializer(), seccion.payloadJson)
            assertEquals(listOf(EstadoPerfilSnapshot(nota.id, nota.contenido, ahora)), datos.estados)
        } finally {
            FeatureFlags.SYNC_V2 = syncV2Anterior
        }
    }

    @Test fun `procesa manifiesto entrante recibido por CHAT_ID_MANIFEST`() = runTest {
        com.renea.arete_social.domain.model.FeatureFlags.SYNC_V2 = true
        try {
            gestor()
            val manifiesto = com.renea.arete_social.domain.model.ManifiestoPerfil(
                v = 2,
                usuarioId = "vecino",
                nombre = "Vecino Amigo",
                versionGlobal = 1L,
                esPrivado = false,
                fotoHash = "hash123",
                portadaHash = "portada123",
                secciones = mapOf(
                    com.renea.arete_social.domain.model.TipoSeccionPerfil.GUSTOS.name to com.renea.arete_social.domain.model.SeccionHeader(1L, "gustosHash", 50)
                ),
                actualizadoEn = ahora
            )
            val contenido = com.renea.arete_social.domain.model.ProtocoloPerfilV2.codificarManifiesto(manifiesto)
            val paquete = PaqueteMesh(
                id = "p-manif",
                chatId = com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_MANIFEST,
                remitenteId = "vecino",
                destinatarioId = null,
                contenido = contenido,
                ttl = 1,
                timestamp = ahora
            )
            router.entrantes.emit(paquete)
            // Al procesar el manifiesto en CHAT_ID_MANIFEST, debe solicitar las secciones disponibles
            assertTrue(router.enviados.any { it.chatId == com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_SECCIONES })
        } finally {
            com.renea.arete_social.domain.model.FeatureFlags.SYNC_V2 = false
        }
    }

    @Test fun `no respondo por el perfil de otra persona`() = runTest {
        miPerfil(privado = true)
        gestor()
        router.entrantes.emit(paquete("vecino", null, ProtocoloPerfilBle.pedir("otra-persona")))
        assertTrue(router.enviados.isEmpty())
    }

    @Test fun `no respondo dos veces seguidas a la misma persona`() = runTest {
        miPerfil(privado = true)
        gestor()
        router.entrantes.emit(paquete("vecino", null, ProtocoloPerfilBle.pedir("yo")))
        router.entrantes.emit(paquete("vecino", null, ProtocoloPerfilBle.pedir("yo")))
        assertEquals(1, router.enviados.size)
    }

    @Test fun `ignoro mi propia peticion que vuelve por la red`() = runTest {
        miPerfil(privado = true)
        gestor()
        router.entrantes.emit(paquete("yo", null, ProtocoloPerfilBle.pedir("yo")))
        assertTrue(router.enviados.isEmpty())
    }

    private fun respuesta(duenoId: String) = ProtocoloPerfilBle.codificarDatos(
        SnapshotPerfil(
            usuarioId = duenoId, nombre = "Dueña", privado = true,
            estados = listOf(EstadoPerfilSnapshot("e1", "hola", ahora))
        )
    )

    @Test fun `acepto el perfil enviado por su propio dueno`() = runTest {
        gestor()
        router.entrantes.emit(paquete("dueno", "yo", respuesta("dueno")))
        assertNotNull(cache.recibido("dueno"))
    }

    @Test fun `rechazo un perfil de otra persona enviado por un tercero`() = runTest {
        gestor()
        // "intruso" intenta hacer pasar por suyo el perfil de "dueno"
        router.entrantes.emit(paquete("intruso", "yo", respuesta("dueno")))
        assertNull(cache.recibido("dueno"))
        assertNull(cache.recibido("intruso"))
    }

    @Test fun `ignoro respuestas dirigidas a otra persona`() = runTest {
        gestor()
        router.entrantes.emit(paquete("dueno", "alguien-mas", respuesta("dueno")))
        assertNull(cache.recibido("dueno"))
    }

    @Test fun `sin dispositivos conectados no se busca`() = runTest {
        router.peers.value = 0
        val resultado = gestor().solicitar("dueno")
        assertEquals(ResultadoPerfilBle.SinDispositivos, resultado)
        assertTrue(router.enviados.isEmpty())
    }

    @Test fun `v2 responde seccion modular a amigo y la rechaza a desconocido`() = runTest {
        com.renea.arete_social.domain.model.FeatureFlags.SYNC_V2 = true
        try {
            miPerfil(privado = true)
            amigos = setOf("amigo")
            gestor()

            // Petición desde desconocido -> no debe responder
            router.entrantes.emit(
                paquete(
                    "desconocido",
                    "yo",
                    com.renea.arete_social.domain.model.ProtocoloPerfilV2.pedirSeccion("yo", com.renea.arete_social.domain.model.TipoSeccionPerfil.BASE, 1L),
                    chatId = com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_SECCIONES
                )
            )
            assertTrue(router.enviados.isEmpty())

            // Petición desde amigo -> responde sección
            router.entrantes.emit(
                paquete(
                    "amigo",
                    "yo",
                    com.renea.arete_social.domain.model.ProtocoloPerfilV2.pedirSeccion("yo", com.renea.arete_social.domain.model.TipoSeccionPerfil.BASE, 1L),
                    chatId = com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_SECCIONES
                )
            )
            assertEquals(1, router.enviados.size)
            val enviado = router.enviados.removeAt(0)
            assertEquals("amigo", enviado.destinatarioId)
            val sec = com.renea.arete_social.domain.model.ProtocoloPerfilV2.parsearSeccion(enviado.contenido)
            assertNotNull(sec)
            assertEquals(com.renea.arete_social.domain.model.TipoSeccionPerfil.BASE, sec?.tipoSeccion)
        } finally {
            com.renea.arete_social.domain.model.FeatureFlags.SYNC_V2 = false
        }
    }

    @Test fun `v2 conserva notas multibyte dentro del sobre final y la trama BLE minima`() = runTest {
        FeatureFlags.SYNC_V2 = true
        try {
            miPerfil(privado = false)
            val notas = List(3) { i ->
                PublicacionPerfil(
                    id = "nota-$i", usuarioId = "yo", tipo = TipoPublicacionPerfil.TEXTO_RETRO,
                    contenido = "Aréte 🐈 y piñata, nota $i. ".repeat(750), timestamp = ahora
                )
            }
            cache.actualizarMisEstados("yo", notas)
            gestor()
            val tipo = TipoSeccionPerfil.BITACORA
            router.entrantes.emit(paquete(
                "vecino", "yo", ProtocoloPerfilV2.pedirSeccion("yo", tipo, 1L), ProtocoloPerfilV2.CHAT_ID_SECCIONES
            ))
            assertTrue(router.enviados.size > 1)
            val cifrador = mockk<CifradorE2ee>()
            every { cifrador.obtenerClavePublicaConocida("vecino") } returns "clave"
            every { cifrador.cifrarAnonimo(any(), "clave", any()) } answers {
                ByteArray(firstArg<ByteArray>().size + MAX_SOBRECOSTE_CIFRADO_ANONIMO_BYTES)
            }
            val proteccion = ProteccionMesh(cifrador)
            val fragmentos = router.enviados.map { enviado ->
                val protegido = requireNotNull(proteccion.proteger(enviado)).copy(
                    firma = "s".repeat(100), clavePublicaRemitente = "p".repeat(124)
                )
                val bytes = Json.encodeToString(PaqueteMesh.serializer(), protegido).toByteArray(Charsets.UTF_8)
                assertTrue(GattFramer.soporta(bytes.size, maxTrama = 20))
                val fragmento = requireNotNull(ProtocoloPerfilV2.parsearSeccion(enviado.contenido))
                assertEquals(fragmento.payloadJson, fragmento.payloadJson.toByteArray(Charsets.UTF_8).toString(Charsets.UTF_8))
                fragmento
            }
            assertEquals(fragmentos.indices.toList(), fragmentos.map { it.indice })
            assertTrue(fragmentos.all { it.total == fragmentos.size })
            assertEquals(cache.obtenerDatosSeccion("yo", tipo), fragmentos.joinToString("") { it.payloadJson })
        } finally {
            FeatureFlags.SYNC_V2 = false
        }
    }

    @Test fun `v2 no envia una seccion que necesita mas fragmentos de los que admite el receptor`() = runTest {
        FeatureFlags.SYNC_V2 = true
        try {
            miPerfil(privado = false)
            cache.actualizarMisEstados("yo", listOf(PublicacionPerfil(
                id = "larga", usuarioId = "yo", tipo = TipoPublicacionPerfil.TEXTO_RETRO,
                contenido = "🐈".repeat(200_000), timestamp = ahora
            )))
            gestor()
            router.entrantes.emit(paquete(
                "vecino", "yo", ProtocoloPerfilV2.pedirSeccion("yo", TipoSeccionPerfil.BITACORA, 1L),
                ProtocoloPerfilV2.CHAT_ID_SECCIONES
            ))
            assertTrue(router.enviados.isEmpty())
        } finally {
            FeatureFlags.SYNC_V2 = false
        }
    }

    @Test fun `v2 reensambla seccion fragmentada recibida en multiples chunks`() = runTest {
        com.renea.arete_social.domain.model.FeatureFlags.SYNC_V2 = true
        try {
            gestor()
            // Inicializar previo
            cache.guardarRecibido(SnapshotPerfil(usuarioId = "amigo", nombre = "Amigo", privado = false))
            cache.actualizarMiPerfil("amigo", "Amigo", "Parte 1 y Parte 2", privado = false)
            val manifiesto = requireNotNull(cache.miManifiesto("amigo", esAmigo = false))
            router.entrantes.emit(paquete(
                "amigo",
                "yo",
                com.renea.arete_social.domain.model.ProtocoloPerfilV2.codificarManifiesto(manifiesto)
            ))

            val chunk1 = "{\"descripcion\":\"Parte 1 "
            val chunk2 = "y Parte 2\"}"
            val p1 = com.renea.arete_social.domain.model.ProtocoloPerfilV2.codificarSeccion(
                duenoId = "amigo",
                seccion = com.renea.arete_social.domain.model.TipoSeccionPerfil.BASE,
                indice = 0,
                total = 2,
                payloadJson = chunk1
            )
            val p2 = com.renea.arete_social.domain.model.ProtocoloPerfilV2.codificarSeccion(
                duenoId = "amigo",
                seccion = com.renea.arete_social.domain.model.TipoSeccionPerfil.BASE,
                indice = 1,
                total = 2,
                payloadJson = chunk2
            )

            // Emitir chunk 0: todavía no se aplica
            router.entrantes.emit(paquete("amigo", "yo", p1, chatId = com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_SECCIONES))
            assertEquals("", cache.recibido("amigo")?.descripcion ?: "")

            // Emitir chunk 1: se reensambla y se guarda
            router.entrantes.emit(paquete("amigo", "yo", p2, chatId = com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_SECCIONES))
            assertEquals("Parte 1 y Parte 2", cache.recibido("amigo")?.descripcion)
        } finally {
            com.renea.arete_social.domain.model.FeatureFlags.SYNC_V2 = false
        }
    }

    @Test fun `v2 descarta seccion con total excesivo o indice invalido y detener limpia buffers`() = runTest {
        com.renea.arete_social.domain.model.FeatureFlags.SYNC_V2 = true
        try {
            val g = gestor()
            cache.guardarRecibido(SnapshotPerfil(usuarioId = "amigo", nombre = "Amigo", privado = false))

            val paqueteTotalGigante = com.renea.arete_social.domain.model.ProtocoloPerfilV2.codificarSeccion(
                duenoId = "amigo",
                seccion = com.renea.arete_social.domain.model.TipoSeccionPerfil.BASE,
                indice = 0,
                total = 500,
                payloadJson = "{\"descripcion\":\"No debe asignarse\"}"
            )
            router.entrantes.emit(paquete("amigo", "yo", paqueteTotalGigante, chatId = com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_SECCIONES))
            assertEquals("", cache.recibido("amigo")?.descripcion ?: "")

            // Chunk parcial antes de detener() no se reensambla tras reiniciar
            val p1 = com.renea.arete_social.domain.model.ProtocoloPerfilV2.codificarSeccion(
                duenoId = "amigo",
                seccion = com.renea.arete_social.domain.model.TipoSeccionPerfil.BASE,
                indice = 0,
                total = 2,
                payloadJson = "{\"descripcion\":\"Parcial "
            )
            val p2 = com.renea.arete_social.domain.model.ProtocoloPerfilV2.codificarSeccion(
                duenoId = "amigo",
                seccion = com.renea.arete_social.domain.model.TipoSeccionPerfil.BASE,
                indice = 1,
                total = 2,
                payloadJson = "Completado\"}"
            )
            router.entrantes.emit(paquete("amigo", "yo", p1, chatId = com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_SECCIONES))
            g.detener()
            g.iniciar()
            router.entrantes.emit(paquete("amigo", "yo", p2, chatId = com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_SECCIONES))
            assertEquals("", cache.recibido("amigo")?.descripcion ?: "")
        } finally {
            com.renea.arete_social.domain.model.FeatureFlags.SYNC_V2 = false
        }
    }

    @Test fun `v2 omite retransmitir secciones sin cambios tras reiniciar y descarta manifiestos obsoletos`() = runTest {
        com.renea.arete_social.domain.model.FeatureFlags.SYNC_V2 = true
        val prefs = FakeSharedPreferences()
        try {
            val cache1 = CachePerfilLocal(prefs, reloj = { ahora })
            val g1 = GestorPerfilBle(router, cache1, { "yo" }, { it in amigos }, { ahora }, scopeGestor).also { it.iniciar() }

            val emisorPrefs = CachePerfilLocal(FakeSharedPreferences(), reloj = { ahora })
            emisorPrefs.actualizarMiPerfil("amigo", "Amigo", "Descripción estable", privado = false)
            val manV1 = requireNotNull(emisorPrefs.miManifiesto("amigo", esAmigo = false))

            // Primer contacto: solicita BASE y guarda sección aplicada con su cabecera
            router.entrantes.emit(
                paquete("amigo", "yo", com.renea.arete_social.domain.model.ProtocoloPerfilV2.codificarManifiesto(manV1),
                    chatId = com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_MANIFEST)
            )
            assertTrue(router.enviados.any { it.chatId == com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_SECCIONES })
            router.enviados.clear()

            val payloadBase = requireNotNull(emisorPrefs.obtenerDatosSeccion("amigo", com.renea.arete_social.domain.model.TipoSeccionPerfil.BASE))
            val paqSec = com.renea.arete_social.domain.model.ProtocoloPerfilV2.codificarSeccion(
                duenoId = "amigo",
                seccion = com.renea.arete_social.domain.model.TipoSeccionPerfil.BASE,
                indice = 0,
                total = 1,
                payloadJson = payloadBase
            )
            router.entrantes.emit(paquete("amigo", "yo", paqSec, chatId = com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_SECCIONES))
            assertEquals("Descripción estable", cache1.recibido("amigo")?.descripcion)

            // Reinicio del gestor con el mismo almacenamiento persistido
            g1.detener()
            val cache2 = CachePerfilLocal(prefs, reloj = { ahora })
            GestorPerfilBle(router, cache2, { "yo" }, { it in amigos }, { ahora }, scopeGestor).also { it.iniciar() }

            // Cambia solo la versión global (p. ej. cambió portada), sin cambiar el contenido de BASE
            emisorPrefs.actualizarMiPerfil("amigo", "Amigo", "Descripción estable", privado = false, portadaHash = "nueva-portada")
            val manV2 = requireNotNull(emisorPrefs.miManifiesto("amigo", esAmigo = false))
            ahora += 1_000L
            router.entrantes.emit(
                paquete("amigo", "yo", com.renea.arete_social.domain.model.ProtocoloPerfilV2.codificarManifiesto(manV2),
                    chatId = com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_MANIFEST)
            )
            assertTrue(
                "No debe volver a solicitar BASE cuyo hash/tamaño no cambió tras reiniciar",
                router.enviados.none { it.chatId == com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_SECCIONES }
            )
            assertEquals(manV2.versionGlobal, cache2.recibido("amigo")?.perfilVer)

            // Manifiesto obsoleto (versión global inferior) debe descartarse sin revertir datos recientes
            val manObsoleto = manV1.copy(nombre = "Nombre Viejo", versionGlobal = 1L, secciones = emptyMap())
            ahora += 2_000L
            router.entrantes.emit(
                paquete("amigo", "yo", com.renea.arete_social.domain.model.ProtocoloPerfilV2.codificarManifiesto(manObsoleto),
                    chatId = com.renea.arete_social.domain.model.ProtocoloPerfilV2.CHAT_ID_MANIFEST)
            )
            val vigente = cache2.recibido("amigo")!!
            assertEquals("Amigo", vigente.nombre)
            assertEquals("Descripción estable", vigente.descripcion)
            assertEquals(manV2.versionGlobal, vigente.perfilVer)
        } finally {
            com.renea.arete_social.domain.model.FeatureFlags.SYNC_V2 = false
        }
    }
}
