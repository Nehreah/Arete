package com.renea.arete_social.data.network.internet

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.renea.arete_social.data.local.ajustes.AjustesRed
import com.renea.arete_social.data.remote.BuzonCiegoCripto
import com.renea.arete_social.data.remote.NostrRelayTransport
import com.renea.arete_social.data.remote.RelayTransport
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.domain.mesh.TransporteMesh
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.data.mesh.RecepcionRelayMesh
import com.renea.arete_social.data.mesh.ResultadoComunidadRelay
import com.renea.arete_social.data.proximity.gps.RADIO_CERCANOS_METROS
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds

private const val TAG = "InternetMeshBridge"

/**
 * Puente de enlace sobre Internet (Wi-Fi y Datos Móviles) para la Red Mallada Híbrida de Aréte.
 *
 * ## Responsabilidades
 * 1. **Detección inteligente de red**: Distingue entre conexión Wi-Fi y Datos Móviles (Celular).
 * 2. **Nodo Pasarela (Gateway / Data Mule)**:
 *    - Recibe paquetes generados localmente o por BLE desde celulares desconectados y los
 *      retransmite por Internet hacia relays o buzones remotos.
 *    - Recibe paquetes desde Internet y los inyecta al [MessageRouter] para que se propaguen
 *      por el aire vía BLE hacia nodos cercanos sin internet.
 * 3. **Diferenciación de tres ámbitos**:
 *    - **Amigos (Global / Sin límite de distancia)**: Mensajes directos cifrados de punto a punto (E2EE)
 *      se enrutan sin importar la distancia física de los interlocutores.
 *    - **Comunidades, Murales y Gacetas a Distancia**: Libros mayores y publicaciones temáticas
 *      se sincronizan globalmente entre todos los nodos suscritos.
 *    - **Radar y Cercanos (Límite estricto ≤ 2 km)**: Los anuncios de presencia se acotan
 *      estrictamente al radio local mediante filtrado geográfico.
 * 4. **Protección de datos móviles**: Permite configurar si los datos pesados se transmiten
 *    solo en Wi-Fi para no agotar el saldo del usuario.
 */
