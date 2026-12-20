package com.renea.arete_social.data.mesh

import com.renea.arete_social.data.community.EpochKeyManager
import com.renea.arete_social.data.crypto.CifradorE2eeAndroid
import com.renea.arete_social.data.crypto.EstadoVerificacionIdentidad
import com.renea.arete_social.data.crypto.GestorIdentidadEcdsa
import com.renea.arete_social.data.crypto.PinesIdentidad
import com.renea.arete_social.data.local.outbox.EstadoEnvioOutbox
import com.renea.arete_social.data.local.outbox.GestorOutboxLocal
import com.renea.arete_social.data.local.outbox.MensajeOutbox
import com.renea.arete_social.data.remote.BuzonCiegoCripto
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.model.EstadoEntregaMensaje
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.domain.util.hexToByteArray
import com.renea.arete_social.testutils.FakeSharedPreferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class ChatRestringidoSeguridadTest {

    private class NodoChat(
        val id: String,
        val grupoId: String,
        val esComunidadPrivada: Boolean,
        val epochKeyManager: EpochKeyManager = EpochKeyManager()
    ) {
        val cifrador = CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        val gestorIdentidad = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val pines = PinesIdentidad(prefsOverride = FakeSharedPreferences())
        val outboxPrefs = FakeSharedPreferences()
        val historial = mutableListOf<MensajeOutbox>()
        val cambios = MutableStateFlow(0L)
        val outbox: GestorOutboxLocal = mockk(relaxed = true)
        val colaSalida = mutableListOf<Pair<String?, PaqueteMesh>>()
        val destinosPendientes = mutableMapOf<String, MutableSet<String>>()

        var autorizadoLocal = false
        val autorizadosRemotos = mutableSetOf<String>()
        val audiencia = mutableListOf<String>()

        val router = MessageRouterMesh(
            usuarioIdProveedor = { id },
            gestorIdentidad = gestorIdentidad,
            pinesIdentidad = pines,
            e2eePubProveedor = { cifrador.obtenerClavePublicaPropia(id) },
            cifradorE2ee = cifrador,
            chatGrupalRestringido = { it == grupoId }
        )

        val repo: RepositorioMensajesHibrido

        init {
            every { outbox.outboxCambios } returns cambios
            coEvery { outbox.obtenerOtroDeChatDirecto(any(), any()) } returns null
            coEvery { outbox.obtenerDestinatarioDirecto(any(), any()) } returns null
            coEvery { outbox.guardarMensaje(any()) } answers {
                val m = firstArg<MensajeOutbox>()
                historial += m
                cambios.value++
            }
            coEvery { outbox.guardarRecibido(any()) } answers {
                val m = firstArg<MensajeOutbox>()
                if (historial.any { it.id == m.id && it.remitenteId == m.remitenteId }) false
                else {
                    historial += m
                    cambios.value++
                    true
                }
            }
            coEvery { outbox.obtenerPendientes(any(), any()) } answers {
                historial.filter { it.remitenteId == id && it.estado in setOf(
                    EstadoEnvioOutbox.PENDIENTE, EstadoEnvioOutbox.PUBLICADO_POR_ENLACE
                ) }
            }
            coEvery { outbox.registrarIntento(any(), any(), any()) } answers {
                val item = firstArg<MensajeOutbox>()
                val ok = secondArg<Boolean>()
                val idx = historial.indexOfFirst { it.id == item.id && it.remitenteId == item.remitenteId }
                if (idx >= 0) {
                    val previo = historial[idx].estado
                    val nuevo = if (ok) EstadoEnvioOutbox.PUBLICADO_POR_ENLACE else previo
                    historial[idx] = historial[idx].copy(
                        intentos = historial[idx].intentos + 1,
                        estado = nuevo
                    )
                    if (nuevo != previo) cambios.value++
                }
            }
            coEvery { outbox.coincideGrupoGuardado(any()) } answers {
                val mensaje = firstArg<MensajeOutbox>()
                historial.any { it == mensaje }
            }
            coEvery { outbox.prepararDestinosGrupo(any(), any(), any()) } answers {
                destinosPendientes.getOrPut(secondArg()) { thirdArg<List<String>>().toMutableSet() }.toList()
            }
            coEvery { outbox.cerrarDestinoGrupo(any(), any(), any(), any()) } answers {
                val mid = secondArg<String>()
                val idx = historial.indexOfFirst { it.id == mid && it.remitenteId == firstArg<String>() }
                if (idx >= 0 && destinosPendientes[mid]?.remove(thirdArg()) == true) {
                    if (arg<String?>(3) != null) {
                        historial[idx] = historial[idx].copy(estado = EstadoEnvioOutbox.REPLICADO)
                        cambios.value++
                    }
                    true
                } else false
            }
            coEvery { outbox.marcarIncompatible(any()) } answers {
                val item = firstArg<MensajeOutbox>()
                val idx = historial.indexOfFirst { it.id == item.id && it.remitenteId == item.remitenteId }
                if (idx >= 0) historial[idx] = historial[idx].copy(estado = EstadoEnvioOutbox.REQUIERE_ATENCION)
            }
            coEvery { outbox.obtenerMensajesPorChat(any(), any()) } answers {
                val cid = firstArg<String>()
                historial.filter { it.chatId == cid }
            }
            coEvery { outbox.obtenerMensajePropio(any(), any()) } answers {
                val mid = firstArg<String>()
                val miId = secondArg<String>()
                historial.firstOrNull { it.id == mid && it.remitenteId == miId }
            }
            coEvery { outbox.confirmarReplicacionGrupo(any(), any(), any()) } answers {
                val mid = firstArg<String>()
                val miId = secondArg<String>()
                val cid = thirdArg<String>()
                val idx = historial.indexOfFirst {
                    it.id == mid && it.remitenteId == miId && it.chatId == cid && it.destinatarioId == null
                }
                if (idx >= 0) {
                    historial[idx] = historial[idx].copy(estado = EstadoEnvioOutbox.REPLICADO)
                    cambios.value++
                    true
                } else false
            }

            repo = RepositorioMensajesHibrido(
                messageRouter = router,
                miUsuarioIdProveedor = { id },
                gestorOutboxLocal = outbox,
                cifradorE2ee = cifrador,
                pinesIdentidad = pines,
                gestorIdentidad = gestorIdentidad,
                chatGrupalRestringido = { it == grupoId },
                puedeEnChatRestringido = { chat, uid ->
                    chat != grupoId || if (uid == id) autorizadoLocal else uid in autorizadosRemotos
                },
                audienciaChatRestringido = { chat -> if (chat == grupoId) audiencia.toList() else emptyList() },
                cifrarGrupoRestringido = { chat, contexto, datos ->
                    if (esComunidadPrivada && chat == grupoId) {
                        BuzonCiegoCripto.envolverSobreV2Comunidad(datos, chat, contexto, epochKeyManager)
                    } else null
                },
                descifrarGrupoRestringido = { chat, contexto, datos ->
                    if (esComunidadPrivada && chat == grupoId) {
                        (BuzonCiegoCripto.desenvolverSobreV2(
                            datos, contexto, emptyList(), listOf(chat), epochKeyManager = epochKeyManager
                        ) as? BuzonCiegoCripto.ResultadoDesenvolverSobre.Ok)?.payloadBytes
                    } else null
                },
                requiereCifradoEpocaGrupo = { esComunidadPrivada && it == grupoId }
            )
        }

        fun conectarCon(otro: NodoChat) {
            cifrador.guardarClavePublicaConocida(otro.id, otro.cifrador.obtenerClavePublicaPropia(otro.id), "verificado")
            pines.fijar(otro.id, otro.gestorIdentidad.obtenerClavePublicaBase64()!!, EstadoVerificacionIdentidad.VERIFICADO)
            router.registrarPeer(object : PeerConnection {
                override val dispositivo = Dispositivo("ble:${otro.id}", otro.id, -50, System.currentTimeMillis(), otro.id, 1.0)
                override suspend fun conectar(): Boolean = true
                override suspend fun desconectar() = Unit
                override suspend fun enviar(paquete: PaqueteMesh): Boolean {
                    colaSalida += otro.id to paquete
                    return true
                }
                override fun observarPaquetes(): Flow<PaqueteMesh> = emptyFlow()
                override fun estaConectado(): Boolean = true
            })
        }
    }

    @Test
    fun `chat de comunidad privada cifra por audiencia y tercero retransmisor ni lee ni participa`() = runTest {
        val comunidadId = "aa".repeat(32)
        val epoch0 = "11".repeat(32).hexToByteArray()
        val ke0 = ByteArray(32) { 0x42 }

        val organizador = NodoChat("usr-org", comunidadId, esComunidadPrivada = true).apply {
            autorizadoLocal = true
            autorizadosRemotos += "usr-miembro"
            audiencia += "usr-miembro"
            epochKeyManager.storeEpochKey(comunidadId.hexToByteArray(), epoch0, ke0)
        }
        val miembro = NodoChat("usr-miembro", comunidadId, esComunidadPrivada = true).apply {
            autorizadoLocal = true
            autorizadosRemotos += "usr-org"
            audiencia += "usr-org"
            epochKeyManager.storeEpochKey(comunidadId.hexToByteArray(), epoch0, ke0)
        }
        val tercero = NodoChat("usr-tercero", comunidadId, esComunidadPrivada = true).apply {
            autorizadoLocal = false
        }

        // Topología en estrella a través del tercero: organizador <-> tercero <-> miembro
        organizador.conectarCon(tercero)
        tercero.conectarCon(organizador)
        miembro.conectarCon(tercero)
        tercero.conectarCon(miembro)
        // Clave E2EE conocida extremo a extremo entre organizador y miembro
        organizador.cifrador.guardarClavePublicaConocida(miembro.id, miembro.cifrador.obtenerClavePublicaPropia(miembro.id), "verificado")
        organizador.pines.fijar(miembro.id, miembro.gestorIdentidad.obtenerClavePublicaBase64()!!, EstadoVerificacionIdentidad.VERIFICADO)
        miembro.cifrador.guardarClavePublicaConocida(organizador.id, organizador.cifrador.obtenerClavePublicaPropia(organizador.id), "verificado")
        miembro.pines.fijar(organizador.id, organizador.gestorIdentidad.obtenerClavePublicaBase64()!!, EstadoVerificacionIdentidad.VERIFICADO)

        val observadosMiembro = mutableListOf<List<com.renea.arete_social.domain.model.Mensaje>>()
        val jobObs = launch {
            miembro.repo.observarMensajes(comunidadId).collect { observadosMiembro += it }
        }
        advanceUntilIdle()

        // 1. Organizador envía mensaje privado al chat de la comunidad
        organizador.repo.enviarMensaje(comunidadId, organizador.id, "Reunión secreta a las 19h")
        organizador.repo.republicarPendientesPorMesh()
        withContext(Dispatchers.Default) {
            repeat(40) {
                if (organizador.colaSalida.any { it.second.chatId == comunidadId }) return@withContext
                delay(25)
            }
        }
        advanceUntilIdle()

        // El tercero recibe para retransmitir (PRIV:1:), pero NO puede leer ni persistir en historial
        val vistosEnTercero = mutableListOf<PaqueteMesh>()
        while (organizador.colaSalida.isNotEmpty()) {
            val (_, paq) = organizador.colaSalida.removeAt(0)
            vistosEnTercero += paq
            tercero.router.enrutar(paq, "ble:${organizador.id}")
        }
        withContext(Dispatchers.Default) {
            repeat(40) {
                if (tercero.colaSalida.any { it.first == miembro.id && it.second.chatId == comunidadId }) return@withContext
                delay(25)
            }
        }
        advanceUntilIdle()

        val paquetesChat = vistosEnTercero.filter { it.chatId == comunidadId }
        assertTrue(paquetesChat.isNotEmpty())
        assertTrue(paquetesChat.all { it.contenido.startsWith(ProteccionMesh.PREFIJO) && !it.contenido.contains("Reunión secreta") })
        assertTrue("El tercero retransmisor no debe guardar mensajes restringidos", tercero.historial.isEmpty())

        // El tercero reenvía al miembro por salto multi-hop
        while (tercero.colaSalida.isNotEmpty()) {
            val (dest, paq) = tercero.colaSalida.removeAt(0)
            if (dest == miembro.id) miembro.router.enrutar(paq, "ble:${tercero.id}")
        }
        withContext(Dispatchers.Default) {
            repeat(40) {
                if (miembro.historial.isNotEmpty()) return@withContext
                delay(25)
            }
        }
        advanceUntilIdle()

        assertEquals(1, miembro.historial.size)
        assertEquals("Reunión secreta a las 19h", miembro.historial.single().contenido)
        assertEquals(1, observadosMiembro.last().size)

        // 2. El tercero no puede enviar ni leer historial aunque intente inyectar directo o en claro
        val envioTercero = runCatching { tercero.repo.enviarMensaje(comunidadId, tercero.id, "Soy intruso") }
        assertTrue(envioTercero.isFailure)

        val inyeccionEnClaro = PaqueteMesh(
            id = UUID.randomUUID().toString(),
            chatId = comunidadId,
            remitenteId = tercero.id,
            destinatarioId = miembro.id,
            contenido = "Intento sin sobre"
        )
        miembro.router.enrutar(inyeccionEnClaro, "ble:${tercero.id}")
        advanceUntilIdle()
        assertEquals(1, miembro.historial.size)

        // 3. Si el miembro es expulsado, deja de ver historial y no puede enviar
        miembro.autorizadoLocal = false
        miembro.epochKeyManager.removeCommunityKeys(comunidadId.hexToByteArray())
        miembro.cambios.value++
        advanceUntilIdle()
        assertTrue(observadosMiembro.last().isEmpty())
        assertTrue(runCatching { miembro.repo.enviarMensaje(comunidadId, miembro.id, "Tras expulsión") }.isFailure)

        jobObs.cancel()
    }

    @Test
    fun `chat de evento restringido cifra por audiencia con PRIV1 y bloquea tras cancelacion`() = runTest {
        val eventoId = "bb".repeat(32)
        val organizador = NodoChat("usr-org", eventoId, esComunidadPrivada = false).apply {
            autorizadoLocal = true
            autorizadosRemotos += "usr-asistente"
            audiencia += "usr-asistente"
        }
        val asistente = NodoChat("usr-asistente", eventoId, esComunidadPrivada = false).apply {
            autorizadoLocal = true
            autorizadosRemotos += "usr-org"
            audiencia += "usr-org"
        }
        val intruso = NodoChat("usr-intruso", eventoId, esComunidadPrivada = false).apply {
            autorizadoLocal = false
        }

        organizador.conectarCon(asistente)
        asistente.conectarCon(organizador)
        intruso.conectarCon(asistente)

        organizador.repo.enviarMensaje(eventoId, organizador.id, "Punto de encuentro actualizado")
        organizador.repo.republicarPendientesPorMesh()
        withContext(Dispatchers.Default) {
            repeat(40) {
                if (organizador.colaSalida.any { it.second.chatId == eventoId }) return@withContext
                delay(25)
            }
        }
        advanceUntilIdle()

        val paquetes = organizador.colaSalida.map { it.second }.filter { it.chatId == eventoId }
        assertTrue(paquetes.isNotEmpty())
        assertTrue(paquetes.all { it.contenido.startsWith(ProteccionMesh.PREFIJO) && !it.contenido.contains("Punto de encuentro") })

        while (organizador.colaSalida.isNotEmpty()) {
            val (_, paq) = organizador.colaSalida.removeAt(0)
            asistente.router.enrutar(paq, "ble:${organizador.id}")
        }
        withContext(Dispatchers.Default) {
            repeat(40) {
                if (asistente.historial.isNotEmpty()) return@withContext
                delay(25)
            }
        }
        advanceUntilIdle()

        val observadosAsistente = mutableListOf<List<com.renea.arete_social.domain.model.Mensaje>>()
        val jobObs = launch {
            asistente.repo.observarMensajes(eventoId).collect { observadosAsistente += it }
        }
        advanceUntilIdle()

        assertEquals(1, asistente.historial.size)
        assertEquals("Punto de encuentro actualizado", asistente.historial.single().contenido)
        assertFalse(observadosAsistente.last().isEmpty())

        // Evento cancelado -> ni envía ni consulta
        asistente.autorizadoLocal = false
        asistente.cambios.value++
        advanceUntilIdle()
        assertTrue(runCatching { asistente.repo.enviarMensaje(eventoId, asistente.id, "Después de cancelar") }.isFailure)
        assertTrue(observadosAsistente.last().isEmpty())
        jobObs.cancel()
    }

    @Test
    fun `acuse de replicacion grupal distingue PUBLICADO de REPLICADO y rechaza no autorizados`() = runTest {
        val eventoId = "cc".repeat(32)
        val org = NodoChat("usr-org2", eventoId, esComunidadPrivada = false).apply {
            autorizadoLocal = true
            autorizadosRemotos += "usr-peer"
            audiencia += "usr-peer"
        }
        val peer = NodoChat("usr-peer", eventoId, esComunidadPrivada = false).apply {
            autorizadoLocal = true
            autorizadosRemotos += "usr-org2"
            audiencia += "usr-org2"
        }
        val intruso = NodoChat("usr-intruso2", eventoId, esComunidadPrivada = false).apply {
            autorizadoLocal = false
        }

        org.conectarCon(peer)
        peer.conectarCon(org)
        org.conectarCon(intruso)
        intruso.conectarCon(org)

        val observadosOrg = mutableListOf<List<com.renea.arete_social.domain.model.Mensaje>>()
        val jobObs = launch { org.repo.observarMensajes(eventoId).collect { observadosOrg += it } }

        org.repo.enviarMensaje(eventoId, org.id, "Aviso de reunión")
        org.repo.republicarPendientesPorMesh()
        withContext(Dispatchers.Default) {
            repeat(40) {
                if (org.colaSalida.any { it.second.chatId == eventoId }) return@withContext
                delay(25)
            }
        }
        advanceUntilIdle()

        assertEquals(EstadoEntregaMensaje.PUBLICADO, observadosOrg.last().single().estadoEntrega)
        val msgId = org.historial.single().id

        // Un tercero no autorizado en el grupo restringido no puede marcarlo como REPLICADO
        val acuseSinFirma = PaqueteMesh(
            id = UUID.randomUUID().toString(),
            chatId = ProtocoloCanalesMesh.CANAL_RECIBO_DM,
            remitenteId = intruso.id,
            destinatarioId = org.id,
            contenido = "${RepositorioMensajesHibrido.PREFIJO_RECIBO_GRUPO}$eventoId|$msgId"
        )
        assertTrue(intruso.router.enviarADestino(org.id, acuseSinFirma))
        val acuseFalso = intruso.colaSalida.removeAt(0).second
        org.router.enrutar(acuseFalso, "ble:${intruso.id}")
        advanceUntilIdle()
        assertEquals(EstadoEnvioOutbox.PUBLICADO_POR_ENLACE, org.historial.single().estado)

        // El par guarda el mensaje aunque se pierda el primer recibo.
        while (org.colaSalida.isNotEmpty()) {
            val (_, paq) = org.colaSalida.removeAt(0)
            peer.router.enrutar(paq, "ble:${org.id}")
        }
        withContext(Dispatchers.Default) {
            repeat(40) {
                if (peer.colaSalida.any { it.second.chatId == ProtocoloCanalesMesh.CANAL_RECIBO_DM }) return@withContext
                delay(25)
            }
        }
        assertEquals(1, peer.historial.size)
        assertTrue(peer.colaSalida.any { it.second.chatId == ProtocoloCanalesMesh.CANAL_RECIBO_DM })
        peer.colaSalida.clear()
        assertEquals(EstadoEnvioOutbox.PUBLICADO_POR_ENLACE, org.historial.single().estado)

        // Un nuevo envío del mismo mensaje debe producir un recibo sin duplicar la fila.
        org.repo.republicarPendientesPorMesh()
        while (org.colaSalida.isNotEmpty()) {
            val (_, paq) = org.colaSalida.removeAt(0)
            peer.router.enrutar(paq, "ble:${org.id}")
        }
        withContext(Dispatchers.Default) {
            repeat(40) {
                if (peer.colaSalida.any { it.second.chatId == ProtocoloCanalesMesh.CANAL_RECIBO_DM }) return@withContext
                delay(25)
            }
        }
        while (peer.colaSalida.isNotEmpty()) {
            val (_, ack) = peer.colaSalida.removeAt(0)
            org.router.enrutar(ack, "ble:${peer.id}")
        }
        advanceUntilIdle()

        assertEquals(EstadoEnvioOutbox.REPLICADO, org.historial.single().estado)
        assertEquals(EstadoEntregaMensaje.REPLICADO, observadosOrg.last().single().estadoEntrega)
        assertEquals(1, peer.historial.size)
        jobObs.cancel()
    }
}
