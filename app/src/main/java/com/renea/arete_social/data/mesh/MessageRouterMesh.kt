package com.renea.arete_social.data.mesh

import com.renea.arete_social.domain.mesh.CanalMichiPrivado
import com.renea.arete_social.domain.mesh.ConexionMichiPrivada

import android.util.Log
import com.renea.arete_social.data.crypto.EstadoVerificacionIdentidad
import com.renea.arete_social.data.crypto.GestorIdentidadEcdsa
import com.renea.arete_social.data.crypto.PinesIdentidad
import com.renea.arete_social.data.local.outbox.GestorOutboxLocal
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.MichiPrivateChannel
import com.renea.arete_social.domain.mesh.MichiPrivateLease
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

private const val TAG                          = "MessageRouter"
private const val VENTANA_EXPIRACION_DEDUP_MS  = 5 * 60_000L   // 5 minutos (caché memoria)
private const val MAX_EDAD_PAQUETE_MS          = 24 * 3600 * 1000L // 24 horas (límite anti-replay)
private const val INTERVALO_LIMPIEZA_MS        = 2 * 60_000L   // Limpieza periódica cada 2 min
private const val MAX_OUTBOX_SIZE              = 500           // Límite de la bandeja de salida fuera de línea

/**
 * Motor de enrutamiento para la red mallada (Mesh) de AntiRed.
 *
 * ## Responsabilidades
 * - **Deduplicación multinivel**: Caché en memoria + deduplicación persistente SQLite (anti-replay 24h).
 * - **Validación y decremento de TTL**: Máximo 7 saltos (6 retransmisiones).
 * - **Entrega local**: Mensajes dirigidos al usuario o canal actual.
 * - **Flooding controlado**: Jitter desincronizado, exclusión del peer emisor y relay probabilístico.
 * - **Mitigación TOFU y Anuncio IDENT v2**: Autenticación criptográfica de claves públicas.
 * - **Store-and-Forward**: Cola Outbox persistente ante desconexión de peers.
 */