class InternetMeshBridge private constructor(
    context: Context,
    private val peerIdProvider: () -> String?,
    private val router: MessageRouter,
    private val esAmigo: (String) -> Boolean,
    private val onState: (String) -> Unit = {},
    private val permitirEnDatosMoviles: () -> Boolean = { true },
    private val maxRadioCercanosMetros: Double = RADIO_CERCANOS_METROS,
    private val firmarHandshake: ((ByteArray) -> String)? = null,
    private val verificarFirma: ((datos: ByteArray, firmaBase64: String, clavePublicaBase64: String) -> Boolean)? = null,
    private val aliasesProveedor: (() -> List<String>)? = null,
    private val cifradorE2ee: com.renea.arete_social.domain.crypto.CifradorE2ee? = null,
    private val epochKeyManager: com.renea.arete_social.data.community.EpochKeyManager? = null,
    private val comunidadesActivasProveedor: (suspend () -> List<String>)? = null,
    private val onCompatibilidadAlerta: ((titulo: String, subtitulo: String) -> Unit)? = null,
    relayTransportOverride: RelayTransport? = null,
    private val prefsRelayOverride: SharedPreferences? = null
) : AutoCloseable {

    constructor(
        context: Context,
        peerIdProvider: () -> String?,
        router: MessageRouter,
        esAmigo: (String) -> Boolean,
        onState: (String) -> Unit = {},
        permitirEnDatosMoviles: () -> Boolean = { true },
        maxRadioCercanosMetros: Double = RADIO_CERCANOS_METROS,
        firmarHandshake: ((ByteArray) -> String)? = null,
        verificarFirma: ((datos: ByteArray, firmaBase64: String, clavePublicaBase64: String) -> Boolean)? = null,
        aliasesProveedor: (() -> List<String>)? = null,
        cifradorE2ee: com.renea.arete_social.domain.crypto.CifradorE2ee? = null,
        epochKeyManager: com.renea.arete_social.data.community.EpochKeyManager? = null,
        comunidadesActivasProveedor: (suspend () -> List<String>)? = null,
        onCompatibilidadAlerta: ((titulo: String, subtitulo: String) -> Unit)? = null
    ) : this(
        context = context,
        peerIdProvider = peerIdProvider,
        router = router,
        esAmigo = esAmigo,
        onState = onState,
        permitirEnDatosMoviles = permitirEnDatosMoviles,
        maxRadioCercanosMetros = maxRadioCercanosMetros,
        firmarHandshake = firmarHandshake,
        verificarFirma = verificarFirma,
        aliasesProveedor = aliasesProveedor,
        cifradorE2ee = cifradorE2ee,
        epochKeyManager = epochKeyManager,
        comunidadesActivasProveedor = comunidadesActivasProveedor,
        onCompatibilidadAlerta = onCompatibilidadAlerta,
        relayTransportOverride = null,
        prefsRelayOverride = null
    )

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    constructor(
        context: Context,
        peerIdProvider: () -> String?,
        router: MessageRouter,
        esAmigo: (String) -> Boolean,
        relayTransport: RelayTransport,
        prefsRelay: SharedPreferences,
        aliasesProveedor: (() -> List<String>)? = null,
        cifradorE2ee: com.renea.arete_social.domain.crypto.CifradorE2ee? = null,
        epochKeyManager: com.renea.arete_social.data.community.EpochKeyManager? = null,
        comunidadesActivasProveedor: (suspend () -> List<String>)? = null,
        onCompatibilidadAlerta: ((titulo: String, subtitulo: String) -> Unit)? = null
    ) : this(
        context = context,
        peerIdProvider = peerIdProvider,
        router = router,
        esAmigo = esAmigo,
        aliasesProveedor = aliasesProveedor,
        cifradorE2ee = cifradorE2ee,
        epochKeyManager = epochKeyManager,
        comunidadesActivasProveedor = comunidadesActivasProveedor,
        onCompatibilidadAlerta = onCompatibilidadAlerta,
        relayTransportOverride = relayTransport,
        prefsRelayOverride = prefsRelay
    )

    private val ultimasAlertasCompatibilidadMs = ConcurrentHashMap<String, Long>()
    private val sobresIncompatiblesVistos = java.util.Collections.synchronizedSet(
        object : LinkedHashMap<String, Boolean>(128, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 500
        }.let { java.util.Collections.newSetFromMap(it) }
    )

    private fun emitirAlertaCompatibilidad(clave: String, titulo: String, subtitulo: String) {
        val ahora = System.currentTimeMillis()
        val previaMem = ultimasAlertasCompatibilidadMs[clave] ?: 0L
        val previaPrefs = prefsRelay.getLong("compat_alerta_$clave", 0L)
        val previa = maxOf(previaMem, previaPrefs)
        if (ahora - previa < 6 * 3_600_000L) return
        ultimasAlertasCompatibilidadMs[clave] = ahora
        prefsRelay.edit().putLong("compat_alerta_$clave", ahora).apply()
        onCompatibilidadAlerta?.invoke(titulo, subtitulo)
    }

    private val appContext = context.applicationContext ?: context
    private val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _conectadoAInternet = MutableStateFlow(false)
    val conectadoAInternet: StateFlow<Boolean> = _conectadoAInternet.asStateFlow()
    val relayRegistrado: Boolean get() = peerConnectionRegistrado.get()

    private val _esWifi = MutableStateFlow(false)
    val esWifi: StateFlow<Boolean> = _esWifi.asStateFlow()

    private val _esDatosMoviles = MutableStateFlow(false)
    val esDatosMoviles: StateFlow<Boolean> = _esDatosMoviles.asStateFlow()
    @Volatile private var redRelay: Network? = null
    @Volatile private var redMedida = true

    private val paquetesEntrantesInternet = MutableSharedFlow<PaqueteMesh>(extraBufferCapacity = 256)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var peerConnectionRegistrado = AtomicBoolean(false)
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    // ─── Relay Ciego Federado (Nostr WebSocket Público y Comunitario) ────────
    /** Intervalo de consulta de buzones en Wi-Fi: cada 8 segundos. */
    private val INTERVALO_RELAY_WIFI_S = 8.seconds
    /** Intervalo de consulta de buzones en Datos Móviles: cada 12 segundos. */
    private val INTERVALO_RELAY_DATOS_S = 12.seconds
    private val senalFetchInmediato = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    private val relayTransport: RelayTransport =
        relayTransportOverride ?: NostrRelayTransport(::relaysPermitidos) { redRelay }
    private val recepcionRelay = router as? RecepcionRelayMesh

    private fun relaysPermitidos(): List<String> =
        if (AjustesRed.relayActivo(appContext)) {
            AjustesRed.obtenerRelaysConfigurados(appContext).filter { it.startsWith("wss://") }
        } else emptyList()

    /** Registro de marca temporal del último sobre por relay y tag (persistido en SharedPreferences). */
    private val ultimoFetchPorRelayYTag = ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>()
    private val intentosSobreFallido = java.util.Collections.synchronizedMap(
        object : LinkedHashMap<String, Int>(128, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean = size > 500
        }
    )
    private val sobresIgnorados = java.util.Collections.synchronizedSet(
        object : LinkedHashMap<String, Boolean>(128, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 500
        }.let { java.util.Collections.newSetFromMap(it) }
    )
    private val prefsRelay by lazy {
        prefsRelayOverride ?: appContext.getSharedPreferences("arete_relay_fetch_state", Context.MODE_PRIVATE)
    }
    @Volatile
    private var ultimaLimpiezaPrefsMs: Long = 0L
    /** Job del bucle periódico de consulta de buzones. */
    private var jobBucleRelay: Job? = null

    // Conexión virtual de tipo PeerConnection que representa el enlace con la red Internet
    private val relayPeerConnection = object : PeerConnection {
        override val transporte = TransporteMesh.INTERNET
        override val dispositivo: Dispositivo = Dispositivo(
            id = "internet:relay",
            nombre = "Pasarela Internet (Wi-Fi / Datos)",
            señal = -30,
            ultimaConexion = System.currentTimeMillis(),
            usuarioId = "gateway-internet",
            distanciaMetros = null
        )

        override suspend fun conectar(): Boolean = _conectadoAInternet.value

        override suspend fun desconectar() {
            // El ciclo de vida se controla mediante el estado de conectividad del dispositivo
        }

        override suspend fun enviar(paquete: PaqueteMesh): Boolean {
            if (!_conectadoAInternet.value) return false

            // Si estamos en datos móviles y el usuario no lo autorizó, posponer
            if (_esDatosMoviles.value && !permitirEnDatosMoviles()) {
                return false
            }

            return permitidoPorInternet(paquete) && transmitirHaciaInternet(paquete)
        }

        override fun observarPaquetes(): Flow<PaqueteMesh> = paquetesEntrantesInternet

        override fun estaConectado(): Boolean = _conectadoAInternet.value
    }

    private fun permitidoPorInternet(paquete: PaqueteMesh): Boolean {
        val canal = paquete.chatId
        return when {
            canal.startsWith("local-dm-") -> paquete.destinatarioId != null && cifradorE2ee?.esCifrado(paquete.contenido) == true
            canal == ProtocoloCanalesMesh.CANAL_RECIBO_DM -> paquete.destinatarioId != null &&
                paquete.contenido.length in 1..256
            canal.startsWith("community:sync:") -> paquete.destinatarioId != null &&
                paquete.contenido.startsWith(ProtocoloCanalesMesh.PREFIJO_SOBRE_DIRIGIDO)
            else -> false
        }
    }

    /**
     * Inicia la supervisión del estado de red e integra el puente en el MessageRouter.
     */
    @Synchronized
    fun start() {
        if (networkCallback != null) return

        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                actualizarEstadoRed(this)
            }

            override fun onLost(network: Network) {
                actualizarEstadoRed(this)
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                actualizarEstadoRed(this)
            }
        }

        networkCallback = cb
        scope.launch { AjustesRed.configuracionRelay.collect { actualizarEstadoRed(cb) } }
        runCatching {
            cm?.registerNetworkCallback(request, cb)
        }.onFailure {
            Log.w(TAG, "No se pudo registrar NetworkCallback para Internet (${it.javaClass.simpleName})")
        }
    }

    @Synchronized
    private fun actualizarEstadoRed(origen: ConnectivityManager.NetworkCallback) {
        if (networkCallback !== origen) return
        val predeterminada = cm?.activeNetwork
        val capsPredeterminada = predeterminada?.let { cm.getNetworkCapabilities(it) }
        // Si el sistema eligió una VPN, no se salta esa ruta aunque todavía no esté validada.
        val alternativas = if (capsPredeterminada?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) {
            listOfNotNull(predeterminada)
        } else {
            (listOfNotNull(predeterminada) + cm?.allNetworks.orEmpty()).distinct()
        }
        val seleccion = alternativas.firstNotNullOfOrNull { red ->
            val capacidades = cm?.getNetworkCapabilities(red)
            if (capacidades != null && capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P ||
                    capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)) &&
                capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                !capacidades.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) &&
                (permitirEnDatosMoviles() || !capacidades.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))
            ) red to capacidades else null
        }
        val cambioRedRelay = redRelay != seleccion?.first
        redRelay = seleccion?.first
        val caps = seleccion?.second
        redMedida = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) != true

        val esWifiActivo = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val esCelularActivo = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val tieneInternet = seleccion != null

        _conectadoAInternet.value = tieneInternet
        _esWifi.value = esWifiActivo
        _esDatosMoviles.value = esCelularActivo

        if (tieneInternet && peerIdProvider() != null && relaysPermitidos().isNotEmpty() &&
            (!esCelularActivo || permitirEnDatosMoviles())
        ) {
            val tipoMedio = when {
                esWifiActivo -> "Wi-Fi"
                esCelularActivo -> "Datos Móviles"
                else -> "Internet"
            }
            onState("Nodo conectado como Pasarela vía $tipoMedio · Relay Ciego Federado activo")
            if (peerConnectionRegistrado.compareAndSet(false, true)) {
                router.registrarPeer(relayPeerConnection)
                Log.i(TAG, "Pasarela Internet registrada exitosamente en MessageRouter")
            }
            // Iniciar consulta periódica de buzones relay
            val miId = peerIdProvider()
            if (miId != null) {
                val bucleActivo = jobBucleRelay?.isActive == true && ultimoUsuarioBucle == miId
                iniciarBucleRelay(miId)
                if (cambioRedRelay && bucleActivo) forzarFetchInmediato()
            }
        } else {
            if (peerConnectionRegistrado.compareAndSet(true, false)) {
                router.removerPeer(relayPeerConnection.dispositivo.id)
                Log.i(TAG, "Sin conexión a Internet: Pasarela retirada de MessageRouter")
            }
            detenerBucleRelay()
        }
    }

    val p2pTransport = WebRtcP2pTransport(
        miPeerId = peerIdProvider,
        firmarDatos = firmarHandshake,
        verificarFirma = verificarFirma
    )

    init {
        scope.launch {
            p2pTransport.paquetesEntrantes.collect { paquete ->
                inyectarPaqueteDesdeInternet(paquete)
            }
        }
    }

    /**
     * Transmite un paquete firmado hacia el canal de Internet:
     * 1. Intenta entrega directa P2P (si hay endpoint UDP activo).
     * 2. Si falla o no hay endpoint, deposita el sobre en el Relay Ciego Federado.
     */
    private suspend fun transmitirHaciaInternet(paquete: PaqueteMesh): Boolean {
        // En datos móviles, respetar política de ahorro de datos: posponer paquetes pesados
        if (redMedida && AjustesRed.soloTextoEnDatosMoviles(appContext)) {
            val tamanoAprox = paquete.contenido.length * 2
            if (tamanoAprox > AjustesRed.LIMITE_PAQUETE_LIGERO_BYTES) {
                Log.d(TAG, "Ahorro de datos: Paquete pesado (${tamanoAprox}B) pospuesto en conexión móvil para Wi-Fi/BLE")
                return false
            }
        }

        return depositarEnRelay(paquete, destinatarioId = paquete.destinatarioId)
    }

    /**
     * Serializa el paquete, lo envuelve con cifrado autenticado v2, le aplica padding anti-análisis
     * y lo deposita en el relay ciego. El servidor solo ve la etiqueta de buzón y un blob opaco.
     */
    private suspend fun depositarEnRelay(paquete: PaqueteMesh, destinatarioId: String?): Boolean {
        var comunidadId: String? = null
        val tagHex = when {
            destinatarioId != null -> BuzonCiegoCripto.derivarTagBuzonUsuario(destinatarioId)
            paquete.chatId.startsWith("comunidad_") -> {
                comunidadId = paquete.chatId.removePrefix("comunidad_")
                BuzonCiegoCripto.derivarTagComunidad(comunidadId)
            }
            paquete.chatId.startsWith("community:sync:") -> {
                comunidadId = paquete.chatId.removePrefix("community:sync:")
                BuzonCiegoCripto.derivarTagComunidad(comunidadId)
            }
            else -> return false // Canal no admitido para relay remoto
        }
        val jsonBytes = kotlinx.serialization.json.Json.encodeToString(
            kotlinx.serialization.serializer<PaqueteMesh>(), paquete
        ).toByteArray(Charsets.UTF_8)
        val sobreCifrado = if (destinatarioId != null) {
            BuzonCiegoCripto.envolverSobreV2Dm(
                plaintext = jsonBytes,
                destinatarioId = destinatarioId,
                tagHex = tagHex,
                cifradorE2ee = cifradorE2ee
            )
        } else {
            BuzonCiegoCripto.envolverSobreV2Comunidad(
                plaintext = jsonBytes,
                comunidadId = comunidadId.orEmpty(),
                tagHex = tagHex,
                epochKeyManager = epochKeyManager
            )
        }
        if (sobreCifrado == null) {
            Log.w(TAG, "Depósito en relay omitido: falta clave E2EE o de época")
            if (destinatarioId != null && _conectadoAInternet.value) {
                emitirAlertaCompatibilidad(
                    clave = "clave_faltante_$destinatarioId",
                    titulo = "Falta clave cifrada del contacto",
                    subtitulo = "Necesitas intercambiar clave verificada con este contacto en proximidad o perfil antes de enviar mensajes por relay."
                )
            }
            return false
        }
        val padded = BuzonCiegoCripto.aplicarPadding(sobreCifrado)
        val ttl = 24 * 3600L // Coincide con la vigencia del mensaje en el router.
        val exito = relayTransport.deposit(tagHex, padded, ttl)
        if (exito) {
            Log.d(TAG, "Sobre v2 depositado en relay")
            forzarFetchInmediato()
        } else if (destinatarioId != null && _conectadoAInternet.value) {
            emitirAlertaCompatibilidad(
                clave = "fallo_envio_$destinatarioId",
                titulo = "Error al entregar por relay",
                subtitulo = "No se pudo entregar el mensaje por relay. Verifica tu red o pide a tu amigo que actualice Aréte para recibir mensajes."
            )
        }
        return exito
    }

    fun forzarFetchInmediato() {
        senalFetchInmediato.trySend(Unit)
    }

    private var ultimoUsuarioBucle: String? = null

    private fun claveRelay(relayUrl: String): String {
        val hash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(relayUrl.toByteArray(Charsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }.take(16)
    }

    private fun clavePrefRelay(relayUrl: String, tag: String): String =
        "fetch_relay_${claveRelay(relayUrl)}_$tag"

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    fun obtenerCursorRelayTag(relayUrl: String, tag: String, seedPorDefecto: Long = 0L): Long {
        val porTag = ultimoFetchPorRelayYTag[relayUrl]
        porTag?.get(tag)?.let { return it }
        val clave = clavePrefRelay(relayUrl, tag)
        val persistido = prefsRelay.getLong(clave, -1L)
        val valor = if (persistido >= 0L) persistido else prefsRelay.getLong("fetch_tag_$tag", seedPorDefecto)
        ultimoFetchPorRelayYTag.getOrPut(relayUrl) { ConcurrentHashMap() }[tag] = valor
        return valor
    }

    private fun guardarCursorRelayTag(relayUrl: String, tag: String, timestampMs: Long) {
        ultimoFetchPorRelayYTag.getOrPut(relayUrl) { ConcurrentHashMap() }[tag] = timestampMs
        prefsRelay.edit().putLong(clavePrefRelay(relayUrl, tag), timestampMs).apply()
    }

    private fun registrarFalloRecuperableSobre(sobreId: String): Boolean {
        val intentos = synchronized(intentosSobreFallido) {
            val nuevo = (intentosSobreFallido[sobreId] ?: 0) + 1
            intentosSobreFallido[sobreId] = nuevo
            nuevo
        }
        if (intentos >= MAX_REINTENTOS_SOBRE) {
            sobresIgnorados.add(sobreId)
            synchronized(intentosSobreFallido) { intentosSobreFallido.remove(sobreId) }
            return true // Se libera el cursor tras agotar reintentos
        }
        return false // Aún pendiente de reintento
    }

    /**
     * Bucle periódico de consulta de buzones propios y de comunidades activas en el relay.
     * Exige sobres cifrados v2 (corte limpio) y notifica incompatibilidades de versión.
     */
    private fun iniciarBucleRelay(usuarioId: String) {
        if (jobBucleRelay?.isActive == true && ultimoUsuarioBucle == usuarioId) return
        jobBucleRelay?.cancel()
        ultimoUsuarioBucle = usuarioId
        jobBucleRelay = scope.launch {
            while (isActive) {
                try {
                    ejecutarCicloRelay(usuarioId = usuarioId)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(TAG, "Error en bucle relay (${e.javaClass.simpleName})")
                }
                val intervalo = if (_esWifi.value) INTERVALO_RELAY_WIFI_S else INTERVALO_RELAY_DATOS_S
                kotlinx.coroutines.withTimeoutOrNull(intervalo) {
                    senalFetchInmediato.receive()
                }
            }
        }
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    suspend fun ejecutarCicloRelay(
        usuarioId: String? = null,
        ahoraMs: Long = System.currentTimeMillis()
    ) {
        val uid = usuarioId ?: peerIdProvider() ?: return
        val todosMisIds = (aliasesProveedor?.invoke() ?: emptyList()).plus(uid).filter { it.isNotBlank() }.distinct()
        val comunidadesActivas = (comunidadesActivasProveedor?.invoke() ?: emptyList()).filter { it.isNotBlank() }.distinct()
        val tagsUsuario = todosMisIds.flatMap { BuzonCiegoCripto.tagsActivosParaUsuario(it, ahoraMs) }
        val comunidadesPorTag = comunidadesActivas.flatMap { comunidad ->
            BuzonCiegoCripto.tagsActivosParaComunidad(comunidad, ahoraMs).map { tag -> tag to comunidad }
        }.groupBy({ it.first }, { it.second })
        val tagsAConsultar = (tagsUsuario + comunidadesPorTag.keys).distinct()
        if (tagsAConsultar.isEmpty()) return

        val relaysActivos = relayTransport.relaysActivosIds()
        if (relaysActivos.isEmpty()) return

        val seedInicial = (ahoraMs - BuzonCiegoCripto.VENTANA_ROTACION_MS).coerceAtLeast(0L)
        val cursorsPorRelay = LinkedHashMap<String, Map<String, Long>>(relaysActivos.size)
        for (relayUrl in relaysActivos) {
            val porTag = LinkedHashMap<String, Long>(tagsAConsultar.size)
            for (tag in tagsAConsultar) {
                val ultimoMs = obtenerCursorRelayTag(relayUrl, tag, seedInicial)
                porTag[tag] = maxOf(0L, minOf(ultimoMs, ahoraMs) - SOLAPAMIENTO_CURSOR_MS)
            }
            cursorsPorRelay[relayUrl] = porTag
        }

        val resultadosPorRelay = relayTransport.fetchManyPorRelay(cursorsPorRelay)
        val evaluadosCiclo = HashMap<Pair<String, String>, Boolean>()

        for (resRelay in resultadosPorRelay) {
            for (tag in tagsAConsultar) {
                val sobres = resRelay.sobresPorTag[tag].orEmpty()
                val idsAck = mutableListOf<String>()
                var minTimestampFalloRecuperableMs: Long? = null

                for (sobre in sobres) {
                    if (sobre.id in sobresIgnorados) continue
                    val claveEvaluacion = tag to sobre.id
                    val yaEvaluado = evaluadosCiclo[claveEvaluacion]
                    val resuelto = if (yaEvaluado != null) {
                        yaEvaluado
                    } else {
                        val sinPadding = BuzonCiegoCripto.removerPadding(sobre.payloadBytes)
                        val resultadoSobre = when (
                            val res = BuzonCiegoCripto.desenvolverSobreV2(
                                payloadSinPadding = sinPadding,
                                tagHex = tag,
                                misUsuarioIds = todosMisIds,
                                comunidadesActivas = comunidadesPorTag[tag].orEmpty(),
                                cifradorE2ee = cifradorE2ee,
                                epochKeyManager = epochKeyManager
                            )
                        ) {
                            is BuzonCiegoCripto.ResultadoDesenvolverSobre.Ok -> {
                                try {
                                    val paquete = try {
                                        json.decodeFromString<PaqueteMesh>(res.payloadBytes.toString(Charsets.UTF_8))
                                    } catch (_: kotlinx.serialization.SerializationException) {
                                        null
                                    }
                                    if (paquete == null) {
                                        sobresIgnorados.add(sobre.id)
                                        true
                                    } else if (paquete.chatId.startsWith(ProtocoloCanalesMesh.CANAL_COMMUNITY_SYNC_PREFIX)) {
                                        when (ingerirComunidadDesdeRelay(paquete)) {
                                            ResultadoComunidadRelay.RESUELTO -> true
                                            ResultadoComunidadRelay.RECUPERABLE -> false
                                            ResultadoComunidadRelay.INVALIDO -> {
                                                sobresIgnorados.add(sobre.id)
                                                true
                                            }
                                        }
                                    } else if (ingerirDesdeRelay(paquete)) {
                                        synchronized(intentosSobreFallido) { intentosSobreFallido.remove(sobre.id) }
                                        true
                                    } else {
                                        registrarFalloRecuperableSobre(sobre.id)
                                    }
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    Log.w(TAG, "Error procesando un sobre v2")
                                    false
                                }
                            }
                            is BuzonCiegoCripto.ResultadoDesenvolverSobre.VersionAntiguaSinCifrar -> {
                                if (sobresIncompatiblesVistos.add(sobre.id)) {
                                    Log.w(TAG, "Sobre v1 sin cifrar rechazado")
                                    emitirAlertaCompatibilidad(
                                        clave = "v1_contacto",
                                        titulo = "Tu amigo debe actualizar Aréte",
                                        subtitulo = "Recibimos un mensaje de una versión anterior incompatible. Pídele a tu amigo que actualice la app para poder recibir sus mensajes."
                                    )
                                }
                                sobresIgnorados.add(sobre.id)
                                true
                            }
                            is BuzonCiegoCripto.ResultadoDesenvolverSobre.AppPropiaDesactualizada -> {
                                if (sobresIncompatiblesVistos.add(sobre.id)) {
                                    Log.w(TAG, "Sobre de versión más reciente detectado")
                                    emitirAlertaCompatibilidad(
                                        clave = "app_propia",
                                        titulo = "Actualiza Aréte para recibir mensajes",
                                        subtitulo = "Tienes un mensaje de una versión más nueva de Aréte. Debes actualizar la app para poder recibir mensajes."
                                    )
                                }
                                sobresIgnorados.add(sobre.id)
                                true
                            }
                            is BuzonCiegoCripto.ResultadoDesenvolverSobre.FalloDescifradoContacto -> {
                                if (sobresIncompatiblesVistos.add(sobre.id)) {
                                    Log.w(TAG, "No se pudo descifrar sobre v2")
                                    emitirAlertaCompatibilidad(
                                        clave = "fallo_contacto",
                                        titulo = "No se pudo abrir un mensaje del relay",
                                        subtitulo = "Un mensaje entrante no pudo descifrarse. Tu amigo debe actualizar la app o resincronizar su clave contigo para recibir mensajes."
                                    )
                                }
                                registrarFalloRecuperableSobre(sobre.id)
                            }
                            BuzonCiegoCripto.ResultadoDesenvolverSobre.FaltaClaveComunidad -> false
                            is BuzonCiegoCripto.ResultadoDesenvolverSobre.Invalido -> {
                                Log.d(TAG, "Sobre inválido ignorado")
                                sobresIgnorados.add(sobre.id)
                                true
                            }
                        }
                        evaluadosCiclo[claveEvaluacion] = resultadoSobre
                        resultadoSobre
                    }
                    if (resuelto) {
                        if (sobre.id !in sobresIgnorados) idsAck.add(sobre.id)
                    } else if (sobre.timestampMs > 0L) {
                        val previoMin = minTimestampFalloRecuperableMs
                        if (previoMin == null || sobre.timestampMs < previoMin) {
                            minTimestampFalloRecuperableMs = sobre.timestampMs
                        }
                    }
                }
                val ackRegistrado = idsAck.isEmpty() || relayTransport.ack(tag, idsAck)

                if (resRelay.completo && ackRegistrado) {
                    val prevCursor = obtenerCursorRelayTag(resRelay.relayUrl, tag, seedInicial)
                    val nuevoCursor = when {
                        minTimestampFalloRecuperableMs != null ->
                            (minTimestampFalloRecuperableMs - 1_000L).coerceAtLeast(0L)
                        sobres.isNotEmpty() ->
                            sobres.maxOf { it.timestampMs }.coerceAtMost(ahoraMs)
                        else ->
                            (ahoraMs - 60_000L).coerceAtLeast(0L)
                    }
                    if (nuevoCursor > prevCursor) {
                        guardarCursorRelayTag(resRelay.relayUrl, tag, nuevoCursor)
                    }
                }
            }
        }
        podarPrefsRelayObsoletas(ahoraMs)
    }

    private companion object {
        const val SOLAPAMIENTO_CURSOR_MS = 30_000L
        const val MAX_REINTENTOS_SOBRE = 3
    }

    private fun detenerBucleRelay() {
        jobBucleRelay?.cancel()
        jobBucleRelay = null
    }

    /**
     * Inyecta un paquete recibido desde Internet en la red mallada local.
     * Esto permite que este nodo lo redistribuya por BLE hacia celulares sin conexión.
     */
    fun inyectarPaqueteDesdeInternet(paquete: PaqueteMesh) {
        scope.launch {
            if (paquete.chatId.startsWith(ProtocoloCanalesMesh.CANAL_COMMUNITY_SYNC_PREFIX)) ingerirComunidadDesdeRelay(paquete)
            else ingerirDesdeRelay(paquete)
        }
    }

    private suspend fun ingerirDesdeRelay(paquete: PaqueteMesh): Boolean {
        if (!permitidoPorInternet(paquete)) return false
        return recepcionRelay?.recibirDesdeRelay(paquete) ?: false
    }

    private suspend fun ingerirComunidadDesdeRelay(paquete: PaqueteMesh): ResultadoComunidadRelay {
        if (!permitidoPorInternet(paquete)) return ResultadoComunidadRelay.INVALIDO
        return recepcionRelay?.recibirSincronizacionDesdeRelay(paquete)
            ?: ResultadoComunidadRelay.RECUPERABLE
    }

    private fun podarPrefsRelayObsoletas(ahoraMs: Long) {
        if (ahoraMs - ultimaLimpiezaPrefsMs < 3_600_000L) return
        ultimaLimpiezaPrefsMs = ahoraMs
        val limiteMs = ahoraMs - (48L * 3_600_000L)
        val editor = prefsRelay.edit()
        var huboCambios = false
        for ((k, v) in prefsRelay.all) {
            if ((k.startsWith("fetch_tag_") || k.startsWith("fetch_relay_")) &&
                (v as? Long ?: Long.MAX_VALUE) < limiteMs
            ) {
                editor.remove(k)
                if (k.startsWith("fetch_relay_")) {
                    val resto = k.removePrefix("fetch_relay_")
                    val idx = resto.indexOf('_')
                    if (idx > 0) {
                        val tag = resto.substring(idx + 1)
                        ultimoFetchPorRelayYTag.values.forEach { it.remove(tag) }
                    }
                }
                huboCambios = true
            }
        }
        if (huboCambios) editor.apply()
    }

    @Synchronized
    override fun close() {
        detenerBucleRelay()
        scope.coroutineContext.cancelChildren()
        p2pTransport.close()
        networkCallback?.let { cb ->
            runCatching { cm?.unregisterNetworkCallback(cb) }
            networkCallback = null
        }
        if (peerConnectionRegistrado.compareAndSet(true, false)) {
            router.removerPeer(relayPeerConnection.dispositivo.id)
        }
        _conectadoAInternet.value = false
        redRelay = null
        ultimoFetchPorRelayYTag.clear()
        synchronized(intentosSobreFallido) { intentosSobreFallido.clear() }
        sobresIgnorados.clear()
    }
}
