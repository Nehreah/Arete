package com.renea.arete_social.data.remote

import android.util.Log
import android.net.Network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.booleanOrNull
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

private const val TAG = "NostrRelayTransport"
private const val TIMEOUT_MS = 10_000
private const val MAX_PAGINAS_CONSULTA = 25
private const val LIMITE_DESEMPATE_SEGUNDO = 500
private const val LIMITE_DESEMPATE_EXTENDIDO = 2000
private const val MARGEN_AGRUPAMIENTO_CURSOR_SEG = 120L

/**
 * Implementación de RelayTransport sobre la red global federada de Nostr (NIP-01).
 *
 * ## ¿Por qué Nostr?
 * 1. **Público y Comunitario:** Existen miles de relays libres, abiertos y mantenidos por la comunidad global.
 * 2. **Sin dependencias pesadas:** Implementa un cliente WebSocket RFC 6455 nativo mínimo y seguro sobre SSLSocket.
 * 3. **Buzón Ciego Zero-Knowledge:**
 *    - Usa eventos efímeros/temporales de Nostr (kind 20004 o kind 1 con tags).
 *    - El tag del evento es el hash del buzón ciego (`#t`: `mailboxTagHex`).
 *    - El contenido del evento es el sobre E2EE con padding PKCS7 en Base64.
 *    - El servidor relay NUNCA conoce quién es el remitente ni el receptor ni el contenido.
 */