class MessageRouterMesh(
    private val usuarioIdProveedor: () -> String?,
    private val gestorIdentidad: GestorIdentidadEcdsa? = null,
    private val pinesIdentidad: PinesIdentidad,
    private val resolverClaveRemota: (suspend (String) -> String?)? = null,
    private val e2eePubProveedor: (() -> String?)? = null,
    private val gestorOutboxLocal: GestorOutboxLocal? = null,
    private val resolverIdentidad: com.renea.arete_social.domain.repository.ResolverIdentidad? = null,
    cifradorE2ee: com.renea.arete_social.domain.crypto.CifradorE2ee? = null,
    private val puedeAnunciarIdentidad: () -> Boolean = { true },
    private val chatGrupalRestringido: suspend (String) -> Boolean = { false }
) : MessageRouter, IdentidadSesionGatt, RecepcionRelayMesh, CanalMichiPrivado {

    private val cifradorMichi = cifradorE2ee
    private val proteccion = cifradorE2ee?.let(::ProteccionMesh)
    internal var recibirDirecto: (suspend (PaqueteMesh) -> Boolean)? = null
    internal var recibirComunidadRelay: (suspend (PaqueteMesh) -> ResultadoComunidadRelay)? = null
    /** Persistencia local de difusiones (grupal/lugar/evento) delegada al repositorio de mensajes. */
    internal var guardarDifusionLocal: (suspend (PaqueteMesh, String) -> Unit)? = null
    private val paquetesVistos     = ConcurrentHashMap<String, Long>()
    private val mensajesPendientes = ConcurrentHashMap<String, PaqueteMesh>()
    private val peers              = ConcurrentHashMap<String, PeerConnection>()
    private val intervaloCargaLan = Mutex()
    private data class EntradaMacUsuario(val usuarioId: String, val expiracionMs: Long)
    private val macParaUsuario     = ConcurrentHashMap<String, EntradaMacUsuario>()
    private val TTL_MAC_MS         = 60_000L // 1 minuto de expiración

    private class TokenBucket(var tokens: Double, var ultimo: Long)
    private val buckets = ConcurrentHashMap<String, TokenBucket>()
    private val gameBuckets = ConcurrentHashMap<String, TokenBucket>()
    private val RATE_TOKENS_POR_SEG = 15.0
    private val BURST_TOKENS        = 40.0
    private val RATE_TOKENS_JUEGO_POR_SEG = 60.0
    private val BURST_TOKENS_JUEGO        = 120.0

    private val ecoMulaVentana = ConcurrentHashMap<String, Long>()
    private val VENTANA_SUPRESION_MULA_MS = 10_000L // 10 segundos para supresión anti-mula

    private val MAX_OUTBOX_PROPIOS = 300
    private val MAX_OUTBOX_AJENOS  = 200

    private fun permitir(origen: String, esJuegoRapidoHmac: Boolean = false): Boolean {
        val ahora = System.nanoTime()
        val tabla = if (esJuegoRapidoHmac) gameBuckets else buckets
        val tasa = if (esJuegoRapidoHmac) RATE_TOKENS_JUEGO_POR_SEG else RATE_TOKENS_POR_SEG
        val burst = if (esJuegoRapidoHmac) BURST_TOKENS_JUEGO else BURST_TOKENS
        // H-13: Podar buckets antiguos si la tabla crece demasiado
        if (tabla.size > 150) {
            val limiteNano = ahora - 60_000_000_000L
            tabla.entries.removeIf { it.value.ultimo < limiteNano }
        }
        val b = tabla.getOrPut(origen) { TokenBucket(burst, ahora) }
        synchronized(b) {
            b.tokens = minOf(burst, b.tokens + (ahora - b.ultimo) / 1e9 * tasa)
            b.ultimo = ahora
            if (b.tokens < 1.0) return false
            b.tokens -= 1.0
            return true
        }
    }

    override fun usuarioAutenticadoDe(mac: String): String? {
        val entrada = macParaUsuario[mac] ?: return null
        if (System.currentTimeMillis() > entrada.expiracionMs) {
            macParaUsuario.remove(mac)
            return null
        }
        return entrada.usuarioId
    }

    override fun coincidenIdsPublic(id1: String?, id2: String?): Boolean = coincidenIds(id1, id2)

    override fun miClavePublicaEcdsa(): String? = gestorIdentidad?.obtenerClavePublicaBase64()

    override fun firmarDatosSesionGatt(datos: ByteArray): String? =
        gestorIdentidad?.firmar(String(datos, Charsets.UTF_8))

    override fun verificarFirmaSesionGatt(datos: ByteArray, firma: String, clavePublica: String): Boolean =
        gestorIdentidad?.verificarFirma(String(datos, Charsets.UTF_8), firma, clavePublica) ?: false

    override fun validarPinSesionGatt(usuarioId: String, clavePublica: String): Boolean {
        val pinActual = pinesIdentidad.obtener(usuarioId)
        val estadoPin = pinesIdentidad.obtenerEstado(usuarioId)
        if (estadoPin == EstadoVerificacionIdentidad.ALERTA_CONFLICTO) return false
        if (pinActual != null && pinActual != clavePublica) {
            clavesSospechosasRecientes[usuarioId] = clavePublica
            if (estadoPin != EstadoVerificacionIdentidad.VERIFICADO) {
                pinesIdentidad.actualizarEstado(usuarioId, EstadoVerificacionIdentidad.ALERTA_CONFLICTO)
            }
            scope.launch { _alertaClaveTofu.emit(usuarioId) }
            return false
        }
        return true
    }

    override suspend fun registrarSesionGattAutenticada(mac: String, usuarioId: String, clavePublica: String): Boolean {
        if (!validarPinSesionGatt(usuarioId, clavePublica)) return false
        if (pinesIdentidad.obtener(usuarioId) == null) {
            val remota = resolverClaveRemota?.invoke(usuarioId)
            if (remota != null && remota != clavePublica) {
                pinesIdentidad.fijar(usuarioId, remota, EstadoVerificacionIdentidad.VERIFICADO)
                clavesSospechosasRecientes[usuarioId] = clavePublica
                scope.launch { _alertaClaveTofu.emit(usuarioId) }
                return false
            }
            val estado = if (remota == clavePublica) {
                EstadoVerificacionIdentidad.VERIFICADO
            } else {
                EstadoVerificacionIdentidad.NO_VERIFICADO
            }
            pinesIdentidad.fijar(usuarioId, clavePublica, estado)
        }
        macParaUsuario[mac] = EntradaMacUsuario(usuarioId, System.currentTimeMillis() + TTL_MAC_MS)
        return true
    }

    override fun renovarSesionGatt(mac: String, usuarioId: String) {
        if (usuarioAutenticadoDe(mac) == usuarioId) {
            macParaUsuario[mac] = EntradaMacUsuario(usuarioId, System.currentTimeMillis() + TTL_MAC_MS)
        }
    }

    override fun limpiarSesionGatt(mac: String) {
        macParaUsuario.remove(mac)
    }

    private val _paquetesEntrantes = MutableSharedFlow<PaqueteMesh>(
        replay              = 0,
        extraBufferCapacity = 256
    )

    /**
     * §2.1 — Alerta TOFU: se emite cuando la clave pública de un peer conocido cambia o entra
     * en conflicto con el pin previamente verificado. El valor es el `remitenteId`.
     */
    private val _alertaClaveTofu = MutableSharedFlow<String>(
        replay              = 1,
        extraBufferCapacity = 8
    )
    override val alertaClaveTofu: kotlinx.coroutines.flow.SharedFlow<String> = _alertaClaveTofu.asSharedFlow()

    /** Clave pública de firma más reciente que provocó alerta TOFU, para poder confiar en ella si el usuario lo confirma */
    private val clavesSospechosasRecientes = java.util.concurrent.ConcurrentHashMap<String, String>()

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val _peersConectados = MutableStateFlow(0)
    override val peersConectados: StateFlow<Int> = _peersConectados.asStateFlow()

    private val _peersLocalesConectados = MutableStateFlow(0)
    override val peersLocalesConectados: StateFlow<Int> = _peersLocalesConectados.asStateFlow()

    internal data class RutaLocalDisponible(val cuenta: String, val destinatario: String, val canal: String)

    private val _rutasLocalesDisponibles = MutableSharedFlow<RutaLocalDisponible>(extraBufferCapacity = 32)
    internal val rutasLocalesDisponibles = _rutasLocalesDisponibles.asSharedFlow()

    private fun actualizarConteoPeers() {
        _peersConectados.value = peers.size
        _peersLocalesConectados.value = peers.values.count {
            canalDePeer(it) != "internet" && it.estaConectado()
        }
    }

    init {
        scope.launch {
            while (isActive) {
                delay(INTERVALO_LIMPIEZA_MS)
                limpiarPaquetesExpirados()
            }
        }
    }

    private fun coincidenIds(id1: String?, id2: String?): Boolean {
        if (id1 == null || id2 == null) return false
        val u1 = id1.trim().lowercase()
        val u2 = id2.trim().lowercase()
        if (u1 == u2 || u1.replace("-", "") == u2.replace("-", "")) return true
        val resolver = resolverIdentidad ?: return false
        if (resolver.esMio(id1) && resolver.esMio(id2)) return true
        val ik1 = resolver.ikDe(id1) ?: id1
        val ik2 = resolver.ikDe(id2) ?: id2
        if (ik1.equals(ik2, ignoreCase = true)) return true
        val uid1 = resolver.usuarioDe(id1) ?: id1
        val uid2 = resolver.usuarioDe(id2) ?: id2
        val nu1 = uid1.replace("-", "").trim().lowercase()
        val nu2 = uid2.replace("-", "").trim().lowercase()
        return nu1.isNotEmpty() && nu1 == nu2
    }

    private data class MichiLink(val lease: MichiPrivateLease, val firmaLocal: String, val firmaRemota: String,
        val cifradoRemoto: String, val recibir: suspend (String) -> Unit)
    @Volatile private var michiLink: MichiLink? = null

    private fun claveMichiVerificada(owner: String): String? = runCatching {
        if (tieneAlertaTofu(owner) || pinesIdentidad.obtenerEstado(owner) != EstadoVerificacionIdentidad.VERIFICADO) null
        else pinesIdentidad.obtener(owner)
    }.getOrNull()

    private fun claveMichiCifrado(owner: String): String? = runCatching {
        val cipher = cifradorMichi ?: return null
        if (!MichiPrivateChannel.verifiedEncryption(cipher.obtenerOrigenClavePublicaConocida(owner))) null
        else cipher.obtenerClavePublicaConocida(owner)
    }.getOrNull()

    /** Read-only readiness hint, not an authorization or proof of remote pet identity. */
    override fun michiPeerReady(local: String, remote: String): Boolean =
        usuarioIdProveedor() == local && MichiPrivateChannel.owners(local, remote) &&
            claveMichiVerificada(remote) != null && claveMichiCifrado(remote) != null &&
            candidatosPara(remote).any { peer ->
                val d = peer.dispositivo
                peer.estaConectado() && MichiPrivateChannel.localTransport(canalDePeer(peer)) &&
                    listOfNotNull(d.id, d.macAddress).any { usuarioAutenticadoDe(it) == remote }
            }

    /** Only an explicit foreground feature session may call this. No automatic subscription.
     * permitted must check current friendship, block state, foreground and local authorization.
     * The caller MUST validate structured messages and bilateral consent before durable storage. */
    private class MichiConnection(override val localKey: String, override val remoteKey: String,
        private val valid: () -> Boolean, private val send: suspend (String) -> Boolean,
        private val signer: (String) -> String?,
        private val finish: () -> Unit) : ConexionMichiPrivada {
        override fun live() = valid()
        override suspend fun transmit(clear: String) = send(clear)
        override fun sign(data: String) = signer(data)
        override fun close() = finish()
    }

    @Synchronized override fun abrirMichiPrivado(local: String, remote: String,
        permitted: () -> Boolean, recibir: suspend (String) -> Unit): ConexionMichiPrivada? {
        // El intercambio Michi sigue siendo experimental: ningún llamador puede abrirlo en release.
        if (!com.renea.arete_social.BuildConfig.DEBUG) return null
        if (usuarioIdProveedor() != local || gestorIdentidad == null || !MichiPrivateChannel.owners(local, remote)) return null
        val localKey = gestorIdentidad.obtenerClavePublicaBase64() ?: return null
        val firma = claveMichiVerificada(remote) ?: return null
        val cifrado = claveMichiCifrado(remote) ?: return null
        val lease = MichiPrivateLease(local, remote, System.currentTimeMillis(), permitted)
        if (!lease.live(System.currentTimeMillis())) return null
        cerrarMichiPrivado()
        val link = MichiLink(lease, localKey, firma, cifrado, recibir)
        michiLink = link
        return MichiConnection(localKey, firma, { michiVigente(link) },
            { clear -> enviarMichiPrivado(link, clear) },
            { data -> if (michiVigente(link)) gestorIdentidad.firmar(data) else null },
            { synchronized(this) { if (michiLink === link) cerrarMichiPrivado() } })
    }
    @Synchronized private fun cerrarMichiPrivado() {
        michiLink?.lease?.close()
        michiLink = null
    }
    private fun michiVigente(link: MichiLink): Boolean {
        val lease = link.lease
        val valid = com.renea.arete_social.BuildConfig.DEBUG && michiLink === link &&
            usuarioIdProveedor() == lease.local && lease.live(System.currentTimeMillis()) &&
            gestorIdentidad?.obtenerClavePublicaBase64() == link.firmaLocal &&
            claveMichiVerificada(lease.remote) == link.firmaRemota && claveMichiCifrado(lease.remote) == link.cifradoRemoto
        if (!valid) lease.close()
        return valid
    }
    private fun origenMichi(peer: PeerConnection, origin: String): Boolean =
        peer.dispositivo.id == origin || peer.dispositivo.macAddress == origin

    private suspend fun recibirMichiPrivado(p: PaqueteMesh, origin: String?) {
        val link = michiLink ?: return
        val lease = link.lease
        val gi = gestorIdentidad ?: return
        val cipher = cifradorMichi ?: return
        if (origin == null || !michiVigente(link) || !MichiPrivateChannel.accepts(p, lease.local, lease.remote, System.currentTimeMillis()) ||
            p.clavePublicaRemitente != link.firmaRemota || usuarioAutenticadoDe(origin) != lease.remote ||
            peers.values.none { it.estaConectado() && MichiPrivateChannel.localTransport(canalDePeer(it)) && origenMichi(it, origin) } ||
            !permitir(origin)) return
        if (!gi.verificarFirma(p.datosFirmados(), p.firma ?: return, link.firmaRemota)) return
        val clear = runCatching { cipher.descifrarVerificado(p.contenido, link.cifradoRemoto, lease.local, lease.remote, lease.local, MichiPrivateChannel.ID) }.getOrNull() ?: return
        if (clear.length !in 1..MichiPrivateChannel.MAX_CLEAR || !michiVigente(link) || !lease.claim(p.id, System.currentTimeMillis())) return
        if (michiVigente(link)) link.recibir(clear) // no general SharedFlow, no relay, no outbox
    }

    /** Directed local delivery only. true = link accepted frame, NOT social receipt. */
    private suspend fun enviarMichiPrivado(link: MichiLink, clear: String): Boolean {
        val lease = link.lease
        val cipher = cifradorMichi ?: return false
        if (clear.length !in 1..MichiPrivateChannel.MAX_CLEAR || !michiVigente(link)) return false
        val encrypted = runCatching { cipher.cifrar(clear, link.cifradoRemoto, lease.local, lease.remote, MichiPrivateChannel.ID) }.getOrNull() ?: return false
        val packet = firmarPropio(PaqueteMesh(java.util.UUID.randomUUID().toString(), MichiPrivateChannel.ID,
            lease.local, lease.remote, encrypted, ttl = 1))
        if (!MichiPrivateChannel.accepts(packet, lease.remote, lease.local, System.currentTimeMillis()) ||
            !michiVigente(link) || !lease.claim(packet.id, System.currentTimeMillis())) return false
        for (peer in candidatosPara(lease.remote)) {
            val d = peer.dispositivo
            if (!MichiPrivateChannel.localTransport(canalDePeer(peer)) ||
                listOfNotNull(d.id, d.macAddress).none { usuarioAutenticadoDe(it) == lease.remote }) continue
            if (!michiVigente(link)) return false
            // Do not automatically try another link after an ambiguous failure.
            return try { peer.enviar(packet) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { false }
        }
        return false
    }

    override suspend fun enrutar(paquete: PaqueteMesh, origenMac: String?) {
        enrutarInterno(paquete, origenMac)
    }

    override suspend fun recibirDesdeRelay(paquete: PaqueteMesh): Boolean =
        enrutarInterno(paquete, "internet:relay")

    override suspend fun recibirSincronizacionDesdeRelay(paquete: PaqueteMesh): ResultadoComunidadRelay {
        if (!paquete.chatId.startsWith(ProtocoloCanalesMesh.CANAL_COMMUNITY_SYNC_PREFIX)) {
            return ResultadoComunidadRelay.INVALIDO
        }
        val consumidor = recibirComunidadRelay ?: return ResultadoComunidadRelay.RECUPERABLE
        var resultado = ResultadoComunidadRelay.INVALIDO
        enrutarInterno(paquete, "internet:relay") {
            resultado = if (it == null) ResultadoComunidadRelay.RECUPERABLE else consumidor(it)
        }
        return resultado
    }

    override suspend fun verificarPresenciaGatt(paquete: PaqueteMesh, mac: String): Boolean =
        enrutarInterno(paquete, mac)

    private suspend fun enrutarInterno(
        paquete: PaqueteMesh,
        origenMac: String?,
        consumirComunidadRelay: (suspend (PaqueteMesh?) -> Unit)? = null
    ): Boolean {
        if (paquete.chatId == ProtocoloCanalesMesh.CANAL_GATT_AUTH) return false
        if (paquete.chatId == MichiPrivateChannel.ID) {
            recibirMichiPrivado(paquete, origenMac)
            return false // Transport receipt is NOT a confirmed social encounter.
        }
        val miId = usuarioIdProveedor()
        val esPropio = coincidenIds(paquete.remitenteId, miId)
        if (!esPropio && miId == null && (gestorIdentidad != null || consumirComunidadRelay != null)) {
            consumirComunidadRelay?.invoke(null)
            return false
        }
        val esArchivoLan = ProtocoloCanalesMesh.esCanalSoloLan(paquete.chatId)
        if (esArchivoLan && (origenMac?.startsWith("wifi:") != true || !coincidenIds(paquete.destinatarioId, miId))) {
            return false
        }
        if (paquete.chatId.startsWith(ProtocoloCanalesMesh.CANAL_FOTOS_MURO_LAN_PREFIX) &&
            (gestorIdentidad == null || proteccion == null || paquete.saltosRealizados != 0 ||
                !coincidenIds(origenMac?.removePrefix("wifi:"), paquete.remitenteId))
        ) return false
        if (!esPropio && proteccion?.requiereSobre(paquete) == true && !proteccion.tieneSobre(paquete)) return false
        val receptor = recibirDirecto.takeIf {
            !esPropio && origenMac != null && coincidenIds(paquete.destinatarioId, miId) &&
                (paquete.chatId.startsWith("local-dm-") || paquete.chatId == ProtocoloCanalesMesh.CANAL_RECIBO_DM)
        }

        val esJuegoRapidoHmac = paquete.firma?.startsWith("HMAC1:") == true && esPaqueteRapidoJuego(paquete)
        // M-02: Rate limit por origen para mitigar inundación y DoS de verificación ECDSA
        if (origenMac != null && !permitir(origenMac, esJuegoRapidoHmac)) {
            Log.w(TAG, "Cuota del par superada; paquete descartado")
            consumirComunidadRelay?.invoke(null)
            return false
        }

        // M-02: Clave de deduplicación compuesta (remitenteId:id) para evitar que terceros secuestren IDs
        val claveDedupe = "${paquete.remitenteId}:${paquete.id}"
        val difusionReintentable = !esPropio && origenMac != null && paquete.destinatarioId == null &&
            (paquete.reintentoDifusion ?: 0) in 1 until com.renea.arete_social.data.local.outbox.MAX_INTENTOS_OUTBOX &&
            RepositorioMensajesHibrido.esDifusionChat(paquete) && !chatGrupalRestringido(paquete.chatId)

        // 0. Consulta barata de duplicado en memoria
        val visto = paquetesVistos[claveDedupe]
        if (consumirComunidadRelay == null && receptor == null && visto != null &&
            (!difusionReintentable || System.currentTimeMillis() - visto < 8_000L)
        ) {
            Log.d(TAG, "Paquete duplicado en memoria, descartado")
            return false
        }

        val esEfimeroDirecto = paquete.ttl <= 1 && esCanalEfimero(paquete.chatId)

        // 0b. Consulta persistente SQLite (omitida en canales efímeros TTL 1 para evitar latencia de disco por tick)
        if (consumirComunidadRelay == null && receptor == null && !esEfimeroDirecto && !difusionReintentable &&
            gestorOutboxLocal?.esPaqueteVisto(claveDedupe) == true
        ) {
            Log.d(TAG, "Paquete duplicado en historial persistente, descartado")
            return false
        }

        // Un paquete que llega POR LA RED diciendo ser mío es un eco o falsificación: nunca se firma ni procesa
        if (esPropio && origenMac != null) {
            Log.d(TAG, "Paquete propio devuelto por la red, ignorado")
            return false
        }

        // 1. Validación estructural de paquetes ajenos (rechaza futuros y edad > 24h)
        if (!esPropio && !estructuraValida(paquete)) {
            Log.w(TAG, "Paquete con estructura o timestamp inválido, descartado")
            return false
        }

        if (paquete.chatId == ProtocoloCanalesMesh.CANAL_SENALES_MESH &&
            esPublicacionPerfilLegada(paquete.contenido)
        ) return false

        // 1b. Firma criptográfica (obligatoria en paquetes ajenos)
        var paqueteProcesado = paquete
        if (gestorIdentidad != null) {
            if (esPropio) {
                if (paquete.firma == null) {
                    paqueteProcesado = firmarPropio(paquete)
                }
            } else {
                val firma = paquete.firma
                val clavePublicaMsg = paquete.clavePublicaRemitente
                var clavePublica = clavePublicaMsg
                val aceptaHmac = firma != null && firma.startsWith("HMAC1:") && esPaqueteRapidoJuego(paquete)
                if (paquete.chatId == ProtocoloCanalesMesh.CANAL_RECIBO_DM &&
                    pinesIdentidad.obtener(paquete.remitenteId) == null &&
                    resolverClaveRemota?.invoke(paquete.remitenteId) == null
                ) return false
                val valida = if (aceptaHmac) {
                    val pinHmac = pinesIdentidad.obtener(paquete.remitenteId)
                    val estadoHmac = pinesIdentidad.obtenerEstado(paquete.remitenteId)
                    if (pinHmac != null && estadoHmac != EstadoVerificacionIdentidad.ALERTA_CONFLICTO &&
                        gestorIdentidad.verificarHmac(paquete.datosFirmados(), firma!!, pinHmac)
                    ) {
                        clavePublica = pinHmac
                        true
                    } else {
                        false
                    }
                } else {
                    firma != null && clavePublicaMsg != null &&
                        gestorIdentidad.verificarFirma(
                            datos = paquete.datosFirmados(),
                            firmaBase64 = firma,
                            clavePublicaBase64 = clavePublicaMsg
                        )
                }
                if (!valida || clavePublica == null) {
                    Log.w(TAG, "Paquete sin firma válida, descartado")
                    return false
                }

                // TOFU: verificación contra PinesIdentidad local (si HMAC ya validó contra pinHmac, ya está verificado)
                val aceptar = if (aceptaHmac) {
                    true
                } else {
                    val pin = pinesIdentidad.obtener(paquete.remitenteId)
                    when {
                        pin != null -> {
                            val estadoActual = pinesIdentidad.obtenerEstado(paquete.remitenteId)
                            if (pin == clavePublica) {
                                if (estadoActual == EstadoVerificacionIdentidad.ALERTA_CONFLICTO) {
                                    // La clave coincide con el pin almacenado; restablecer estado para limpiar conflicto previo
                                    pinesIdentidad.actualizarEstado(paquete.remitenteId, EstadoVerificacionIdentidad.NO_VERIFICADO)
                                }
                                val remota = resolverClaveRemota?.invoke(paquete.remitenteId)
                                if (remota != null && remota == clavePublica) {
                                    pinesIdentidad.actualizarEstado(paquete.remitenteId, EstadoVerificacionIdentidad.VERIFICADO)
                                }
                                true
                            } else {
                                // S-02: La clave no coincide con el pin almacenado.
                                // NUNCA sobreescribir el pin automáticamente, ni para identidades NO_VERIFICADO ni VERIFICADO.
                                // Un cambio de clave requiere confirmación explícita del usuario vía confiarEnNuevaIdentidad.
                                Log.w(TAG, "Conflicto TOFU: la clave no coincide con el pin fijado; paquete rechazado")
                                false
                            }
                        }
                        else -> {
                            // Primer contacto
                            val remota = resolverClaveRemota?.invoke(paquete.remitenteId)
                            if (remota != null) {
                                if (remota == clavePublica) {
                                    pinesIdentidad.fijar(paquete.remitenteId, clavePublica, EstadoVerificacionIdentidad.VERIFICADO)
                                    true
                                } else {
                                    // Conflicto directo: clave ilegítima.
                                    pinesIdentidad.fijar(paquete.remitenteId, remota, EstadoVerificacionIdentidad.VERIFICADO)
                                    Log.w(TAG, "Conflicto TOFU en el primer contacto; se fija la clave verificada")
                                    false
                                }
                            } else {
                                // Primer contacto offline: aceptar provisionalmente como NO_VERIFICADO
                                pinesIdentidad.fijar(paquete.remitenteId, clavePublica, EstadoVerificacionIdentidad.NO_VERIFICADO)
                                true
                            }
                        }
                    }
                }

                if (!aceptar) {
                    Log.w(TAG, "La clave no coincide con la identidad fijada; paquete descartado")
                    clavesSospechosasRecientes[paquete.remitenteId] = clavePublica
                    if (pinesIdentidad.obtenerEstado(paquete.remitenteId) != EstadoVerificacionIdentidad.VERIFICADO) {
                        pinesIdentidad.actualizarEstado(paquete.remitenteId, EstadoVerificacionIdentidad.ALERTA_CONFLICTO)
                    }
                    scope.launch { _alertaClaveTofu.emit(paquete.remitenteId) }
                    consumirComunidadRelay?.invoke(null)
                    return false
                }

                // H-04 + H-GPS + S-01: Asignar MAC a remitente verificado SOLO si:
                // 1. El paquete viene directo (saltosRealizados == 0).
                // 2. El paquete está explícitamente dirigido a este nodo (destinatarioId == miId).
                // 3. El timestamp es fresco (<= 60s), impidiendo el replay de paquetes antiguos o de chats grupales.
                val ahoraMs = System.currentTimeMillis()
                val esDirectoYParaMi = coincidenIds(paquete.destinatarioId, miId)
                val esTimestampFresco = Math.abs(ahoraMs - paquete.timestamp) <= 60_000L

                if (origenMac != null && paquete.saltosRealizados == 0 && esDirectoYParaMi && esTimestampFresco) {
                    val exp = ahoraMs + TTL_MAC_MS
                    macParaUsuario[origenMac] = EntradaMacUsuario(paquete.remitenteId, exp)
                }
            }
        }

        // Los DMs repetidos deben volver a emitir su recibo, pero solo tras verificar firma y disco.
        if (receptor != null) return receptor(paqueteProcesado)

        if (paquete.chatId == "DIRECTO" && paquete.contenido in setOf("[PING_DIRECTO]", "[PING_DIRECTO:VISIBLE]")) {
            return gestorIdentidad != null && !esPropio && paquete.ttl == 1 && paquete.saltosRealizados == 0 &&
                origenMac != null && usuarioAutenticadoDe(origenMac) == paquete.remitenteId &&
                coincidenIds(paquete.destinatarioId, miId) &&
                kotlin.math.abs(System.currentTimeMillis() - paquete.timestamp) <= 60_000L &&
                paquetesVistos.putIfAbsent(claveDedupe, System.currentTimeMillis()) == null
        }

        // 1c. Los chats grupales restringidos nunca aceptan difusión en claro ni paquetes sin sobre protegido.
        val esDifusionAjena = !esPropio && paqueteProcesado.destinatarioId == null
        if (!esPropio && chatGrupalRestringido(paqueteProcesado.chatId) &&
            (paqueteProcesado.destinatarioId == null || (proteccion != null && !proteccion.tieneSobre(paqueteProcesado)))
        ) {
            return false
        }

        // 1d. Entrega local: para mí, o difusión (grupal/lugar/evento).
        val esParaMi = paqueteProcesado.destinatarioId == null || coincidenIds(paqueteProcesado.destinatarioId, miId)
        val entrega = if (esParaMi && !paqueteProcesado.contenido.startsWith("[PING_DIRECTO")) {
            if (!esPropio && proteccion != null && miId != null) {
                proteccion.abrir(paqueteProcesado, miId)
            } else {
                paqueteProcesado
            }
        } else {
            null
        }

        if (consumirComunidadRelay != null) {
            // Un fallo al abrir el sobre dirigido puede depender de la disponibilidad de la clave.
            if (esParaMi) consumirComunidadRelay(entrega)
            return entrega != null
        }

        // 1e. Persistir la difusión antes de marcarla como vista: si falla el disco, el próximo
        // arribo del mismo paquete puede reintentar en vez de perderse definitivamente.
        if (entrega != null && esDifusionAjena) {
            val almacen = guardarDifusionLocal
            if (almacen != null && miId != null) {
                val guardado = try {
                    almacen(entrega, miId)
                    true
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Fallo al persistir difusión (${e.javaClass.simpleName})")
                    false
                }
                if (!guardado) {
                    Log.w(TAG, "No se pudo persistir la difusión; se reintentará")
                    return false
                }
            }
        }

        // 1f. Marcar visto atómicamente en memoria y persistir en SQLite
        if (paquetesVistos.size > 10_000) {
            // Evicción de emergencia contra ráfagas de flood DoS
            val lim = System.currentTimeMillis() - (VENTANA_EXPIRACION_DEDUP_MS / 2)
            paquetesVistos.entries.removeIf { it.value < lim }
            if (paquetesVistos.size > 10_000) {
                val primeraClave = paquetesVistos.keys().toList().take(1000)
                primeraClave.forEach { paquetesVistos.remove(it) }
            }
        }
        val ahoraVisto = System.currentTimeMillis()
        val marcado = if (difusionReintentable && visto != null) paquetesVistos.replace(claveDedupe, visto, ahoraVisto)
            else paquetesVistos.putIfAbsent(claveDedupe, ahoraVisto) == null
        if (!marcado) return false
        if (!esEfimeroDirecto && !difusionReintentable) {
            gestorOutboxLocal?.marcarPaqueteVisto(claveDedupe, System.currentTimeMillis())

            // R-01: Supresión de eco anti-mula (si este paquete ya fue visto recientemente por BLE, no retransmitir por internet)
            val ahoraMsActual = System.currentTimeMillis()
            val claveEco = "${paqueteProcesado.id}:$origenMac"
            val tiempoVisto = ecoMulaVentana[claveEco]
            if (tiempoVisto != null && (ahoraMsActual - tiempoVisto) < VENTANA_SUPRESION_MULA_MS) {
                Log.d(TAG, "Paquete suprimido por ventana anti-mula")
                return false
            }
            ecoMulaVentana[claveEco] = ahoraMsActual
        }

        if (entrega != null) _paquetesEntrantes.emit(entrega)

        // 3. Retransmitir si quedan saltos (TTL adaptativo)
        // R-01: Para canales hiperlocales de radar (<= 2 km), limitar TTL a 3 saltos para no inundar la red.
        val esHiperlocal = paqueteProcesado.chatId == "radar_general" || paqueteProcesado.chatId.startsWith("local-")
        val maxTtlPermitido = if (esHiperlocal) 3 else PaqueteMesh.TTL_POR_DEFECTO
        val ttlEntrante = paqueteProcesado.ttl.coerceAtMost(maxTtlPermitido)

        if (ttlEntrante > 1 && !esPropio && !esArchivoLan) {
            val paqueteRetransmision = paqueteProcesado.copy(
                ttl              = ttlEntrante - 1,
                saltosRealizados = paqueteProcesado.saltosRealizados + 1
            )
            reenviarConExclusion(paqueteRetransmision, origenPeerId = origenMac)
        }
        return false // Los demás canales no confirman almacenamiento durable al relay.
    }

    private fun esPublicacionPerfilLegada(contenido: String): Boolean {
        val esSenalTipada = contenido.startsWith("[SENAL:")
        val json = if (esSenalTipada) contenido.removePrefix("[SENAL:").removeSuffix("]") else contenido
        val campo = if (esSenalTipada) "tipo" else "type"
        val objeto = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject
        return (objeto?.get(campo) as? JsonPrimitive)?.content == "PUB_PERFIL"
    }

    private fun estructuraValida(p: PaqueteMesh): Boolean {
        val ahora = System.currentTimeMillis()
        // En canales efímeros (juego cercano) no se exige que el reloj de pared del emisor coincida
        // con el nuestro: dos teléfonos pueden tener minutos de diferencia y la invitación se
        // descartaba como «del futuro». La firma, el TTL 1 y la deduplicación ya protegen el canal.
        val esTimestampValido = if (esCanalEfimero(p.chatId)) {
            p.timestamp >= 0L
        } else {
            p.timestamp <= ahora + PaqueteMesh.TOLERANCIA_FUTURO_MS &&
                p.timestamp >= ahora - MAX_EDAD_PAQUETE_MS
        }
        return p.id.isNotBlank() && p.id.length <= 64 &&
            p.chatId.isNotBlank() && p.chatId.length <= 128 &&
            p.remitenteId.isNotBlank() && p.remitenteId.length <= 132 &&
            p.destinatarioId.orEmpty().length <= 132 &&
            p.contenido.length <= PaqueteMesh.MAX_CONTENIDO_MESH_CHARS &&
            esTimestampValido
    }

    override fun firmarPaquete(paquete: PaqueteMesh): PaqueteMesh = firmarPropio(paquete)

    private fun esPaqueteRapidoJuego(paquete: PaqueteMesh): Boolean =
        paquete.ttl == 1 &&
            paquete.destinatarioId != null &&
            paquete.chatId == ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH &&
            (paquete.contenido.contains("|LT|") || paquete.contenido.contains("|LS|"))

    private fun firmarPropio(paquete: PaqueteMesh): PaqueteMesh {
        val gi = gestorIdentidad ?: return paquete
        val destino = paquete.destinatarioId
        if (destino != null && esPaqueteRapidoJuego(paquete)) {
            val pinDestino = pinesIdentidad.obtener(destino)
            val estadoDestino = pinesIdentidad.obtenerEstado(destino)
            if (pinDestino != null && estadoDestino != EstadoVerificacionIdentidad.ALERTA_CONFLICTO) {
                val hmac = gi.autenticarHmac(paquete.datosFirmados(), pinDestino)
                if (hmac != null) {
                    return paquete.copy(firma = hmac, clavePublicaRemitente = "hmac1")
                }
            }
        }
        val firma = gi.firmar(paquete.datosFirmados())
        val pub = gi.obtenerClavePublicaBase64()
        return if (firma != null && pub != null) {
            paquete.copy(firma = firma, clavePublicaRemitente = pub)
        } else {
            Log.e(TAG, "No se pudo firmar el paquete: los demás nodos lo descartarán")
            paquete
        }
    }

    private fun canalDePeer(peer: PeerConnection): String = peer.transporte.canal

    private fun prepararSalida(paquete: PaqueteMesh): PaqueteMesh? {
        if (!coincidenIds(paquete.remitenteId, usuarioIdProveedor())) return paquete
        val protegido = if (proteccion == null) paquete else proteccion.proteger(paquete) ?: return null
        return if (protegido.firma == null) firmarPropio(protegido) else protegido
    }

    private fun prioridadCanal(canal: String): Int = when (canal) {
        "wifi" -> 0
        "ble" -> 1
        "internet" -> 2
        else -> 3
    }

    private fun candidatosPara(destinatarioId: String): List<PeerConnection> {
        val ahora = System.currentTimeMillis()
        val macsAutenticadas = macParaUsuario.entries
            .filter { coincidenIds(it.value.usuarioId, destinatarioId) && ahora <= it.value.expiracionMs }
            .map { it.key }
            .toSet()

        return peers.values
            .filter { peer ->
                peer.estaConectado() && (
                    coincidenIds(peer.dispositivo.usuarioId, destinatarioId) ||
                        coincidenIds(peer.dispositivo.id, destinatarioId) ||
                        (peer.dispositivo.macAddress != null && peer.dispositivo.macAddress in macsAutenticadas)
                    )
            }
            .sortedBy { prioridadCanal(canalDePeer(it)) }
    }

    override fun canalesDePeer(peerId: String): Set<String> =
        candidatosPara(peerId).map { canalDePeer(it) }.toSet()

    internal fun canalesLocalesAutenticados(peerId: String): Set<String> =
        candidatosPara(peerId).filter { esRutaLocalAutenticada(it, peerId) }.map(::canalDePeer).toSet()

    internal fun usuariosConectadosLocalmente(): List<String> =
        peers.values.mapNotNull { peer ->
            if (!peer.estaConectado()) return@mapNotNull null
            when (canalDePeer(peer)) {
                "wifi" -> peer.dispositivo.usuarioId
                "ble" -> listOfNotNull(peer.dispositivo.id, peer.dispositivo.macAddress)
                    .firstNotNullOfOrNull(::usuarioAutenticadoDe)
                else -> null
            }
        }.distinct()

    private fun esRutaLocalAutenticada(peer: PeerConnection, peerId: String): Boolean =
        when (canalDePeer(peer)) {
            // El puente LAN solo registra el par después del reto mutuo del transporte.
            "wifi" -> true
            "ble" -> listOfNotNull(peer.dispositivo.id, peer.dispositivo.macAddress)
                .any { origen -> coincidenIds(usuarioAutenticadoDe(origen), peerId) }
            else -> false
        }

    override suspend fun enviarPorTransporte(
        destinatarioId: String,
        paquete: PaqueteMesh,
        canalesPermitidos: Set<String>?
    ): Boolean {
        if (paquete.chatId == MichiPrivateChannel.ID) return false
        val fotoMuro = paquete.chatId.startsWith(ProtocoloCanalesMesh.CANAL_FOTOS_MURO_LAN_PREFIX)
        val soloLan = fotoMuro || paquete.chatId == ProtocoloCanalesMesh.CANAL_FOTOS_BITACORA_LAN
        val esJuego = ProtocoloCanalesMesh.esCanalJuegoMichi(paquete.chatId)
        if ((soloLan || esJuego) && !coincidenIds(paquete.destinatarioId, destinatarioId)) return false
        if (fotoMuro && (gestorIdentidad == null || proteccion == null ||
                !coincidenIds(paquete.remitenteId, usuarioIdProveedor()))
        ) return false
        val paqueteAEnviar = prepararSalida(paquete) ?: return false
        val candidatos = candidatosPara(destinatarioId).filter { peer ->
            val canal = canalDePeer(peer)
            (!soloLan || canal == "wifi") &&
                (!esJuego || esRutaLocalAutenticada(peer, destinatarioId)) &&
                (canalesPermitidos == null || canal in canalesPermitidos)
        }
        for (peerDirecto in candidatos) {
            if (canalDePeer(peerDirecto) == "wifi" && (
                    paquete.chatId.startsWith(ProtocoloCanalesMesh.CANAL_ARCHIVOS_LAN_PREFIX) &&
                        (paquete.contenido.startsWith("CHUNK_FILE:") || paquete.contenido.startsWith("CHUNK_FILE_V2:")) ||
                    paquete.chatId == ProtocoloCanalesMesh.CANAL_FOTOS_BITACORA_LAN &&
                        paquete.contenido.startsWith("[MEDIA_CHUNK:")
                )
            ) {
                // Como máximo 8 tramos/s en conjunto; quedan plazas en la cuota de 15 para otros canales.
                intervaloCargaLan.withLock { delay(125L) }
            }
            val exito = runCatching { peerDirecto.enviar(paqueteAEnviar) }.getOrDefault(false)
            if (exito) {
                Log.d(TAG, "Paquete dirigido enviado por ${canalDePeer(peerDirecto)}")
                return true
            }
        }
        return false
    }

    override suspend fun enviarADestino(destinatarioId: String, paquete: PaqueteMesh): Boolean {
        if (!com.renea.arete_social.domain.model.FeatureFlags.SYNC_ENVIO_DIRIGIDO) {
            return false // Flag inactivo: fallback al comportamiento estándar
        }
        return enviarPorTransporte(destinatarioId, paquete, canalesPermitidos = null)
    }

    override suspend fun reenviar(paquete: PaqueteMesh) {
        reenviarConConteo(paquete, origenPeerId = null)
    }

    override suspend fun reenviarConConfirmacion(paquete: PaqueteMesh): Boolean =
        reenviarConConteo(paquete, origenPeerId = null) > 0

    override suspend fun reenviarLocal(paquete: PaqueteMesh, canalesPermitidos: Set<String>): Boolean {
        if (paquete.chatId == ProtocoloCanalesMesh.CANAL_FOTOS_BITACORA_LAN) return false
        if (paquete.chatId.startsWith(ProtocoloCanalesMesh.CANAL_FOTOS_MURO_LAN_PREFIX)) return false
        if (ProtocoloCanalesMesh.esCanalJuegoMichi(paquete.chatId)) return false
        if (paquete.chatId == MichiPrivateChannel.ID) return false
        val paqueteAEnviar = prepararSalida(paquete) ?: return false
        var enviados = 0
        for ((_, peer) in peers) {
            val canal = canalDePeer(peer)
            if (canal != "internet" && canal in canalesPermitidos && peer.estaConectado()) {
                if (runCatching { peer.enviar(paqueteAEnviar) }.getOrDefault(false)) {
                    enviados++
                }
            }
        }
        return enviados > 0
    }

    private fun esCanalEfimero(chatId: String): Boolean =
        ProtocoloCanalesMesh.esCanalJuegoMichi(chatId) ||
            chatId.startsWith(ProtocoloCanalesMesh.CANAL_FOTOS_MURO_LAN_PREFIX) ||
            chatId == ProtocoloCanalesMesh.CANAL_VISITA_SYNC ||
            chatId == ProtocoloCanalesMesh.CANAL_AMBIENTE_SYNC ||
            chatId == ProtocoloCanalesMesh.CANAL_ENCUENTROS_MESH ||
            chatId == ProtocoloCanalesMesh.CANAL_SENALES_MESH

    suspend fun reenviarConExclusion(paquete: PaqueteMesh, origenPeerId: String? = null) {
        reenviarConConteo(paquete, origenPeerId)
    }

    private suspend fun reenviarConConteo(paquete: PaqueteMesh, origenPeerId: String? = null): Int {
        if (paquete.chatId == ProtocoloCanalesMesh.CANAL_FOTOS_BITACORA_LAN) return 0
        if (paquete.chatId.startsWith(ProtocoloCanalesMesh.CANAL_FOTOS_MURO_LAN_PREFIX)) return 0
        if (ProtocoloCanalesMesh.esCanalJuegoMichi(paquete.chatId)) return 0
        if (paquete.chatId == MichiPrivateChannel.ID) return 0
        val paqueteAEnviar = prepararSalida(paquete) ?: return 0
        // Los chats grupales restringidos nunca salen como difusión ni sin sobre dirigido PRIV:1:.
        if (chatGrupalRestringido(paqueteAEnviar.chatId) &&
            (paqueteAEnviar.destinatarioId == null || (proteccion != null && !proteccion.tieneSobre(paqueteAEnviar)))
        ) return 0

        // Relay probabilístico por densidad de red
        val probabilidad = when (peers.size) {
            in 0..3  -> 1.0
            in 4..8  -> 0.7
            in 9..15 -> 0.45
            else     -> 0.25
        }

        if (origenPeerId != null && Random.nextDouble() > probabilidad) {
            Log.d(TAG, "Paquete descartado por relay probabilístico (densidad=${peers.size})")
            return 0
        }

        // Jitter aleatorio (20..120 ms) para desincronizar retransmisiones concurrentes
        if (origenPeerId != null) {
            delay(Random.nextLong(20, 120))
        }

        var enviados = 0
        for ((clave, peer) in peers.entries.sortedBy { prioridadCanal(canalDePeer(it.value)) }) {
            val esMismoOrigen = origenPeerId != null && (
                clave == origenPeerId ||
                (origenPeerId.startsWith("internet:") && canalDePeer(peer) == "internet") ||
                clave.equals(origenPeerId, ignoreCase = true) ||
                clave.endsWith(origenPeerId, ignoreCase = true) ||
                peer.dispositivo.macAddress?.equals(origenPeerId, ignoreCase = true) == true
            )
            if (!esMismoOrigen) {
                if (origenPeerId != null && canalDePeer(peer) == "internet") {
                    scope.launch { runCatching { peer.enviar(paqueteAEnviar) } }
                    continue
                }
                if (runCatching { peer.enviar(paqueteAEnviar) }.getOrDefault(false)) {
                    enviados++
                }
            }
        }

        if (enviados > 0) {
            Log.d(TAG, "Paquete reenviado a $enviados pares (TTL=${paqueteAEnviar.ttl})")
            mensajesPendientes.remove(paqueteAEnviar.id)
        } else if (!esCanalEfimero(paqueteAEnviar.chatId)) {
            // M-02: Store-and-Forward separado para mensajes propios vs ajenos (nunca balizas efímeras de juegos/llamadas)
            val miId = usuarioIdProveedor()
            val esPropio = coincidenIds(paqueteAEnviar.remitenteId, miId)
            val maxPermitido = if (esPropio) MAX_OUTBOX_PROPIOS else MAX_OUTBOX_AJENOS
            val pendientesTipo = mensajesPendientes.values.count { coincidenIds(it.remitenteId, miId) == esPropio }
            if (pendientesTipo < maxPermitido) {
                mensajesPendientes[paqueteAEnviar.id] = paqueteAEnviar
                Log.d(TAG, "Paquete guardado en Outbox (sin pares conectados)")
            }
        }
        return enviados
    }

    override fun paquetesEntrantes(chatId: String): Flow<PaqueteMesh> =
        _paquetesEntrantes.filter { it.chatId == chatId }

    override fun todosLosPaquetesEntrantes(): Flow<PaqueteMesh> =
        _paquetesEntrantes.asSharedFlow()

    override fun paquetesParaMi(miId: String): Flow<PaqueteMesh> =
        _paquetesEntrantes.filter { paquete ->
            (coincidenIds(paquete.destinatarioId, miId) || paquete.destinatarioId == null) &&
            paquete.chatId.startsWith("local-dm-")
        }

    override fun registrarPeer(peer: PeerConnection) {
        val clave = peer.dispositivo.id
        val anterior = peers.put(clave, peer)
        actualizarConteoPeers()
        val cuenta = usuarioIdProveedor()
        val destino = peer.dispositivo.usuarioId
        if (anterior !== peer && !cuenta.isNullOrBlank() && !destino.isNullOrBlank() &&
            !coincidenIds(cuenta, destino) && peer.estaConectado() && esRutaLocalAutenticada(peer, destino)
        ) {
            _rutasLocalesDisponibles.tryEmit(RutaLocalDisponible(cuenta, destino, canalDePeer(peer)))
        }
        Log.d(TAG, "Par registrado (total: ${peers.size}, locales: ${_peersLocalesConectados.value})")

        // Anuncio de identidad IDENT v2: autentica la clave E2EE dentro del contenido firmado con ECDSA
        anunciarIdentidad()

        // Disparar sincronización de mensajes pendientes en Outbox al conectar nuevo peer
        if (mensajesPendientes.isNotEmpty()) {
            scope.launch {
                val pendientes = mensajesPendientes.values.toList()
                Log.d(TAG, "Sincronizando ${pendientes.size} paquete(s) del Outbox con el nuevo par")
                for (paquete in pendientes) {
                    if (peer.estaConectado()) {
                        if (runCatching { peer.enviar(paquete) }.getOrDefault(false)) {
                            mensajesPendientes.remove(paquete.id)
                        }
                    }
                }
            }
        }
    }

    /** Emite un paquete IDENT v2 firmado para anunciar claves públicas de firma y E2EE en la malla. */
    fun anunciarIdentidad() {
        if (!puedeAnunciarIdentidad()) return
        val miId = usuarioIdProveedor() ?: return
        val pubFirma = gestorIdentidad?.obtenerClavePublicaBase64()
        val pubE2ee = e2eePubProveedor?.invoke()

        if (pubFirma != null && pubE2ee != null) {
            scope.launch {
                if (usuarioIdProveedor() != miId || !puedeAnunciarIdentidad()) return@launch
                val paqueteIdent = PaqueteMesh(
                    id = "ident-${java.util.UUID.randomUUID()}",
                    chatId = com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_IDENT_SYNC,
                    remitenteId = miId,
                    destinatarioId = null,
                    contenido = "[IDENT:v2:$pubFirma:$pubE2ee]",
                    timestamp = System.currentTimeMillis()
                )
                reenviar(paqueteIdent)
            }
        }
    }

    override fun tieneAlertaTofu(remitenteId: String): Boolean {
        if (clavesSospechosasRecientes.keys.any { coincidenIds(it, remitenteId) }) return true
        val estado = pinesIdentidad.obtenerEstado(remitenteId)
        return estado == EstadoVerificacionIdentidad.ALERTA_CONFLICTO
    }

    override fun confiarEnNuevaIdentidad(remitenteId: String) {
        val claveDirecta = clavesSospechosasRecientes.remove(remitenteId)
        val claveCoincidente = if (claveDirecta == null) {
            val k = clavesSospechosasRecientes.keys.firstOrNull { coincidenIds(it, remitenteId) }
            if (k != null) clavesSospechosasRecientes.remove(k) else null
        } else null
        val nuevaClave = claveDirecta ?: claveCoincidente
        if (nuevaClave != null) {
            pinesIdentidad.fijar(remitenteId, nuevaClave, EstadoVerificacionIdentidad.NO_VERIFICADO)
            Log.i(TAG, "Nueva clave de identidad fijada tras confirmación del usuario")
        } else {
            pinesIdentidad.borrar(remitenteId)
            Log.i(TAG, "Pin de identidad eliminado; se fijará en el próximo paquete")
        }
        anunciarIdentidad()
    }

    override fun reiniciar() {
        cerrarMichiPrivado()
        paquetesVistos.clear()
        mensajesPendientes.clear()
        peers.clear()
        actualizarConteoPeers()
        macParaUsuario.clear()
        buckets.clear()
        gameBuckets.clear()
        ecoMulaVentana.clear()
        clavesSospechosasRecientes.clear()
    }

    override fun removerPeer(dispositivoId: String) {
        val removido = peers.remove(dispositivoId)
        if (removido == null) {
            peers.entries.removeIf { it.value.dispositivo.macAddress == dispositivoId || it.key == dispositivoId }
        }
        actualizarConteoPeers()
        Log.d(TAG, "Par retirado (total: ${peers.size}, locales: ${_peersLocalesConectados.value})")
    }

    private fun limpiarPaquetesExpirados() {
        val ahora = System.currentTimeMillis()
        val eliminados = paquetesVistos.entries.count { ahora - it.value > VENTANA_EXPIRACION_DEDUP_MS }
        paquetesVistos.entries.removeIf { ahora - it.value > VENTANA_EXPIRACION_DEDUP_MS }
        if (eliminados > 0) {
            Log.d(TAG, "Dedup limpieza: $eliminados entradas expiradas eliminadas")
        }
    }
}
