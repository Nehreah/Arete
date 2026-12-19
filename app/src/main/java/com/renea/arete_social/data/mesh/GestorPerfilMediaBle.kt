package com.renea.arete_social.data.mesh

import android.util.Log
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.EstadoMiniaturaPerfil
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.domain.model.ProtocoloPerfilMediaBle
import com.renea.arete_social.domain.repository.ResolverPerfiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

private const val TAG = "GestorPerfilMediaBle"
private const val REINTENTO_MEDIA_MS = 20_000L
private const val ESPERA_FRAGMENTOS_MS = 5_000L
private const val REVISION_DESCARGAS_MS = 1_000L
private const val MAX_PETICIONES_DESCARGA = 4
private const val MAX_DESCARGAS = 24
private const val MAX_ESTADOS_DESCARGA = 72
private const val PAUSA_CHAT_ACTIVO_MS = 2_000L
private const val INTERVALO_ENTRE_TROZOS_MS = 130L // <= 8 paquetes/segundo para proteger la radio BLE
private const val MAX_EDAD_TRANSFERENCIA_MS = 120_000L
private const val CAPACIDAD_ENTRADA = 128
private const val CAPACIDAD_RESPUESTAS = 8
private const val PASO_PAUSA_MS = 400L
private const val PASOS_PAUSA_MAX = 4

/**
 * Gestor de transferencia de medios (miniaturas de avatar y portada) por la malla BLE / Wi-Fi.
 * Opera en el canal dedicado "perfil-media", transfiriendo trozos de <= 2 KB bajo demanda.
 *
 * ## Salvaguardas operativas
 * - Ritmo de envío limitado a <= 8 paquetes/s.
 * - Reduce el ritmo con chat o juego activo, dejando avanzar también los medios.
 * - Envío dirigido al peer destino para evitar saturar la malla con broadcasts de chunks.
 * - Reintento selectivo de chunks faltantes y limpieza automática de sesiones huérfanas.
 */