class NostrRelayTransport private constructor(
    private val relaysProvider: () -> List<String>,
    private val redProveedor: (() -> Network?)?,
    private val consultarEventosOverride: ((uri: URI, reqMensaje: String, subId: String) -> List<JsonObject>)?,
    @Suppress("UNUSED_PARAMETER") marker: Boolean
) : RelayTransport {

    constructor(
        relaysProvider: () -> List<String>,
        redProveedor: (() -> Network?)? = null
    ) : this(relaysProvider, redProveedor, null, true)

    internal constructor(
        relaysProvider: () -> List<String>,
        redProveedor: (() -> Network?)? = null,
        consultarEventosOverride: (uri: URI, reqMensaje: String, subId: String) -> List<JsonObject>
    ) : this(relaysProvider, redProveedor, consultarEventosOverride, true)

    private val indiceActivo = AtomicInteger(0)
    private val keyPairCache = object : LinkedHashMap<String, NostrCrypto.KeyPairSecp256k1>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, NostrCrypto.KeyPairSecp256k1>?): Boolean =
            size > 256
    }
    private fun obtenerOGenerarKeyPair(tag: String): NostrCrypto.KeyPairSecp256k1 = synchronized(keyPairCache) {
        keyPairCache[tag] ?: NostrCrypto.derivarClavesDesdeSemilla(tag).also { keyPairCache[tag] = it }
    }
    // Limitar conexiones simultáneas a relays para no saturar el stack de red del dispositivo
    private val semaforoConexiones = Semaphore(3)

    override suspend fun deposit(
        mailboxTagHex: String,
        envelopeBytes: ByteArray,
        ttlSeconds: Long
    ): Boolean = withContext(Dispatchers.IO) {
        val uris = obtenerRelaysUris()
        if (uris.isEmpty()) return@withContext false

        val payloadBase64 = base64Encode(envelopeBytes)
        val eventIdUuid = java.util.UUID.randomUUID().toString()
        val timestamp = System.currentTimeMillis() / 1000

        // Claves secp256k1 deterministas derivadas del tag del buzón ciego (cacheadas con límite LRU)
        val keyPair = obtenerOGenerarKeyPair(mailboxTagHex)
        val tagsList = listOf(
            listOf("t", mailboxTagHex),              // tag de buzón ciego para búsqueda por #t
            listOf("p", keyPair.pubKeyHex),          // pubkey del buzón para indexado NIP-59 por #p
            listOf("e_id", eventIdUuid),
            listOf("expiration", (timestamp + ttlSeconds).toString())
        )
        val kind = 1059 // Kind 1059: Gift Wrap NIP-59 (almacenado, E2EE, diseñado para DMs cifrados en relay)

        val canonico = NostrCrypto.serializarEventoCanónico(
            pubkey = keyPair.pubKeyHex,
            createdAt = timestamp,
            kind = kind,
            tags = tagsList,
            content = payloadBase64
        )
        val msgHash = NostrCrypto.sha256Bytes(canonico.toByteArray(Charsets.UTF_8))
        val eventIdHash = NostrCrypto.bytesAHex(msgHash)
        val sigHex = NostrCrypto.firmarBip340(msgHash, keyPair.privKeyHex)

        val eventObj = buildJsonObject {
            put("id", eventIdHash)
            put("pubkey", keyPair.pubKeyHex)
            put("created_at", timestamp)
            put("kind", kind)
            putJsonArray("tags") {
                tagsList.forEach { tag ->
                    addJsonArray {
                        tag.forEach { add(it) }
                    }
                }
            }
            put("content", payloadBase64)
            put("sig", sigHex)
        }

        val nostrMsg = buildJsonArray {
            add("EVENT")
            add(eventObj)
        }.toString()

        val confirmados = coroutineScope {
            uris.map { uri ->
                async(Dispatchers.IO) {
                    semaforoConexiones.withPermit {
                        try {
                            enviarEventoNostr(uri, nostrMsg, eventIdHash)
                        } catch (e: Exception) {
                            Log.d(TAG, "Error enviando a relay ${uri.host}: ${e.message}")
                            false
                        }
                    }
                }
            }.awaitAll().count { it }
        }
        Log.d(TAG, "Depósito en buzón ${mailboxTagHex.take(12)}... aceptado por $confirmados/${uris.size} relays")
        confirmados > 0
    }

    override fun relaysActivosIds(): List<String> = obtenerRelaysUris().map { it.toString() }

    override suspend fun fetch(
        mailboxTagHex: String,
        afterTimestampMs: Long
    ): List<RelayEnvelope> {
        val (mapa, _) = fetchMany(mapOf(mailboxTagHex to afterTimestampMs))
        return mapa[mailboxTagHex].orEmpty()
    }

    override suspend fun fetchMany(
        tagsSinceMs: Map<String, Long>
    ): Pair<Map<String, List<RelayEnvelope>>, Boolean> {
        if (tagsSinceMs.isEmpty()) return emptyMap<String, List<RelayEnvelope>>() to true
        val uris = obtenerRelaysUris()
        if (uris.isEmpty()) return emptyMap<String, List<RelayEnvelope>>() to false
        val resultados = fetchManyPorRelay(uris.associate { it.toString() to tagsSinceMs })
        val idsVistos = ConcurrentHashMap.newKeySet<String>()
        val porTag = LinkedHashMap<String, MutableList<RelayEnvelope>>()
        for (res in resultados) {
            for ((tag, sobres) in res.sobresPorTag) {
                for (sobre in sobres) {
                    if (idsVistos.add(sobre.id)) {
                        porTag.getOrPut(tag) { mutableListOf() }.add(sobre)
                    }
                }
            }
        }
        return porTag to (resultados.size == uris.size && resultados.all { it.completo })
    }

    override suspend fun fetchManyPorRelay(
        tagsSincePorRelayMs: Map<String, Map<String, Long>>
    ): List<ResultadoConsultaRelay> = withContext(Dispatchers.IO) {
        if (tagsSincePorRelayMs.isEmpty()) return@withContext emptyList()
        val uris = obtenerRelaysUris()
        if (uris.isEmpty()) return@withContext emptyList()

        coroutineScope {
            uris.map { uri ->
                val relayUrl = uri.toString()
                val tagsSinceEstaRelay = tagsSincePorRelayMs[relayUrl].orEmpty()
                async(Dispatchers.IO) {
                    if (tagsSinceEstaRelay.isEmpty()) {
                        return@async ResultadoConsultaRelay(relayUrl, emptyMap(), true)
                    }
                    semaforoConexiones.withPermit {
                        try {
                            consultarRelayPorTags(uri, relayUrl, tagsSinceEstaRelay)
                        } catch (e: Exception) {
                            Log.d(TAG, "Error consultando relay ${uri.host}: ${e.message}")
                            ResultadoConsultaRelay(relayUrl, emptyMap(), false)
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private fun consultarRelayPorTags(
        uri: URI,
        relayUrl: String,
        tagsSinceMs: Map<String, Long>
    ): ResultadoConsultaRelay = SesionConsulta(uri).use { sesion ->
        val grupos = agruparTagsPorCursor(tagsSinceMs)
        val pubkeysPorTag = tagsSinceMs.keys.associateWith { obtenerOGenerarKeyPair(it).pubKeyHex }
        val tagPorPubkey = pubkeysPorTag.entries.associate { (k, v) -> v to k }
        val tagSet = tagsSinceMs.keys.toSet()
        val idsVistos = LinkedHashSet<String>()
        val porTag = LinkedHashMap<String, MutableList<RelayEnvelope>>()
        var relayCompleto = true

        for ((bucketTags, minSinceSec) in grupos) {
            val limite = (bucketTags.size * 50).coerceIn(50, 200)
            val (eventos, bucketCompleto) = try {
                consultarPaginas(sesion, bucketTags, pubkeysPorTag, minSinceSec, limite)
            } catch (e: java.io.IOException) {
                Log.d(TAG, "Consulta incompleta de ${uri.host}: ${e.message}")
                relayCompleto = false
                continue
            }
            if (!bucketCompleto) relayCompleto = false

            for (ev in eventos) {
                try {
                    val id = ev["id"]?.jsonPrimitive?.content ?: ""
                    if (id.length != 64 || id in idsVistos) continue

                    var matchedTag: String? = null
                    val evTags = ev["tags"]?.jsonArray
                    if (evTags != null) {
                        for (tElem in evTags) {
                            val arr = runCatching { tElem.jsonArray }.getOrNull() ?: continue
                            val nombre = arr.getOrNull(0)?.jsonPrimitive?.content
                            val valor = arr.getOrNull(1)?.jsonPrimitive?.content
                            if (nombre == "t" && valor in tagSet) {
                                matchedTag = valor
                                break
                            }
                            if (nombre == "p" && valor != null && matchedTag == null) {
                                matchedTag = tagPorPubkey[valor]
                            }
                        }
                    }
                    val targetTag = matchedTag ?: continue
                    val ts = (ev["created_at"]?.jsonPrimitive?.longOrNull ?: 0L) * 1000L
                    val minTagSince = tagsSinceMs[targetTag] ?: 0L
                    if (minTagSince > 0L && ts > 0L && ts + 60_000L < minTagSince) continue

                    val contentBase64 = ev["content"]?.jsonPrimitive?.content ?: ""
                    val bytes = base64Decode(contentBase64)
                    if (!idsVistos.add(id)) continue
                    porTag.getOrPut(targetTag) { mutableListOf() }.add(
                        RelayEnvelope(
                            id = id,
                            mailboxTagHex = targetTag,
                            payloadBytes = bytes,
                            timestampMs = ts
                        )
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Error parseando sobre de relay: ${e.message}")
                }
            }
        }
        ResultadoConsultaRelay(
            relayUrl = relayUrl,
            sobresPorTag = porTag,
            completo = relayCompleto
        )
    }

    private fun agruparTagsPorCursor(tagsSinceMs: Map<String, Long>): List<Pair<List<String>, Long>> {
        val ordenados = tagsSinceMs.entries
            .map { (tag, ms) -> tag to (ms.coerceAtLeast(0L) / 1000L) }
            .sortedBy { it.second }
        if (ordenados.isEmpty()) return emptyList()
        val grupos = mutableListOf<Pair<List<String>, Long>>()
        var actualTags = mutableListOf<String>()
        var minGrupoSec = ordenados.first().second
        for ((tag, sec) in ordenados) {
            if (actualTags.isNotEmpty() && sec - minGrupoSec > MARGEN_AGRUPAMIENTO_CURSOR_SEG) {
                grupos += actualTags to minGrupoSec
                actualTags = mutableListOf()
                minGrupoSec = sec
            }
            actualTags += tag
        }
        if (actualTags.isNotEmpty()) {
            grupos += actualTags to minGrupoSec
        }
        return grupos
    }

    private fun construirFiltro(
        tags: List<String>,
        pubkeysPorTag: Map<String, String>,
        sinceSec: Long?,
        untilSec: Long?,
        limite: Int
    ): JsonObject = buildJsonObject {
        putJsonArray("#t") { tags.forEach { add(it) } }
        putJsonArray("#p") { tags.mapNotNull(pubkeysPorTag::get).forEach { add(it) } }
        putJsonArray("kinds") { add(1059) }
        if (sinceSec != null && sinceSec > 0L) put("since", sinceSec)
        if (untilSec != null && untilSec > 0L) put("until", untilSec)
        put("limit", limite)
    }

    private fun ejecutarSolicitudNostr(sesion: SesionConsulta, filtro: JsonObject): List<JsonObject> {
        val subId = "sub_${java.util.UUID.randomUUID().toString().take(8)}"
        val solicitud = buildJsonArray {
            add("REQ")
            add(subId)
            add(filtro)
        }.toString()
        return sesion.consultar(solicitud, subId)
    }

    private fun agregarEventosValidos(
        pagina: List<JsonObject>,
        reunidos: LinkedHashMap<String, JsonObject>
    ) {
        for (evento in pagina) {
            val id = evento["id"]?.jsonPrimitive?.content ?: continue
            if (id !in reunidos && runCatching { eventoValido(evento, id) }.getOrDefault(false)) {
                reunidos[id] = evento
            }
        }
    }

    private fun consultarPaginas(
        sesion: SesionConsulta,
        tags: List<String>,
        pubkeysPorTag: Map<String, String>,
        minSinceSec: Long,
        limite: Int
    ): Pair<List<JsonObject>, Boolean> {
        val reunidos = LinkedHashMap<String, JsonObject>()
        var hasta: Long? = null
        var completo = true
        repeat(MAX_PAGINAS_CONSULTA) {
            val filtro = construirFiltro(
                tags = tags,
                pubkeysPorTag = pubkeysPorTag,
                sinceSec = minSinceSec,
                untilSec = hasta,
                limite = limite
            )
            val pagina = try {
                ejecutarSolicitudNostr(sesion, filtro)
            } catch (e: java.io.IOException) {
                if (reunidos.isEmpty()) throw e
                return reunidos.values.toList() to false
            }
            agregarEventosValidos(pagina, reunidos)
            if (pagina.size < limite) return reunidos.values.toList() to completo

            val masAntiguo = pagina.minOfOrNull { it["created_at"]?.jsonPrimitive?.longOrNull ?: 0L }
            if (masAntiguo == null || masAntiguo <= 0L) {
                return reunidos.values.toList() to false
            }
            val todosMismoSegundo = pagina.all { (it["created_at"]?.jsonPrimitive?.longOrNull ?: 0L) == masAntiguo }
            val estancado = hasta != null && masAntiguo >= hasta
            if (estancado || todosMismoSegundo) {
                val desempateOk = desempatarSegundo(
                    sesion = sesion,
                    tags = tags,
                    pubkeysPorTag = pubkeysPorTag,
                    segundo = masAntiguo,
                    limitePagina = limite,
                    reunidos = reunidos
                )
                if (!desempateOk) completo = false
                val siguienteHasta = masAntiguo - 1L
                if (siguienteHasta <= 0L || (minSinceSec > 0L && siguienteHasta < minSinceSec)) {
                    return reunidos.values.toList() to completo
                }
                hasta = siguienteHasta
            } else {
                hasta = masAntiguo
            }
        }
        return reunidos.values.toList() to false
    }

    private fun desempatarSegundo(
        sesion: SesionConsulta,
        tags: List<String>,
        pubkeysPorTag: Map<String, String>,
        segundo: Long,
        limitePagina: Int,
        reunidos: LinkedHashMap<String, JsonObject>
    ): Boolean {
        fun consultarVentana(tagsVentana: List<String>, lim: Int): Int {
            val filtro = construirFiltro(
                tags = tagsVentana,
                pubkeysPorTag = pubkeysPorTag,
                sinceSec = segundo,
                untilSec = segundo,
                limite = lim
            )
            return try {
                val pagina = ejecutarSolicitudNostr(sesion, filtro)
                agregarEventosValidos(pagina, reunidos)
                pagina.size
            } catch (_: java.io.IOException) {
                -1
            }
        }

        val n1 = consultarVentana(tags, LIMITE_DESEMPATE_SEGUNDO)
        if (n1 < 0) return false
        if (tags.size == 1) {
            if (n1 < LIMITE_DESEMPATE_SEGUNDO) return true
            val nExt = consultarVentana(tags, LIMITE_DESEMPATE_EXTENDIDO)
            return nExt in 0 until LIMITE_DESEMPATE_EXTENDIDO
        }
        if (n1 >= LIMITE_DESEMPATE_SEGUNDO || n1 >= limitePagina) {
            var ok = true
            for (tag in tags) {
                val nt = consultarVentana(listOf(tag), LIMITE_DESEMPATE_SEGUNDO)
                if (nt < 0) {
                    ok = false
                    continue
                }
                if (nt >= LIMITE_DESEMPATE_SEGUNDO) {
                    val nExt = consultarVentana(listOf(tag), LIMITE_DESEMPATE_EXTENDIDO)
                    if (nExt < 0 || nExt >= LIMITE_DESEMPATE_EXTENDIDO) ok = false
                }
            }
            return ok
        }
        return true
    }

    private fun eventoValido(evento: JsonObject, id: String): Boolean {
        val tipo = evento.getValue("kind").jsonPrimitive.content.toInt()
        if (tipo != 1059) return false
        val pub = evento.getValue("pubkey").jsonPrimitive.content
        val firma = evento.getValue("sig").jsonPrimitive.content
        val fecha = evento.getValue("created_at").jsonPrimitive.content.toLong()
        val contenido = evento.getValue("content").jsonPrimitive.content
        val tags = evento.getValue("tags").jsonArray.map { tag -> tag.jsonArray.map { it.jsonPrimitive.content } }
        val ahora = System.currentTimeMillis() / 1_000L
        if (fecha !in (ahora - 48 * 3_600)..(ahora + 600) ||
            tags.any { it.firstOrNull() == "expiration" && (it.getOrNull(1)?.toLongOrNull() ?: 0L) <= ahora }
        ) return false
        val canonico = NostrCrypto.serializarEventoCanónico(pub, fecha, tipo, tags, contenido)
        val hash = NostrCrypto.sha256Bytes(canonico.toByteArray(Charsets.UTF_8))
        return NostrCrypto.bytesAHex(hash) == id && NostrCrypto.verificarBip340(hash, pub, firma)
    }

    override suspend fun ack(mailboxTagHex: String, envelopeIds: List<String>): Boolean {
        // En Nostr los eventos expiran por el tag 'expiration' NIP-40. Confirmación local.
        return true
    }

    // ─── Resiliencia y Selección de Relays ────────────────────────────────────

    private fun obtenerRelaysUris(): List<URI> {
        val urls = relaysProvider()
        return urls.mapNotNull { raw ->
            val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return@mapNotNull null
            uri.takeIf { it.scheme.equals("wss", ignoreCase = true) && it.host != null && it.userInfo == null }
        }.distinct()
    }

    // ─── WebSocket RFC 6455 Nativo Mínimo ───────────────────────────────────────

    private fun enviarEventoNostr(uri: URI, mensaje: String, eventIdEsperado: String): Boolean {
        var socket: Socket? = null
        try {
            socket = abrirWebSocket(uri)
            val os = socket.getOutputStream()
            val isStream = socket.getInputStream()

            escribirFrameTextoWs(os, mensaje)

            // Esperar confirmación NIP-20 ("OK", event_id, true/false, message)
            socket.soTimeout = 4000
            val limiteTiempo = System.currentTimeMillis() + 4000
            while (System.currentTimeMillis() < limiteTiempo) {
                val frame = leerFrameWs(isStream, os) ?: break
                try {
                    val elem = Json.parseToJsonElement(frame)
                    val arr = elem.jsonArray
                    val tipo = arr.getOrNull(0)?.jsonPrimitive?.content
                    if (tipo == "OK") {
                        val idRecibido = arr.getOrNull(1)?.jsonPrimitive?.content ?: ""
                        val aceptado = arr.getOrNull(2)?.jsonPrimitive?.booleanOrNull == true
                        val motivo = arr.getOrNull(3)?.jsonPrimitive?.content ?: ""
                        if (idRecibido.isBlank() || idRecibido == eventIdEsperado) {
                            if (aceptado) {
                                Log.d(TAG, "Relay ${uri.host} aceptó evento ${eventIdEsperado.take(8)}")
                                return true
                            } else {
                                Log.w(TAG, "Relay ${uri.host} RECHAZÓ evento ${eventIdEsperado.take(8)}: $motivo")
                                return false
                            }
                        }
                    } else if (tipo == "NOTICE") {
                        Log.i(TAG, "Aviso de relay ${uri.host}: ${arr.getOrNull(1)?.jsonPrimitive?.content}")
                    }
                } catch (_: Exception) {
                    // Frame no es JSON o es intermedio, continuar leyendo
                }
            }
            return false
        } catch (e: Exception) {
            Log.d(TAG, "Excepción enviando a relay ${uri.host}: ${e.message}")
            return false
        } finally {
            runCatching { socket?.close() }
        }
    }

    /** Una sesión por consulta agrupada, acotada al relay y a la red de esa consulta. */
    private inner class SesionConsulta(private val uri: URI) : java.io.Closeable {
        private var socket: Socket? = null

        fun consultar(reqMensaje: String, subId: String): List<JsonObject> {
            consultarEventosOverride?.let { return it(uri, reqMensaje, subId) }
            val reutilizando = socket != null
            val lista = mutableListOf<JsonObject>()
            try {
                val conexion = socket ?: abrirWebSocket(uri).also { socket = it }
                val os = conexion.getOutputStream()
                val isStream = conexion.getInputStream()
                escribirFrameTextoWs(os, reqMensaje)

                val limiteTiempo = System.currentTimeMillis() + 4000
                while (System.currentTimeMillis() < limiteTiempo) {
                    val frame = leerFrameWs(isStream, os) ?: break
                    val arr = runCatching { Json.parseToJsonElement(frame).jsonArray }.getOrNull() ?: continue
                    val tipo = arr.getOrNull(0)?.jsonPrimitive?.content
                    val idSub = arr.getOrNull(1)?.jsonPrimitive?.content
                    // AUTH puede ser un desafío opcional: no revelar una identidad al relay.
                    if (idSub != subId) continue
                    when (tipo) {
                        "EVENT" -> arr.getOrNull(2)?.jsonObject?.let(lista::add)
                        "EOSE" -> {
                            val cierre = buildJsonArray { add("CLOSE"); add(subId) }.toString()
                            runCatching { escribirFrameTextoWs(os, cierre) }.onFailure { close() }
                            return lista
                        }
                        "CLOSED" -> throw SuscripcionCerrada()
                    }
                }
                throw java.io.IOException("Respuesta de relay incompleta")
            } catch (e: java.io.IOException) {
                close()
                if (reutilizando && e !is SuscripcionCerrada) return consultar(reqMensaje, subId)
                throw e
            } catch (e: Exception) {
                close()
                throw e
            }
        }

        override fun close() {
            runCatching { socket?.close() }
            socket = null
        }
    }

    private class SuscripcionCerrada : java.io.IOException("El relay cerró la suscripción.")

    private fun abrirWebSocket(uri: URI): Socket {
        require(uri.scheme.equals("wss", ignoreCase = true))
        val port = if (uri.port != -1) uri.port else 443
        val host = uri.host?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("URI de relay sin host válido: $uri")
        val red = redProveedor?.let { it() ?: throw java.io.IOException("No hay red validada para el relay") }
        val destinos = red?.getAllByName(host)?.take(2)?.map { java.net.InetSocketAddress(it, port) }
            ?: listOf(java.net.InetSocketAddress(host, port))
        val baseSocket = destinos.firstNotNullOfOrNull { destino ->
            val candidato = red?.socketFactory?.createSocket() ?: Socket()
            try {
                candidato.connect(destino, 2_000)
                candidato
            } catch (_: java.io.IOException) {
                candidato.close()
                null
            }
        } ?: throw java.io.IOException("No se pudo conectar al relay")
        val socket = try {
            val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            (sslFactory.createSocket(baseSocket, host, port, true) as SSLSocket).apply {
                soTimeout = 4000
                val params = sslParameters
                params.endpointIdentificationAlgorithm = "HTTPS"
                params.serverNames = listOf(SNIHostName(host))
                sslParameters = params
                startHandshake()
            }
        } catch (e: Exception) {
            runCatching { baseSocket.close() }
            throw e
        }
        try {
            socket.soTimeout = 4000

            val keyBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
            val secKey = base64Encode(keyBytes)
            val path = if (uri.rawPath.isNullOrEmpty()) "/" else uri.rawPath

            val handshake = "GET $path HTTP/1.1\r\n" +
                    "Host: $host\r\n" +
                    "Upgrade: websocket\r\n" +
                    "Connection: Upgrade\r\n" +
                    "Sec-WebSocket-Key: $secKey\r\n" +
                    "Sec-WebSocket-Version: 13\r\n" +
                    "Origin: https://$host\r\n" +
                    "User-Agent: Arete-NostrRelay/1.0\r\n\r\n"

            socket.getOutputStream().write(handshake.toByteArray(StandardCharsets.US_ASCII))
            socket.getOutputStream().flush()

            // Leer encabezados HTTP de respuesta hasta "\r\n\r\n" con cota máxima (16 KB)
            val isStream = socket.getInputStream()
            val headerBuf = StringBuilder()
            var c: Int
            while (isStream.read().also { c = it } != -1) {
                headerBuf.append(c.toChar())
                if (headerBuf.length > 16_384) {
                    throw IllegalStateException("Cabecera HTTP de handshake WS demasiado grande")
                }
                if (headerBuf.endsWith("\r\n\r\n")) break
            }
            val headersText = headerBuf.toString()
            val lines = headersText.split("\r\n")
            val statusLine = lines.firstOrNull().orEmpty()
            if (!statusLine.startsWith("HTTP/1.1 101", ignoreCase = true) &&
                !statusLine.startsWith("HTTP/1.0 101", ignoreCase = true)
            ) {
                throw IllegalStateException("Handshake WS falló: $statusLine")
            }
            val expectedAccept = base64Encode(
                MessageDigest.getInstance("SHA-1")
                    .digest("${secKey}258EAFA5-E914-47DA-95CA-C5AB0DC85B11".toByteArray(StandardCharsets.US_ASCII))
            )
            val acceptHeader = lines.firstOrNull {
                it.startsWith("sec-websocket-accept:", ignoreCase = true)
            }?.substringAfter(':')?.trim()
            if (acceptHeader != expectedAccept) {
                throw IllegalStateException("Sec-WebSocket-Accept inválido del servidor relay")
            }
            return socket
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun escribirFrameWs(os: OutputStream, opcodeConFin: Int, payload: ByteArray) {
        val maskKey = ByteArray(4).also { SecureRandom().nextBytes(it) }
        val masked = ByteArray(payload.size)
        for (i in payload.indices) {
            masked[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
        }

        val frame = ByteBuffer.allocate(10 + masked.size)
        frame.put(opcodeConFin.toByte())

        val len = payload.size
        when {
            len <= 125 -> {
                frame.put((0x80 or len).toByte()) // MASK bit = 1
            }
            len <= 65535 -> {
                frame.put((0x80 or 126).toByte())
                frame.putShort(len.toShort())
            }
            else -> {
                frame.put((0x80 or 127).toByte())
                frame.putLong(len.toLong())
            }
        }
        frame.put(maskKey)
        frame.put(masked)

        os.write(frame.array(), 0, frame.position())
        os.flush()
    }

    private fun escribirFrameTextoWs(os: OutputStream, texto: String) {
        escribirFrameWs(os, 0x81, texto.toByteArray(StandardCharsets.UTF_8))
    }

    private fun leerFrameWs(isStream: InputStream, os: OutputStream? = null): String? {
        val acumulado = java.io.ByteArrayOutputStream()
        val maxFrameBytes = 256 * 1024L
        var esperandoContinuacion = false

        while (true) {
            val b1 = isStream.read()
            if (b1 == -1) return null
            val b2 = isStream.read()
            if (b2 == -1) return null

            val fin = (b1 and 0x80) != 0
            val opcode = b1 and 0x0F
            val isMasked = (b2 and 0x80) != 0
            var payloadLen = (b2 and 0x7F).toLong()

            if (payloadLen == 126L) {
                val h = isStream.read()
                val l = isStream.read()
                if (h == -1 || l == -1) return null
                payloadLen = ((h shl 8) or l).toLong()
            } else if (payloadLen == 127L) {
                var len = 0L
                for (i in 0 until 8) {
                    val b = isStream.read()
                    if (b == -1) return null
                    len = (len shl 8) or (b.toLong() and 0xFF)
                }
                payloadLen = len
            }

            if (payloadLen < 0L || payloadLen > maxFrameBytes) return null
            val lenInt = payloadLen.toInt()
            if (acumulado.size() + lenInt > maxFrameBytes) return null

            val maskKey = if (isMasked) {
                val key = ByteArray(4)
                var read = 0
                while (read < 4) {
                    val r = isStream.read(key, read, 4 - read)
                    if (r == -1) return null
                    read += r
                }
                key
            } else null

            val data = ByteArray(lenInt)
            var totalLeido = 0
            while (totalLeido < data.size) {
                val r = isStream.read(data, totalLeido, data.size - totalLeido)
                if (r == -1) return null // EOF prematuro: nunca devolver datos truncados
                totalLeido += r
            }

            if (maskKey != null) {
                for (i in data.indices) {
                    data[i] = (data[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                }
            }

            when (opcode) {
                0x8 -> return null // CLOSE frame
                0x9 -> {
                    // Responder PING con PONG (payload limitado a 125B por RFC 6455)
                    if (os != null && data.size <= 125) {
                        runCatching { escribirFrameWs(os, 0x8A, data) }
                    }
                    continue
                }
                0xA -> continue // PONG frame
                0x1, 0x2 -> {
                    acumulado.reset()
                    acumulado.write(data)
                    if (fin) {
                        return String(acumulado.toByteArray(), StandardCharsets.UTF_8)
                    }
                    esperandoContinuacion = true
                }
                0x0 -> {
                    if (!esperandoContinuacion) return null
                    acumulado.write(data)
                    if (fin) {
                        return String(acumulado.toByteArray(), StandardCharsets.UTF_8)
                    }
                }
                else -> return null
            }
        }
    }

    private fun sha256Hex(input: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(input.toByteArray(StandardCharsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun base64Encode(bytes: ByteArray): String {
        return java.util.Base64.getEncoder().encodeToString(bytes)
    }

    private fun base64Decode(str: String): ByteArray {
        return java.util.Base64.getDecoder().decode(str.trim())
    }
}
