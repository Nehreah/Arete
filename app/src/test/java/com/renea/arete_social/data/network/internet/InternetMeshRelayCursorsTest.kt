package com.renea.arete_social.data.network.internet

import android.content.Context
import android.content.ContextWrapper
import com.renea.arete_social.data.crypto.CifradorE2eeAndroid
import com.renea.arete_social.data.mesh.MessageRouterMesh
import com.renea.arete_social.data.remote.BuzonCiegoCripto
import com.renea.arete_social.data.remote.RelayEnvelope
import com.renea.arete_social.data.remote.RelayTransport
import com.renea.arete_social.data.remote.ResultadoConsultaRelay
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.testutils.FakeSharedPreferences
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InternetMeshRelayCursorsTest {

    private val dummyContext: Context = ContextWrapper(null)

    private class FakeRelayTransportPorRelay(
        private val relays: List<String>,
        var handler: (Map<String, Map<String, Long>>) -> List<ResultadoConsultaRelay>
    ) : RelayTransport {
        val consultasRecibidas = mutableListOf<Map<String, Map<String, Long>>>()
        val acksRecibidos = mutableListOf<Pair<String, List<String>>>()

        override fun relaysActivosIds(): List<String> = relays

        override suspend fun deposit(mailboxTagHex: String, envelopeBytes: ByteArray, ttlSeconds: Long): Boolean = true

        override suspend fun fetch(mailboxTagHex: String, afterTimestampMs: Long): List<RelayEnvelope> = emptyList()

        override suspend fun fetchManyPorRelay(
            tagsSincePorRelayMs: Map<String, Map<String, Long>>
        ): List<ResultadoConsultaRelay> {
            consultasRecibidas += tagsSincePorRelayMs
            return handler(tagsSincePorRelayMs)
        }

        override suspend fun ack(mailboxTagHex: String, envelopeIds: List<String>): Boolean {
            acksRecibidos += mailboxTagHex to envelopeIds
            return true
        }
    }

    private fun crearSobreDmValido(
        idSobre: String,
        idPaquete: String,
        tagHex: String,
        tsMs: Long,
        miId: String,
        pubDestinoBase64: String,
        remitenteId: String,
        cifradorEmisor: CifradorE2eeAndroid
    ): RelayEnvelope {
        val chatId = if (remitenteId < miId) "local-dm-${remitenteId}__$miId" else "local-dm-${miId}__$remitenteId"
        val textoCifrado = cifradorEmisor.cifrar("Hola $idPaquete", pubDestinoBase64, chatId)
        val paquete = PaqueteMesh(
            id = idPaquete,
            chatId = chatId,
            remitenteId = remitenteId,
            destinatarioId = miId,
            contenido = textoCifrado,
            timestamp = tsMs
        )
        val jsonBytes = Json.encodeToString(serializer<PaqueteMesh>(), paquete).toByteArray(Charsets.UTF_8)
        val sobre = BuzonCiegoCripto.envolverSobreV2Dm(
            plaintext = jsonBytes,
            destinatarioId = miId,
            tagHex = tagHex,
            cifradorE2ee = cifradorEmisor
        )!!
        return RelayEnvelope(
            id = idSobre,
            mailboxTagHex = tagHex,
            payloadBytes = BuzonCiegoCripto.aplicarPadding(sobre),
            timestampMs = tsMs
        )
    }

    @Test
    fun falloDeUnRelayNoBloqueaCursorDeOtroNiOmiteMensajesRetrasadosDelRelayCaido() = runTest {
        val miId = "usr-receptor"
        val amigoId = "usr-emisor"
        val ahoraMs = 1_750_000_000_000L
        val tagActual = BuzonCiegoCripto.derivarTagBuzonUsuario(miId, ahoraMs)

        val cifradorReceptor = CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        val cifradorEmisor = CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        val pubReceptor = cifradorReceptor.obtenerClavePublicaPropia(miId)
        val pubEmisor = cifradorEmisor.obtenerClavePublicaPropia(amigoId)
        cifradorReceptor.guardarClavePublicaConocida(amigoId, pubEmisor, "verificado")
        cifradorEmisor.guardarClavePublicaConocida(miId, pubReceptor, "verificado")

        val recibidos = mutableListOf<PaqueteMesh>()
        val routerMock = mockk<MessageRouterMesh>(relaxed = true)
        coEvery { routerMock.recibirDesdeRelay(any()) } answers {
            recibidos += firstArg<PaqueteMesh>()
            true
        }

        val sobreRelayA = crearSobreDmValido("ev-a-1", "pkt-a-1", tagActual, ahoraMs - 5_000L, miId, pubReceptor, amigoId, cifradorEmisor)
        val sobreAntiguoRelayB = crearSobreDmValido("ev-b-1", "pkt-b-1", tagActual, ahoraMs - 120_000L, miId, pubReceptor, amigoId, cifradorEmisor)

        val relayA = "wss://relay-a.local"
        val relayB = "wss://relay-b.local"
        var ciclo = 0
        val transport = FakeRelayTransportPorRelay(listOf(relayA, relayB)) {
            ciclo++
            if (ciclo == 1) {
                listOf(
                    ResultadoConsultaRelay(relayA, mapOf(tagActual to listOf(sobreRelayA)), completo = true),
                    ResultadoConsultaRelay(relayB, emptyMap(), completo = false)
                )
            } else {
                listOf(
                    ResultadoConsultaRelay(relayA, emptyMap(), completo = true),
                    ResultadoConsultaRelay(relayB, mapOf(tagActual to listOf(sobreAntiguoRelayB)), completo = true)
                )
            }
        }

        val prefs = FakeSharedPreferences()
        val bridge = InternetMeshBridge(
            context = dummyContext,
            peerIdProvider = { miId },
            router = routerMock,
            esAmigo = { true },
            relayTransport = transport,
            prefsRelay = prefs,
            cifradorE2ee = cifradorReceptor
        )

        // Ciclo 1: relayA entrega sobre nuevo y avanza su cursor; relayB falla y conserva su cursor inicial
        bridge.ejecutarCicloRelay(usuarioId = miId, ahoraMs = ahoraMs)
        assertEquals(listOf("pkt-a-1"), recibidos.map { it.id })
        assertEquals(ahoraMs - 5_000L, bridge.obtenerCursorRelayTag(relayA, tagActual))
        assertEquals(ahoraMs - BuzonCiegoCripto.VENTANA_ROTACION_MS, bridge.obtenerCursorRelayTag(relayB, tagActual))

        // Ciclo 2: relayB se recupera y consulta con su propio cursor antiguo, entregando el sobre previo
        bridge.ejecutarCicloRelay(usuarioId = miId, ahoraMs = ahoraMs + 10_000L)
        assertEquals(setOf("pkt-a-1", "pkt-b-1"), recibidos.map { it.id }.toSet())
        assertEquals(ahoraMs - 120_000L, bridge.obtenerCursorRelayTag(relayB, tagActual))
        assertTrue(
            "En el ciclo 2, relayA debe pedir su cursor reciente sin retroceder al del relayB",
            transport.consultasRecibidas[1][relayA]!![tagActual]!! > transport.consultasRecibidas[1][relayB]!![tagActual]!!
        )
        bridge.close()
    }

    @Test
    fun sobreNoProcesableNoCongelaCursorDeEtiquetaTrasAgotarReintentos() = runTest {
        val miId = "usr-receptor"
        val amigoId = "usr-emisor"
        val extranoId = "usr-extrano"
        val ahoraMs = 1_750_000_000_000L
        val tagActual = BuzonCiegoCripto.derivarTagBuzonUsuario(miId, ahoraMs)

        val cifradorReceptor = CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        val cifradorEmisor = CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        val cifradorExtrano = CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        val pubReceptor = cifradorReceptor.obtenerClavePublicaPropia(miId)
        val pubEmisor = cifradorEmisor.obtenerClavePublicaPropia(amigoId)
        val pubExtrano = cifradorExtrano.obtenerClavePublicaPropia(extranoId)
        cifradorReceptor.guardarClavePublicaConocida(amigoId, pubEmisor, "verificado")
        cifradorEmisor.guardarClavePublicaConocida(miId, pubReceptor, "verificado")
        cifradorExtrano.guardarClavePublicaConocida(extranoId, pubExtrano, "verificado")

        val recibidos = mutableListOf<PaqueteMesh>()
        val routerMock = mockk<MessageRouterMesh>(relaxed = true)
        coEvery { routerMock.recibirDesdeRelay(any()) } answers {
            recibidos += firstArg<PaqueteMesh>()
            true
        }

        // Sobre ilegible cifrado con clave de un tercero desconocido en t = T - 10s
        val sobreIlegibleBytes = BuzonCiegoCripto.envolverSobreV2Dm(
            plaintext = "no descifrable".toByteArray(),
            destinatarioId = extranoId,
            tagHex = tagActual,
            cifradorE2ee = cifradorExtrano
        )!!
        val sobreIlegible = RelayEnvelope(
            id = "ev-corrupto",
            mailboxTagHex = tagActual,
            payloadBytes = BuzonCiegoCripto.aplicarPadding(sobreIlegibleBytes),
            timestampMs = ahoraMs - 10_000L
        )
        // Sobre posterior completamente válido en t = T - 2s
        val sobreValido = crearSobreDmValido("ev-ok", "pkt-ok", tagActual, ahoraMs - 2_000L, miId, pubReceptor, amigoId, cifradorEmisor)

        val relayUrl = "wss://relay.local"
        val transport = FakeRelayTransportPorRelay(listOf(relayUrl)) {
            listOf(
                ResultadoConsultaRelay(
                    relayUrl = relayUrl,
                    sobresPorTag = mapOf(tagActual to listOf(sobreIlegible, sobreValido)),
                    completo = true
                )
            )
        }

        val bridge = InternetMeshBridge(
            context = dummyContext,
            peerIdProvider = { miId },
            router = routerMock,
            esAmigo = { true },
            relayTransport = transport,
            prefsRelay = FakeSharedPreferences(),
            cifradorE2ee = cifradorReceptor
        )

        // Intentos 1 y 2: ingiere el sobre válido pero retiene el cursor justo antes del sobre ilegible para reintentarlo
        bridge.ejecutarCicloRelay(usuarioId = miId, ahoraMs = ahoraMs)
        assertEquals(listOf("pkt-ok"), recibidos.map { it.id })
        assertEquals(ahoraMs - 11_000L, bridge.obtenerCursorRelayTag(relayUrl, tagActual))

        bridge.ejecutarCicloRelay(usuarioId = miId, ahoraMs = ahoraMs + 8_000L)
        assertEquals(ahoraMs - 11_000L, bridge.obtenerCursorRelayTag(relayUrl, tagActual))

        // Intento 3: al agotar reintentos, el sobre no procesable pasa a ignorados y el cursor avanza hasta pkt-ok
        bridge.ejecutarCicloRelay(usuarioId = miId, ahoraMs = ahoraMs + 16_000L)
        assertEquals(ahoraMs - 2_000L, bridge.obtenerCursorRelayTag(relayUrl, tagActual))
        bridge.close()
    }
}
