package com.renea.arete_social.data.remote

import android.util.Log
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.Base64

class NostrRelayTransportTest {

    @Before
    fun prepararLogAndroid() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
    }

    @After
    fun restaurarLogAndroid() {
        unmockkStatic(Log::class)
    }

    private fun crearEventoNostrFirmado(
        tagHex: String,
        createdAtSec: Long,
        payloadTexto: String
    ): JsonObject {
        val kp = NostrCrypto.derivarClavesDesdeSemilla(tagHex)
        val contentB64 = Base64.getEncoder().encodeToString(payloadTexto.toByteArray(Charsets.UTF_8))
        val tagsList = listOf(
            listOf("t", tagHex),
            listOf("p", kp.pubKeyHex),
            listOf("expiration", (createdAtSec + 86_400).toString())
        )
        val canonico = NostrCrypto.serializarEventoCanónico(
            pubkey = kp.pubKeyHex,
            createdAt = createdAtSec,
            kind = 1059,
            tags = tagsList,
            content = contentB64
        )
        val hash = NostrCrypto.sha256Bytes(canonico.toByteArray(Charsets.UTF_8))
        val id = NostrCrypto.bytesAHex(hash)
        val sig = NostrCrypto.firmarBip340(hash, kp.privKeyHex)
        return buildJsonObject {
            put("id", id)
            put("pubkey", kp.pubKeyHex)
            put("created_at", createdAtSec)
            put("kind", 1059)
            putJsonArray("tags") {
                tagsList.forEach { t -> addJsonArray { t.forEach { add(it) } } }
            }
            put("content", contentB64)
            put("sig", sig)
        }
    }

    @Test
    fun testNostrTransportSinRelaysRetornaFalse() = runTest {
        val transport = NostrRelayTransport(relaysProvider = { emptyList() })
        val exito = transport.deposit(
            mailboxTagHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            envelopeBytes = "test payload".toByteArray(),
            ttlSeconds = 3600
        )
        assertFalse("Sin relays configurados el depósito debe retornar false", exito)

        val sobres = transport.fetch(
            mailboxTagHex = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            afterTimestampMs = 0L
        )
        assertTrue("Sin relays configurados fetch debe retornar lista vacía", sobres.isEmpty())
    }

    @Test
    fun testNostrAckRetornaTrue() = runTest {
        val transport = NostrRelayTransport(relaysProvider = { listOf("wss://nos.lol") })
        val ackOk = transport.ack("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", listOf("ev1", "ev2"))
        assertTrue("Ack debe retornar true", ackOk)
    }

    @Test
    fun desempatarSegundoConMasDeUnaPaginaNoPierdeEventosNiBloqueaPaginasAnteriores() = runTest {
        val tagA = "aa".repeat(32)
        val tagB = "bb".repeat(32)
        val ahoraSec = System.currentTimeMillis() / 1000L
        val segundoDenso = ahoraSec - 10L
        val segundoAnterior = ahoraSec - 20L

        // 130 eventos en el mismo segundo (70 en tagA + 60 en tagB) + 10 más antiguos -> > 100 (límite por página)
        val eventosAlmacenados = buildList {
            repeat(70) { idx ->
                add(crearEventoNostrFirmado(tagA, segundoDenso, "a-$idx"))
            }
            repeat(60) { idx ->
                add(crearEventoNostrFirmado(tagB, segundoDenso, "b-$idx"))
            }
            repeat(10) { idx ->
                add(crearEventoNostrFirmado(tagA, segundoAnterior, "old-$idx"))
            }
        }.sortedWith(
            compareByDescending<JsonObject> { it["created_at"]!!.jsonPrimitive.longOrNull!! }
                .thenBy { it["id"]!!.jsonPrimitive.content }
        )

        val transport = NostrRelayTransport(
            relaysProvider = { listOf("wss://relay.local") },
            consultarEventosOverride = { _, reqMensaje, _ ->
                val arr = Json.parseToJsonElement(reqMensaje).jsonArray
                val filtro = arr[2].jsonObject
                val filtroTags = filtro["#t"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet()
                val since = filtro["since"]?.jsonPrimitive?.longOrNull
                val until = filtro["until"]?.jsonPrimitive?.longOrNull
                val reqLimit = filtro["limit"]!!.jsonPrimitive.longOrNull!!.toInt()
                eventosAlmacenados.filter { ev ->
                    val ts = ev["created_at"]!!.jsonPrimitive.longOrNull!!
                    val tag = ev["tags"]!!.jsonArray.first { it.jsonArray[0].jsonPrimitive.content == "t" }
                        .jsonArray[1].jsonPrimitive.content
                    tag in filtroTags &&
                        (since == null || ts >= since) &&
                        (until == null || ts <= until)
                }.take(reqLimit)
            }
        )

        val resultados = transport.fetchManyPorRelay(
            mapOf(
                "wss://relay.local" to mapOf(
                    tagA to (segundoAnterior * 1000L),
                    tagB to (segundoAnterior * 1000L)
                )
            )
        )
        assertEquals(1, resultados.size)
        val res = resultados.single()
        assertTrue("El desempate del segundo denso y las páginas previas debe completar", res.completo)
        assertEquals(80, res.sobresPorTag[tagA]?.size)
        assertEquals(60, res.sobresPorTag[tagB]?.size)
    }

    @Test
    fun fetchManyPorRelayAislaFalloDeUnRelayYAgrupaCursoresPorVentana() = runTest {
        val tagCaliente = "11".repeat(32)
        val tagFria = "22".repeat(32)
        val ahoraSec = System.currentTimeMillis() / 1000L
        val evCaliente = crearEventoNostrFirmado(tagCaliente, ahoraSec - 5L, "msg-caliente")
        val evFria = crearEventoNostrFirmado(tagFria, ahoraSec - 3600L, "msg-fria")
        val filtrosVistosRelayBueno = mutableListOf<JsonObject>()

        val transport = NostrRelayTransport(
            relaysProvider = { listOf("wss://relay-bueno.local", "wss://relay-caido.local") },
            consultarEventosOverride = { uri, reqMensaje, _ ->
                if (uri.toString() == "wss://relay-caido.local") {
                    throw IOException("Timeout simulado")
                }
                val filtro = Json.parseToJsonElement(reqMensaje).jsonArray[2].jsonObject
                filtrosVistosRelayBueno += filtro
                val filtroTags = filtro["#t"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet()
                val since = filtro["since"]?.jsonPrimitive?.longOrNull ?: 0L
                listOf(evCaliente, evFria).filter { ev ->
                    val ts = ev["created_at"]!!.jsonPrimitive.longOrNull!!
                    val tag = ev["tags"]!!.jsonArray.first { it.jsonArray[0].jsonPrimitive.content == "t" }
                        .jsonArray[1].jsonPrimitive.content
                    tag in filtroTags && ts >= since
                }
            }
        )

        val resultados = transport.fetchManyPorRelay(
            mapOf(
                "wss://relay-bueno.local" to mapOf(
                    tagCaliente to ((ahoraSec - 30L) * 1000L),
                    tagFria to ((ahoraSec - 7200L) * 1000L)
                ),
                "wss://relay-caido.local" to mapOf(
                    tagCaliente to ((ahoraSec - 30L) * 1000L)
                )
            )
        )

        val bueno = resultados.first { it.relayUrl == "wss://relay-bueno.local" }
        val caido = resultados.first { it.relayUrl == "wss://relay-caido.local" }
        assertTrue(bueno.completo)
        assertFalse(caido.completo)
        assertEquals(1, bueno.sobresPorTag[tagCaliente]?.size)
        assertEquals(1, bueno.sobresPorTag[tagFria]?.size)
        // Dos cubetas separadas para no arrastrar el tag caliente 2 horas atrás
        assertEquals(2, filtrosVistosRelayBueno.size)
        val sinceFria = filtrosVistosRelayBueno[0]["since"]?.jsonPrimitive?.longOrNull
        val sinceCaliente = filtrosVistosRelayBueno[1]["since"]?.jsonPrimitive?.longOrNull
        assertEquals(ahoraSec - 7200L, sinceFria)
        assertEquals(ahoraSec - 30L, sinceCaliente)
    }
}