class GestorPerfilMediaBle(
    private val router: MessageRouter,
    private val resolverPerfiles: ResolverPerfiles,
    private val miIdProveedor: () -> String?,
    private val puedeServirMedio: (hash: String, solicitante: String) -> Boolean,
    private val mismoUsuario: (String, String) -> Boolean,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val relojMonotono: () -> Long = { System.nanoTime() / 1_000_000L },
    private val guardarMedioRecibido: ((cuenta: String, autor: String, hash: String, bytes: ByteArray) -> java.io.File?)? = null,
    private val podarMediosRecibidos: () -> Long? = { null },
    private val observarCambiosMediosRecibidos: Flow<Long>? = null,
    private val puedeServirFotoLan: (String, String) -> Boolean = { _, _ -> false },
    private val guardarFotoLan: suspend (String, String, String, ByteArray) -> Unit = { _, _, _, _ -> },
    private val leerOriginalLan: (String, String) -> ByteArray? = { _, _ -> null }
) {

    private var observadorJob: Job? = null
    private data class PedidoMedia(
        val cuenta: String,
        val remitente: String,
        val hash: String,
        val indices: List<Int>?,
        val recibidoEn: Long,
        val soloLan: Boolean
    )
    private data class ClaveDescarga(val cuenta: String, val autor: String, val hash: String, val soloLan: Boolean)

    private class Descarga(val iniciada: Long) {
        val trozos = mutableMapOf<Int, ByteArray>()
        var total: Int? = null
        var ultimaActividad = iniciada
        var peticiones = 1 // La solicitud inicial se envía en solicitarMedia.
    }

    // El estado de descargas se consulta y actualiza bajo el candado del gestor.
    private val descargas = LinkedHashMap<ClaveDescarga, Descarga>()
    private val estados = MutableStateFlow<Map<ClaveDescarga, EstadoMiniaturaPerfil>>(emptyMap())
    /** Despierta al revisor solo cuando aparece una descarga nueva; sin descargas no hay sondeo. */
    private val despertarRevision = Channel<Unit>(Channel.CONFLATED)
    /** Despierta al podador cuando llega o cambia un medio recibido que puede vencer. */
    private val despertarPodado = Channel<Unit>(Channel.CONFLATED)
    private val ultimoMensajeChatMs = AtomicReference<Long?>(null)
    @Volatile private var modoTiempoRealActivo = false

    fun configurarModoTiempoReal(activo: Boolean) {
        modoTiempoRealActivo = activo
    }

    @Synchronized
    fun iniciar() {
        if (observadorJob?.isActive == true) return
        observadorJob = scope.launch {
            val entrada = Channel<PaqueteMesh>(CAPACIDAD_ENTRADA)
            val respuestas = Channel<PedidoMedia>(CAPACIDAD_RESPUESTAS)
            launch {
                for (paquete in entrada) {
                    procesarSeguro { procesar(paquete, respuestas) }
                }
            }
            launch {
                for (pedido in respuestas) {
                    if (relojMonotono() - pedido.recibidoEn < REINTENTO_MEDIA_MS) {
                        procesarSeguro { responder(pedido) }
                    }
                }
            }
            launch {
                while (isActive) {
                    val hayDescargas = synchronized(this@GestorPerfilMediaBle) { descargas.isNotEmpty() }
                    if (!hayDescargas) {
                        // Dormir hasta que se solicite un medio, sin despertar cada segundo sin nada que revisar.
                        despertarRevision.receive()
                        continue
                    }
                    delay(REVISION_DESCARGAS_MS)
                    for ((clave, contenido) in prepararReintentos()) {
                        procesarSeguro { pedirMedio(clave, contenido) }
                    }
                }
            }
            observarCambiosMediosRecibidos?.let { cambios ->
                launch {
                    cambios.collect { despertarPodado.trySend(Unit) }
                }
            }
            launch {
                // Sin fotos recibidas vivas no hay nada que podar; despertar por cambio o vencimiento.
                while (isActive) {
                    val proximo = runCatching { podarMediosRecibidos() }.getOrNull()
                    if (proximo == null) {
                        despertarPodado.receive()
                    } else {
                        val espera = (proximo - System.currentTimeMillis()).coerceAtLeast(1L)
                        withTimeoutOrNull(espera) { despertarPodado.receive() }
                    }
                }
            }
            router.todosLosPaquetesEntrantes()
                .filter { it.chatId == ProtocoloPerfilMediaBle.CHAT_ID ||
                    it.chatId == ProtocoloCanalesMesh.CANAL_FOTOS_BITACORA_LAN }
                .collect { paquete ->
                    // El router comparte el flujo con chat, recibos y juegos. Un medio saturado
                    // se puede volver a pedir; su cola nunca debe suspender el colector global.
                    entrada.trySend(paquete)
                }
        }
    }

    @Synchronized
    fun detener() {
        observadorJob?.cancel()
        observadorJob = null
        descargas.clear()
        estados.value = emptyMap()
    }

    fun notificarActividadChat() {
        ultimoMensajeChatMs.set(relojMonotono())
    }

    fun observarDescargas(cuenta: String, autor: String): Flow<Map<String, EstadoMiniaturaPerfil>> =
        estados.map { actual ->
            actual.entries.filter { it.key.cuenta == cuenta && mismoUsuario(it.key.autor, autor) }
                .associate { it.key.hash to it.value }
        }.distinctUntilChanged()

    @Synchronized
    private fun publicarEstado(clave: ClaveDescarga, estado: EstadoMiniaturaPerfil?) {
        if (clave.soloLan) return
        val nuevos = estados.value.toMutableMap()
        if (estado == null) {
            nuevos.remove(clave)
        } else {
            nuevos[clave] = estado
            if (nuevos.size > MAX_ESTADOS_DESCARGA) {
                nuevos.entries.firstOrNull { it.value == EstadoMiniaturaPerfil.Fallo }?.let { nuevos.remove(it.key) }
            }
        }
        estados.value = nuevos
    }

    /**
     * Solicita una miniatura a un par por su hash SHA-256.
     * Si el archivo ya existe y supera la verificación SHA-256 en disco, vincula la ruta al par
     * sin realizar petición de red.
     */
    fun solicitarMedia(peerId: String, hashSha256: String) {
        solicitar(peerId, hashSha256, soloLan = false)
    }

    fun solicitarFotoLan(peerId: String, hash: String) {
        if ("wifi" in router.canalesDePeer(peerId)) solicitar(peerId, hash, soloLan = true)
    }

    private fun solicitar(peerId: String, hashSha256: String, soloLan: Boolean) {
        if (peerId.isBlank() || !ProtocoloPerfilMediaBle.esHashValido(hashSha256)) return
        val miId = miIdProveedor() ?: return
        val hash = hashSha256.lowercase()

        // Si ya lo tenemos verificado en disco, asociar ruta al par sin trafico de red
        if (!soloLan) AlmacenMediaPerfil.obtenerArchivoPorHashExacto(hash)?.let { existente ->
            scope.launch {
                if (miId != miIdProveedor()) return@launch
                val ruta = if (guardarMedioRecibido == null) existente else {
                    val bytes = runCatching { existente.readBytes() }.getOrNull() ?: return@launch
                    guardarMedioRecibido.invoke(miId, peerId, hash, bytes)
                }
                if (ruta != null) resolverPerfiles.actualizarRutaMediaPar(peerId, hash, ruta.absolutePath)
            }
            return
        }

        val clave = ClaveDescarga(miId, peerId, hash, soloLan)
        synchronized(this) {
            if (descargas.keys.any {
                    it.cuenta == miId && it.hash == hash && it.soloLan == soloLan && mismoUsuario(it.autor, peerId)
                }) return
            if (descargas.size >= MAX_DESCARGAS) {
                publicarEstado(clave, EstadoMiniaturaPerfil.Fallo)
                return
            }
            descargas[clave] = Descarga(relojMonotono())
            publicarEstado(clave, EstadoMiniaturaPerfil.Descargando())
        }
        despertarRevision.trySend(Unit)

        scope.launch {
            procesarSeguro { pedirMedio(clave, ProtocoloPerfilMediaBle.pedir(hash)) }
        }
    }

    private suspend fun pedirMedio(clave: ClaveDescarga, contenido: String) {
        if (miIdProveedor() != clave.cuenta || synchronized(this) { clave !in descargas }) return
        val paquete = PaqueteMesh(
            id = "media-req-${UUID.randomUUID()}",
            chatId = canalMedio(clave.soloLan),
            remitenteId = clave.cuenta,
            destinatarioId = clave.autor,
            contenido = contenido,
            ttl = 1
        )
        val canales = if (clave.soloLan) setOf("wifi") else setOf("ble", "wifi")
        if (!router.enviarPorTransporte(clave.autor, paquete, canales) && !clave.soloLan) {
            router.reenviarLocal(paquete)
        }
    }

    @Synchronized
    private fun prepararReintentos(): List<Pair<ClaveDescarga, String>> {
        val ahora = relojMonotono()
        val cuenta = miIdProveedor()
        val pedidos = mutableListOf<Pair<ClaveDescarga, String>>()
        val pendientes = descargas.iterator()
        for ((clave, descarga) in pendientes) {
            if (clave.cuenta != cuenta) {
                pendientes.remove()
                publicarEstado(clave, null)
                continue
            }
            if (ahora - descarga.iniciada >= MAX_EDAD_TRANSFERENCIA_MS) {
                pendientes.remove()
                publicarEstado(clave, EstadoMiniaturaPerfil.Fallo)
                continue
            }
            if (ahora - descarga.ultimaActividad < ESPERA_FRAGMENTOS_MS || router.peersLocalesConectados.value == 0) continue
            if (clave.soloLan && "wifi" !in router.canalesDePeer(clave.autor)) continue
            if (descarga.peticiones >= MAX_PETICIONES_DESCARGA) {
                pendientes.remove()
                publicarEstado(clave, EstadoMiniaturaPerfil.Fallo)
                Log.w(TAG, "No se completó la descarga de una miniatura")
                continue
            }
            descarga.ultimaActividad = ahora
            descarga.peticiones++
            val total = descarga.total
            val contenido = if (total == null) ProtocoloPerfilMediaBle.pedir(clave.hash) else {
                val faltan = (0 until total).filterNot { it in descarga.trozos }
                ProtocoloPerfilMediaBle.pedirFaltantes(clave.hash, faltan)
            }
            pedidos.add(clave to contenido)
        }
        return pedidos
    }

    private suspend fun procesarSeguro(operacion: suspend () -> Unit) {
        try {
            operacion()
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            if (error is CancellationException) throw error
            Log.w(TAG, "Error procesando paquete de medios (${error.javaClass.simpleName})")
        }
    }

    private suspend fun procesar(paquete: PaqueteMesh, respuestas: Channel<PedidoMedia>) {
        val miId = miIdProveedor() ?: return
        if (paquete.remitenteId == miId) return
        val destino = paquete.destinatarioId ?: return
        if (!mismoUsuario(destino, miId)) return
        val soloLan = paquete.chatId == ProtocoloCanalesMesh.CANAL_FOTOS_BITACORA_LAN

        // 1. ¿Es una petición de imagen que me hacen a mí?
        ProtocoloPerfilMediaBle.parsearPedir(paquete.contenido)?.let { hashPedido ->
            respuestas.trySend(PedidoMedia(miId, paquete.remitenteId, hashPedido, null, relojMonotono(), soloLan))
            return
        }

        // 2. ¿Es una petición de trozos faltantes?
        ProtocoloPerfilMediaBle.parsearFaltantes(paquete.contenido)?.let { faltantes ->
            respuestas.trySend(
                PedidoMedia(miId, paquete.remitenteId, faltantes.hashSha256, faltantes.indices, relojMonotono(), soloLan)
            )
            return
        }

        // 3. ¿Es un trozo de imagen que me están entregando?
        ProtocoloPerfilMediaBle.parsearTrozo(paquete.contenido)?.let { trozo ->
            procesarTrozoEntrante(trozo, remitente = paquete.remitenteId, cuenta = miId, soloLan = soloLan)
            return
        }
    }

    private suspend fun responder(pedido: PedidoMedia) {
        if (miIdProveedor() != pedido.cuenta) return
        val bytes = if (pedido.soloLan) {
            if (!puedeServirFotoLan(pedido.hash, pedido.remitente)) return
            leerOriginalLan(pedido.cuenta, pedido.hash)
        } else leerBytesPropiosAutorizados(pedido.hash, pedido.remitente)
        if (bytes == null) return
        val chunkSize = ProtocoloPerfilMediaBle.CHUNK_SIZE_BYTES
        val total = (bytes.size + chunkSize - 1) / chunkSize
        if (total > ProtocoloPerfilMediaBle.MAX_CHUNKS) return
        val indices = pedido.indices?.filter { it in 0 until total } ?: (0 until total)
        enviarTrozos(pedido, indices, bytes, chunkSize, total)
    }

    private fun leerBytesPropiosAutorizados(hashSha256: String, remitente: String): ByteArray? {
        if (!puedeServirMedio(hashSha256, remitente)) return null
        // Solo responder con medios PROPIOS (nunca caché recibida de terceros) y <= 50 KB
        val archivo = AlmacenMediaPerfil.obtenerMediaPropiaSeguraBle(hashSha256) ?: return null
        val bytes = runCatching { archivo.readBytes() }.getOrNull() ?: return null
        return bytes.takeIf { it.isNotEmpty() }
    }

    private suspend fun enviarTrozos(
        pedido: PedidoMedia,
        indices: Iterable<Int>,
        bytes: ByteArray,
        chunkSize: Int,
        total: Int
    ) {
        val lista = indices.toList()
        for ((pos, i) in lista.withIndex()) {
            if (!pedido.soloLan) cederRadio()
            currentCoroutineContext().ensureActive()
            val autorizado = if (pedido.soloLan) puedeServirFotoLan else puedeServirMedio
            if (miIdProveedor() != pedido.cuenta || !autorizado(pedido.hash, pedido.remitente)) return

            val desde = i * chunkSize
            val hasta = minOf(desde + chunkSize, bytes.size)
            val trozoBytes = bytes.copyOfRange(desde, hasta)
            val contenidoTrozo = ProtocoloPerfilMediaBle.codificarTrozo(pedido.hash, i, total, trozoBytes)

            val p = PaqueteMesh(
                id = "media-chk-${UUID.randomUUID()}",
                chatId = canalMedio(pedido.soloLan),
                remitenteId = pedido.cuenta,
                destinatarioId = pedido.remitente,
                contenido = contenidoTrozo,
                ttl = 1
            )
            if (pedido.soloLan) {
                if (!router.enviarPorTransporte(pedido.remitente, p, setOf("wifi"))) return
            } else if (!router.enviarADestino(pedido.remitente, p)) router.reenviar(p)

            if (!pedido.soloLan && pos < lista.lastIndex) {
                delay(INTERVALO_ENTRE_TROZOS_MS)
            }
        }
    }

    private suspend fun cederRadio() {
        repeat(PASOS_PAUSA_MAX) {
            val chatActivo = ultimoMensajeChatMs.get()?.let { relojMonotono() - it < PAUSA_CHAT_ACTIVO_MS } == true
            if (!modoTiempoRealActivo && !chatActivo) return
            delay(PASO_PAUSA_MS)
        }
    }

    private fun canalMedio(soloLan: Boolean) =
        if (soloLan) ProtocoloCanalesMesh.CANAL_FOTOS_BITACORA_LAN else ProtocoloPerfilMediaBle.CHAT_ID

    private suspend fun procesarTrozoEntrante(trozo: ProtocoloPerfilMediaBle.TrozoMedia, remitente: String, cuenta: String, soloLan: Boolean) {
        val hash = trozo.hashSha256.lowercase()
        val (clave, bytesCompletos) = synchronized(this) {
            val clave = descargas.keys.firstOrNull {
                it.cuenta == cuenta && it.hash == hash && it.soloLan == soloLan && mismoUsuario(it.autor, remitente)
            } ?: return
            val descarga = descargas.getValue(clave)
            if (descarga.total != null && descarga.total != trozo.total) return
            descarga.total = trozo.total
            if (descarga.trozos.putIfAbsent(trozo.indice, trozo.bytes) == null) {
                descarga.ultimaActividad = relojMonotono()
                publicarEstado(clave, EstadoMiniaturaPerfil.Descargando(descarga.trozos.size, trozo.total))
            }
            if (descarga.trozos.size < trozo.total) return
            val stream = ByteArrayOutputStream()
            for (i in 0 until trozo.total) {
                stream.write(descarga.trozos.getValue(i))
            }
            val bytes = stream.toByteArray()
            if (AlmacenMediaPerfil.calcularHashSha256(bytes) != hash) {
                descarga.trozos.clear()
                descarga.total = null
                publicarEstado(clave, EstadoMiniaturaPerfil.Descargando())
                Log.w(TAG, "Hash de miniatura incorrecto; se volverá a solicitar completa")
                return
            }
            descargas.remove(clave)
            clave to bytes
        }
        currentCoroutineContext().ensureActive()
        if (miIdProveedor() != cuenta) return
        if (soloLan) {
            guardarFotoLan(cuenta, clave.autor, hash, bytesCompletos)
            return
        }
        try {
            val guardado = if (guardarMedioRecibido == null) {
                AlmacenMediaPerfil.guardarBytesConHash(bytesCompletos, hash, esMiniatura = true)
            } else guardarMedioRecibido.invoke(cuenta, clave.autor, hash, bytesCompletos)
            if (guardado != null) {
                resolverPerfiles.actualizarRutaMediaPar(clave.autor, hash, guardado.absolutePath)
            }
            publicarEstado(clave, null)
        } catch (error: Exception) {
            if (error !is CancellationException && miIdProveedor() == cuenta) {
                publicarEstado(clave, EstadoMiniaturaPerfil.Fallo)
            }
            throw error
        }
    }
}
