package com.renea.arete_social.feature.encuentros

import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.EncuentroRemoto
import com.renea.arete_social.domain.model.EstadoEncuentro
import com.renea.arete_social.domain.model.ModoRuta
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.domain.model.SesionEncuentro
import com.renea.arete_social.domain.model.SolicitudEncuentro
import com.renea.arete_social.domain.model.Ubicacion
import com.renea.arete_social.domain.repository.RepositorioEncuentros
import com.renea.arete_social.domain.ruta.CalculadorRuta
import com.renea.arete_social.domain.util.distanciaMetros
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import android.util.Log
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val CHAT_ID_ENCUENTROS_MESH = ProtocoloCanalesMesh.CANAL_ENCUENTROS_MESH

/**
 * Encuentros entre dos amistades en el mapa (§5B.5), con soporte en tiempo real
 * para Bluetooth Mesh / red mallada local y repositorios locales.
 *
 * Flujo completo:
 *  1. Yo pido un encuentro ([solicitarEncuentro]) -> sesión PENDIENTE; se registra y se
 *     envía la invitación por mesh con el mismo ID.
 *  2. La otra persona ve la invitación ([solicitudesRecibidas]) y la acepta o la rechaza ([responderSolicitud]).
 *  3. Al aceptar, el encuentro pasa a ACTIVO: ambas publican su posición periódicamente por mesh local.
 *  4. Con las dos posiciones se calcula la ruta ([CalculadorRuta]) y se recalcula al moverse o cambiar de modo.
 *  5. Cualquiera de las dos puede terminar ([terminarEncuentro]); se notifica por mesh local.
 */
object GestorEncuentros {

    private const val INTERVALO_SONDEO_MS = 2_500L
    /** Sin sesión ni invitaciones en curso no hace falta consultar el repositorio cada 2,5 s. */
    private const val INTERVALO_SONDEO_INACTIVO_MS = 10_000L
    /** Reemisión de la misma posición como latido (no repetirla en cada sondeo). */
    private const val PAUSA_LATIDO_UBICACION_MS = 5_000L
    private const val DESVIO_RECALCULO_M = 25.0
    private const val PAUSA_RECALCULO_MS = 15_000L
    private const val PAUSA_REINTENTO_RESPALDO_MS = 30_000L
    /** Tras crear/aceptar un encuentro, un sondeo que ya iba en curso puede no verlo todavía. */
    private const val GRACIA_SESION_NUEVA_MS = 8_000L
    private const val VIGENCIA_INVITACION_MS = 120_000L
    private const val TOLERANCIA_RELOJ_INVITACION_MS = 30_000L
    @Volatile internal var timeoutConfirmacionMs: Long = 12_000L
    @Volatile internal var reintentoRespuestaMs: Long = 3_500L

    private class Dependencias(
        val repositorio: RepositorioEncuentros,
        val calculador: CalculadorRuta,
        val miId: String,
        val nombreDe: suspend (String) -> String?,
        val router: MessageRouter? = null,
        val miNombreProveedor: (() -> String)? = null,
        val puedeEncontrarseCon: suspend (String) -> Boolean,
        val recuperarEnlaceLocal: (suspend (String) -> Boolean)?
    )

    private class UltimoCalculo(
        val origen: Ubicacion,
        val destino: Ubicacion,
        val modo: ModoRuta,
        val enMillis: Long,
        val porCalles: Boolean
    )

    private var dependencias: Dependencias? = null
    private var scope: CoroutineScope? = null
    private var sondeo: Job? = null
    private var observadorMeshJob: Job? = null
    private var confirmacionPendienteJob: Job? = null
    private val mutex = Mutex()

    @Volatile private var miUbicacion: Ubicacion? = null
    @Volatile private var ultimoCalculo: UltimoCalculo? = null
    private data class UltimaTransmisionUbicacion(val encuentroId: String, val timestamp: Long, val enviadaEn: Long)
    @Volatile private var ultimaTransmisionUbicacion: UltimaTransmisionUbicacion? = null
    private val nombres = ConcurrentHashMap<String, String>()
    /** Invitaciones que estoy respondiendo, asociadas a quien las envió. */
    private val enRespuesta = ConcurrentHashMap<String, String>()
    /** Evita que paquetes o consultas en curso reabran un encuentro cerrado. */
    private val cerrados: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val _sesionActiva = MutableStateFlow<SesionEncuentro?>(null)
    /** Mi encuentro en curso (esperando respuesta o activo); null si no tengo ninguno. */
    val sesionActiva: StateFlow<SesionEncuentro?> = _sesionActiva.asStateFlow()

    private val _solicitudesRecibidas = MutableStateFlow<List<SolicitudEncuentro>>(emptyList())
    /** Invitaciones de mis amistades que aún no respondí. */
    val solicitudesRecibidas: StateFlow<List<SolicitudEncuentro>> = _solicitudesRecibidas.asStateFlow()

    private val _aviso = MutableStateFlow<String?>(null)
    /** Mensaje corto para mostrar una vez (rechazaron, terminó, error…). Llamar a [consumirAviso] al mostrarlo. */
    val aviso: StateFlow<String?> = _aviso.asStateFlow()

    fun consumirAviso() {
        _aviso.value = null
    }

    // ─── Ciclo de vida ───────────────────────────────────────────────────────

    /**
     * Arranca el gestor para [miId]. Es seguro llamarlo varias veces (rotación, volver al mapa):
     * si ya está corriendo solo actualiza las dependencias. Si cambió la persona con sesión iniciada,
     * descarta el estado de la anterior.
     */
    @Synchronized
    fun iniciar(
        repositorio: RepositorioEncuentros,
        calculador: CalculadorRuta,
        miId: String,
        nombreDe: suspend (String) -> String?,
        router: MessageRouter? = null,
        miNombreProveedor: (() -> String)? = null,
        puedeEncontrarseCon: suspend (String) -> Boolean = { true },
        recuperarEnlaceLocal: (suspend (String) -> Boolean)? = null
    ) {
        if (dependencias?.miId != miId) limpiarEstado()
        dependencias = Dependencias(
            repositorio, calculador, miId, nombreDe, router, miNombreProveedor, puedeEncontrarseCon, recuperarEnlaceLocal
        )

        val alcance = scope?.takeIf { it.isActive }
            ?: CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scope = it }

        // Escuchar paquetes de la malla BLE / WiFi Mesh
        if (router != null && observadorMeshJob?.isActive != true) {
            observadorMeshJob?.cancel()
            observadorMeshJob = alcance.launch {
                router.todosLosPaquetesEntrantes().collect { p ->
                    procesarPaqueteMesh(p)
                }
            }
        }

        if (sondeo?.isActive == true) return
        sondeo = alcance.launch {
            while (isActive) {
                mutex.withLock { sincronizar() }
                val hayActividad = _sesionActiva.value != null ||
                    _solicitudesRecibidas.value.isNotEmpty() ||
                    enRespuesta.isNotEmpty()
                delay(if (hayActividad) INTERVALO_SONDEO_MS else INTERVALO_SONDEO_INACTIVO_MS)
            }
        }
    }

    /** Deja de sondear y de publicar mi ubicación. El estado se conserva por si la pantalla se recrea. */
    @Synchronized
    fun detener() {
        sondeo?.cancel()
        sondeo = null
        observadorMeshJob?.cancel()
        observadorMeshJob = null
        confirmacionPendienteJob?.cancel()
        confirmacionPendienteJob = null
    }

    private fun limpiarEstado() {
        confirmacionPendienteJob?.cancel()
        confirmacionPendienteJob = null
        _sesionActiva.value = null
        _solicitudesRecibidas.value = emptyList()
        _aviso.value = null
        ultimoCalculo = null
        ultimaTransmisionUbicacion = null
        miUbicacion = null
        nombres.clear()
        enRespuesta.clear()
        cerrados.clear()
    }

    /** La pantalla del mapa la llama cada vez que cambia mi GPS; se publica en el siguiente sondeo y por BLE. */
    fun actualizarMiUbicacion(ubicacion: Ubicacion?) {
        miUbicacion = ubicacion?.takeIf { it.esPosicionReciente() }
        val sesion = _sesionActiva.value
        val d = dependencias
        val reciente = miUbicacion
        if (sesion?.estado == EstadoEncuentro.ACTIVO && d != null && reciente != null) {
            transmitirUbicacionMesh(d, sesion.id, sesion.amigoId, reciente)
            scope?.launch { mutex.withLock { recalcularRuta(d) } }
        } else if (reciente == null) {
            _sesionActiva.update { it?.copy(ruta = null) }
        }
    }

    // ─── Acciones del usuario ────────────────────────────────────────────────

    /** Pide un encuentro a una amistad. La ubicación no se comparte hasta que acepte. */
    fun solicitarEncuentro(amigoId: String, amigoNombre: String) {
        val d = dependencias
        val alcance = scope
        if (d == null || alcance == null) {
            _aviso.value = "No se pudo pedir el encuentro: abre el mapa e inténtalo de nuevo."
            return
        }
        if (_sesionActiva.value != null) {
            _aviso.value = "Ya tienes un encuentro en curso. Termínalo antes de pedir otro."
            return
        }
        val encuentroId = UUID.randomUUID().toString()
        nombres[amigoId] = amigoNombre
        cerrados.remove(encuentroId)
        _sesionActiva.value = SesionEncuentro(
            id = encuentroId,
            amigoId = amigoId,
            amigoNombre = amigoNombre,
            estado = EstadoEncuentro.PENDIENTE,
            soySolicitante = true
        )

        alcance.launch {
            if (!capturar { d.puedeEncontrarseCon(amigoId) }.getOrDefault(false)) {
                if (_sesionActiva.value?.id == encuentroId) {
                    _sesionActiva.update { if (it?.id == encuentroId) null else it }
                    _aviso.value = "Solo puedes pedir un encuentro a una amistad que no esté bloqueada."
                }
                return@launch
            }
            capturar { d.repositorio.solicitar(amigoId, encuentroId) }
                .onFailure { Log.w("Encuentros", "No se pudo registrar la solicitud local") }
            if (_sesionActiva.value?.id != encuentroId) {
                capturar { d.repositorio.terminar(encuentroId) }
                return@launch
            }
            val miNombre = d.miNombreProveedor?.invoke() ?: "Tu amistad"
            suspend fun enviarInvitacion(): Boolean = emitirPaqueteLocal(d, amigoId) {
                put("type", "ENCUENTRO_SOLICITUD")
                put("encuentroId", encuentroId)
                put("remitenteId", d.miId)
                put("remitenteNombre", miNombre)
                put("targetId", amigoId)
                put("timestamp", System.currentTimeMillis())
            }
            val enviado = enviarInvitacion()
            if (enviado || d.router == null || _sesionActiva.value?.id != encuentroId) return@launch

            val enlaceListo = capturar {
                d.puedeEncontrarseCon(amigoId) && d.recuperarEnlaceLocal?.invoke(amigoId) == true
            }.getOrDefault(false)
            if (_sesionActiva.value?.id != encuentroId) return@launch
            if (enlaceListo && enviarInvitacion()) return@launch
            if (_sesionActiva.value?.id == encuentroId) {
                terminarEncuentro()
                _aviso.value = "No se pudo enviar el encuentro. Ambos necesitan Bluetooth activo o estar en la misma red Wi-Fi."
            }
        }
    }

    /** Acepta o rechaza una invitación recibida. */
    fun responderSolicitud(solicitud: SolicitudEncuentro, acepta: Boolean) {
        val d = dependencias ?: return
        val alcance = scope ?: return
        if (solicitud.id in cerrados) return
        if (acepta && (_sesionActiva.value != null || enRespuesta.isNotEmpty())) {
            _aviso.value = "Termina tu encuentro actual antes de aceptar otro."
            return
        }
        if (enRespuesta.putIfAbsent(solicitud.id, solicitud.remitenteId) != null) return
        _solicitudesRecibidas.update { lista -> lista.filterNot { it.id == solicitud.id } }

        // Notificar respuesta por mesh local.
        alcance.launch {
            val miNombre = d.miNombreProveedor?.invoke() ?: "Tu amistad"
            suspend fun enviarRespuesta(): Boolean = emitirPaqueteLocal(d, solicitud.remitenteId) {
                put("type", "ENCUENTRO_RESPUESTA")
                put("encuentroId", solicitud.id)
                put("remitenteId", d.miId)
                put("remitenteNombre", miNombre)
                put("targetId", solicitud.remitenteId)
                put("acepta", acepta)
            }
            val enviado = enviarRespuesta()
            if (solicitud.id in cerrados || dependencias?.miId != d.miId) {
                enRespuesta.remove(solicitud.id, solicitud.remitenteId)
                return@launch
            }

            if (!enviado && d.router != null) {
                enRespuesta.remove(solicitud.id, solicitud.remitenteId)
                _solicitudesRecibidas.update { lista ->
                    if (solicitud.id in cerrados || lista.any { it.id == solicitud.id }) lista else listOf(solicitud) + lista
                }
                _aviso.value = "No se pudo enviar la respuesta del encuentro."
                return@launch
            }
            if (acepta) {
                val sesion = SesionEncuentro(
                    id = solicitud.id,
                    amigoId = solicitud.remitenteId,
                    amigoNombre = solicitud.remitenteNombre,
                    estado = if (d.router == null) EstadoEncuentro.ACTIVO else EstadoEncuentro.PENDIENTE,
                    soySolicitante = false
                )
                val vigente = _sesionActiva.updateAndGet { actual ->
                    if (actual == null && solicitud.id !in cerrados) sesion else actual
                }
                if (vigente !== sesion) {
                    enRespuesta.remove(solicitud.id, solicitud.remitenteId)
                    return@launch
                }
                nombres[solicitud.remitenteId] = solicitud.remitenteNombre
                ultimoCalculo = null
                if (d.router == null) {
                    capturar { d.repositorio.responder(solicitud.id, true) }
                } else {
                    // Esperar confirmación explícita antes de compartir la ubicación.
                    confirmacionPendienteJob?.cancel()
                    confirmacionPendienteJob = alcance.launch {
                        val esperaReintento = reintentoRespuestaMs.coerceAtLeast(20L)
                        val esperaTotal = timeoutConfirmacionMs.coerceAtLeast(esperaReintento + 20L)
                        delay(esperaReintento)
                        val aunPendiente = _sesionActiva.value?.let {
                            it.id == solicitud.id && !it.soySolicitante && it.estado == EstadoEncuentro.PENDIENTE
                        } == true
                        if (aunPendiente) enviarRespuesta()
                        delay(esperaTotal - esperaReintento)
                        val expiro = _sesionActiva.value?.let {
                            it.id == solicitud.id && !it.soySolicitante && it.estado == EstadoEncuentro.PENDIENTE
                        } == true
                        if (expiro) {
                            cerrados += solicitud.id
                            _sesionActiva.update { if (it?.id == solicitud.id) null else it }
                            ultimoCalculo = null
                            _aviso.value = "No llegó confirmación de ${solicitud.remitenteNombre}."
                        }
                    }
                }
            } else {
                capturar { d.repositorio.responder(solicitud.id, false) }
                    .onFailure {
                        Log.w("Encuentros", "Respuesta omitida (operando offline/Bluetooth): ${it.message}")
                    }
            }
            enRespuesta.remove(solicitud.id, solicitud.remitenteId)
            mutex.withLock { sincronizar() }
        }
    }

    /** Termina mi encuentro o cancela la solicitud que sigue sin respuesta. */
    fun terminarEncuentro() {
        val sesion = _sesionActiva.value ?: return
        val d = dependencias
        confirmacionPendienteJob?.cancel()
        confirmacionPendienteJob = null
        cerrados += sesion.id
        _sesionActiva.value = null
        ultimoCalculo = null

        // Notificar terminación por mesh local.
        d?.let { dep ->
            scope?.launch {
                emitirPaqueteLocal(dep, sesion.amigoId) {
                    put("type", "ENCUENTRO_TERMINAR")
                    put("encuentroId", sesion.id)
                    put("remitenteId", dep.miId)
                    put("targetId", sesion.amigoId)
                }
            }
        }

        val alcance = scope
        if (d == null || alcance == null) return
        alcance.launch {
            capturar { d.repositorio.terminar(sesion.id) }
                .onFailure {
                    Log.w("Encuentros", "Cierre omitido (posiblemente offline/Bluetooth): ${it.message}")
                }
        }
    }

    /** Alterna el modo de ruta (pie -> bici -> auto -> pie) y recalcula el trazado. */
    fun alternarModoRuta() {
        val siguiente = _sesionActiva.value?.modo?.let {
            when (it) {
                ModoRuta.WALKING -> ModoRuta.BICYCLING
                ModoRuta.BICYCLING -> ModoRuta.DRIVING
                ModoRuta.DRIVING -> ModoRuta.WALKING
            }
        } ?: return
        _sesionActiva.update { it?.copy(modo = siguiente) }
        val d = dependencias ?: return
        scope?.launch { mutex.withLock { recalcularRuta(d) } }
    }

    // ─── Comunicación Mesh / Bluetooth ───────────────────────────────────────

    private suspend fun emitirPaqueteLocal(
        d: Dependencias,
        destinatarioId: String,
        payloadBuilder: JsonObjectBuilder.() -> Unit
    ): Boolean {
        val router = d.router ?: return false
        return capturar {
            if (!d.puedeEncontrarseCon(destinatarioId)) return@capturar false
            val paquete = PaqueteMesh(
                id = UUID.randomUUID().toString(),
                chatId = CHAT_ID_ENCUENTROS_MESH,
                remitenteId = d.miId,
                destinatarioId = destinatarioId,
                contenido = buildJsonObject(payloadBuilder).toString(),
                ttl = 1
            )
            router.enviarPorTransporte(destinatarioId, paquete, setOf("ble", "wifi"))
        }.getOrDefault(false)
    }

    private fun transmitirUbicacionMesh(d: Dependencias, encuentroId: String, amigoId: String, ubi: Ubicacion) {
        val alcance = scope ?: return
        alcance.launch {
            val activa = _sesionActiva.value
            if (activa?.id != encuentroId || activa.estado != EstadoEncuentro.ACTIVO || !ubi.esPosicionReciente()) return@launch
            val ahora = System.currentTimeMillis()
            val ultima = ultimaTransmisionUbicacion
            if (ultima != null && ultima.encuentroId == encuentroId &&
                ultima.timestamp == ubi.timestamp && ahora - ultima.enviadaEn < PAUSA_LATIDO_UBICACION_MS
            ) return@launch
            val enviado = emitirPaqueteLocal(d, amigoId) {
                put("type", "ENCUENTRO_UBICACION")
                put("encuentroId", encuentroId)
                put("remitenteId", d.miId)
                put("targetId", amigoId)
                put("lat", ubi.latitud)
                put("lon", ubi.longitud)
                put("timestamp", ubi.timestamp)
            }
            if (enviado) {
                ultimaTransmisionUbicacion = UltimaTransmisionUbicacion(encuentroId, ubi.timestamp, ahora)
            }
        }
    }

    private suspend fun procesarPaqueteMesh(p: PaqueteMesh) {
        val d = dependencias ?: return
        if (p.remitenteId.mismoId(d.miId)) return
        if (p.destinatarioId?.mismoId(d.miId) != true || p.chatId != CHAT_ID_ENCUENTROS_MESH) return

        capturar {
            val json = Json.parseToJsonElement(p.contenido).jsonObject
            val remitenteId = json["remitenteId"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val destino = json["targetId"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val encuentroId = json["encuentroId"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (!p.remitenteId.mismoId(remitenteId) || !destino.mismoId(d.miId) ||
                encuentroId.isBlank() || !d.puedeEncontrarseCon(remitenteId)
            ) return@capturar
            when (json["type"]?.jsonPrimitive?.contentOrNull) {
                "ENCUENTRO_SOLICITUD" -> {
                    val remitenteNombre = json["remitenteNombre"]?.jsonPrimitive?.contentOrNull ?: "Tu amistad"
                    val ts = json["timestamp"]?.jsonPrimitive?.longOrNull ?: System.currentTimeMillis()
                    if (System.currentTimeMillis() - ts !in -TOLERANCIA_RELOJ_INVITACION_MS..VIGENCIA_INVITACION_MS) {
                        return@capturar
                    }
                    if (encuentroId !in cerrados && !enRespuesta.containsKey(encuentroId)) {
                        nombres[remitenteId] = remitenteNombre
                        _solicitudesRecibidas.update { lista ->
                            if (lista.none { it.id == encuentroId }) {
                                listOf(SolicitudEncuentro(encuentroId, remitenteId, remitenteNombre, ts)) + lista
                            } else lista
                        }
                    }
                }
                "ENCUENTRO_RESPUESTA" -> {
                    val remitenteNombre = json["remitenteNombre"]?.jsonPrimitive?.contentOrNull ?: "Tu amistad"
                    val acepta = json["acepta"]?.jsonPrimitive?.booleanOrNull ?: return@capturar

                    val actual = _sesionActiva.value
                    if (actual?.id == encuentroId && actual.amigoId.mismoId(remitenteId) && actual.soySolicitante) {
                        if (acepta && actual.estado in listOf(EstadoEncuentro.PENDIENTE, EstadoEncuentro.ACTIVO)) {
                            val confirmado = emitirPaqueteLocal(d, remitenteId) {
                                put("type", "ENCUENTRO_CONFIRMACION")
                                put("encuentroId", encuentroId)
                                put("remitenteId", d.miId)
                                put("remitenteNombre", d.miNombreProveedor?.invoke() ?: "Tu amistad")
                                put("targetId", remitenteId)
                            }
                            if (confirmado || d.router == null) {
                                val vigente = _sesionActiva.updateAndGet {
                                    if (it?.id == encuentroId && encuentroId !in cerrados) {
                                        it.copy(amigoNombre = remitenteNombre, estado = EstadoEncuentro.ACTIVO)
                                    } else it
                                }
                                if (vigente?.id != encuentroId || vigente.estado != EstadoEncuentro.ACTIVO) {
                                    return@capturar
                                }
                                nombres[remitenteId] = remitenteNombre
                                if (actual.estado == EstadoEncuentro.PENDIENTE) {
                                    _aviso.value = "$remitenteNombre aceptó. Ya se comparten las ubicaciones."
                                }
                                miUbicacion?.let { ubi ->
                                    transmitirUbicacionMesh(d, encuentroId, remitenteId, ubi)
                                }
                                capturar { d.repositorio.responder(encuentroId, true) }
                            } else if (_sesionActiva.value?.id == encuentroId && actual.estado == EstadoEncuentro.PENDIENTE) {
                                _aviso.value = "No se pudo confirmar el encuentro con $remitenteNombre."
                            }
                        } else if (!acepta && actual.estado == EstadoEncuentro.PENDIENTE) {
                            cerrados += encuentroId
                            _sesionActiva.value = null
                            ultimoCalculo = null
                            _aviso.value = "$remitenteNombre rechazó el encuentro."
                            capturar { d.repositorio.responder(encuentroId, false) }
                        }
                    }
                }
                "ENCUENTRO_CONFIRMACION" -> {
                    val remitenteNombre = json["remitenteNombre"]?.jsonPrimitive?.contentOrNull ?: "Tu amistad"
                    val actual = _sesionActiva.value
                    if (actual != null && actual.id == encuentroId && actual.amigoId.mismoId(remitenteId) &&
                        !actual.soySolicitante && actual.estado == EstadoEncuentro.PENDIENTE
                    ) {
                        confirmacionPendienteJob?.cancel()
                        confirmacionPendienteJob = null
                        nombres[remitenteId] = remitenteNombre
                        _sesionActiva.value = actual.copy(
                            amigoNombre = remitenteNombre,
                            estado = EstadoEncuentro.ACTIVO
                        )
                        _aviso.value = "Encuentro confirmado con $remitenteNombre. Ya se comparten las ubicaciones."
                        miUbicacion?.let { ubi ->
                            transmitirUbicacionMesh(d, encuentroId, remitenteId, ubi)
                        }
                        capturar { d.repositorio.responder(encuentroId, true) }
                    }
                }
                "ENCUENTRO_UBICACION" -> {
                    val lat = json["lat"]?.jsonPrimitive?.doubleOrNull ?: return@capturar
                    val lon = json["lon"]?.jsonPrimitive?.doubleOrNull ?: return@capturar
                    if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0 || (lat == 0.0 && lon == 0.0)) {
                        return@capturar
                    }
                    val actual = _sesionActiva.value
                    if (actual != null && actual.estado == EstadoEncuentro.ACTIVO &&
                        actual.id == encuentroId && actual.amigoId.mismoId(remitenteId)
                    ) {
                        val timestamp = json["timestamp"]?.jsonPrimitive?.longOrNull ?: p.timestamp
                        val ubi = Ubicacion(latitud = lat, longitud = lon, timestamp = timestamp)
                        if (!ubi.esPosicionReciente() || timestamp < (actual.amigoUbicacion?.timestamp ?: 0L)) return@capturar
                        _sesionActiva.update { if (it?.id == encuentroId) it.copy(amigoUbicacion = ubi) else it }
                        mutex.withLock { recalcularRuta(d) }
                    }
                }
                "ENCUENTRO_TERMINAR" -> {
                    fun coincide(sesion: SesionEncuentro?) =
                        sesion?.id == encuentroId && sesion.amigoId.mismoId(remitenteId)
                    val invitacion = _solicitudesRecibidas.value.firstOrNull {
                        it.id == encuentroId && it.remitenteId.mismoId(remitenteId)
                    }
                    if (!coincide(_sesionActiva.value) && invitacion == null &&
                        enRespuesta[encuentroId]?.mismoId(remitenteId) != true
                    ) return@capturar

                    cerrados += encuentroId
                    _solicitudesRecibidas.update { lista ->
                        lista.filterNot { it.id == encuentroId && it.remitenteId.mismoId(remitenteId) }
                    }
                    val activa = _sesionActiva.getAndUpdate { if (coincide(it)) null else it }?.takeIf(::coincide)
                    if (activa != null) {
                        confirmacionPendienteJob?.cancel()
                        confirmacionPendienteJob = null
                        ultimoCalculo = null
                        _aviso.value = "${activa.amigoNombre} terminó el encuentro."
                    }
                    d.repositorio.terminar(encuentroId)
                }
            }
            Unit
        }.onFailure { Log.w("GestorEncuentros", "Error al procesar paquete mesh de encuentro", it) }
    }

    // ─── Sondeo ──────────────────────────────────────────────────────────────

    private suspend fun sincronizar() {
        val d = dependencias ?: return
        val sesionActual = _sesionActiva.value

        if (sesionActual != null && !capturar { d.puedeEncontrarseCon(sesionActual.amigoId) }.getOrDefault(false)) {
            terminarEncuentro()
            return
        }

        // Si la sesión está activa, transmitir periódicamente la posición por BLE Mesh
        if (sesionActual?.estado == EstadoEncuentro.ACTIVO && miUbicacion != null) {
            transmitirUbicacionMesh(d, sesionActual.id, sesionActual.amigoId, miUbicacion!!)
        }

        // Intento de sondeo de encuentros si hay conexión disponible
        val consulta = capturar { d.repositorio.obtenerAbiertos() }
        val abiertos = consulta.getOrNull()
        if (abiertos == null) {
            // Sin red: recalculamos ruta local si ya tenemos la ubicación recibida por BLE
            if (sesionActual?.estado == EstadoEncuentro.ACTIVO && sesionActual.amigoUbicacion != null) {
                recalcularRuta(d)
            }
            return
        }
        val ahora = System.currentTimeMillis()
        val (vigentes, vencidos) = abiertos.partition { it.expiraEnMillis > ahora }
        vencidos.forEach { capturar { d.repositorio.terminar(it.id) } }

        sincronizarInvitaciones(d, vigentes)
        sincronizarMiSesion(d, vigentes, vencidos, ahora)

        val sesion = _sesionActiva.value
        if (sesion?.estado == EstadoEncuentro.ACTIVO) {
            miUbicacion?.let { capturar { d.repositorio.publicarUbicacion(sesion.id, it) } }
            capturar { d.repositorio.ubicacionDe(sesion.id, sesion.amigoId) }.getOrNull()?.let { ubicacion ->
                _sesionActiva.update { if (it?.id == sesion.id) it.copy(amigoUbicacion = ubicacion) else it }
            }
            recalcularRuta(d)
        }
    }

    private suspend fun sincronizarInvitaciones(d: Dependencias, vigentes: List<EncuentroRemoto>) {
        val nuevas = vigentes
            .filter {
                it.estado == EstadoEncuentro.PENDIENTE &&
                    it.invitadoId.mismoId(d.miId) &&
                    !enRespuesta.containsKey(it.id) &&
                    it.id !in cerrados
            }
            .map {
                SolicitudEncuentro(
                    id = it.id,
                    remitenteId = it.solicitanteId,
                    remitenteNombre = nombreDe(d, it.solicitanteId),
                    timestamp = it.creadoEnMillis
                )
            }
        // Combinar con invitaciones locales recibidas por Bluetooth
        _solicitudesRecibidas.update { actuales ->
            val servidorIds = nuevas.map { it.id }.toSet()
            nuevas + actuales.filter { it.id !in servidorIds && it.id !in cerrados && !enRespuesta.containsKey(it.id) }
        }
    }

    private suspend fun sincronizarMiSesion(
        d: Dependencias,
        vigentes: List<EncuentroRemoto>,
        vencidos: List<EncuentroRemoto>,
        ahora: Long
    ) {
        val local = _sesionActiva.value
        val mias = vigentes.filter {
            it.id !in cerrados && (
                it.estado == EstadoEncuentro.ACTIVO ||
                    (it.estado == EstadoEncuentro.PENDIENTE &&
                        (it.solicitanteId.mismoId(d.miId) || (local?.id == it.id && local.estado == EstadoEncuentro.PENDIENTE)))
                )
        }
        val propia = mias.firstOrNull { it.id == local?.id }
            ?: mias.firstOrNull { it.estado == EstadoEncuentro.ACTIVO }
            ?: mias.firstOrNull()

        if (propia != null) {
            val otroId = if (propia.solicitanteId.mismoId(d.miId)) propia.invitadoId else propia.solicitanteId
            val nombre = nombreDe(d, otroId)
            val anterior = local?.takeIf { it.id == propia.id }
            if (anterior == null) ultimoCalculo = null
            _sesionActiva.update { actual ->
                if (propia.id in cerrados || (actual?.id != local?.id && actual?.id != propia.id)) return@update actual
                val base = actual?.takeIf { it.id == propia.id } ?: SesionEncuentro(
                    id = propia.id,
                    amigoId = otroId,
                    amigoNombre = nombre,
                    soySolicitante = propia.solicitanteId.mismoId(d.miId)
                )
                // No retrogradar ACTIVO→PENDIENTE cuando el repo local aún no sabe que fue aceptado
                val estadoEfectivo = if (base.estado == EstadoEncuentro.ACTIVO && propia.estado == EstadoEncuentro.PENDIENTE)
                    EstadoEncuentro.ACTIVO else propia.estado
                base.copy(estado = estadoEfectivo, amigoNombre = nombre)
            }
            if (anterior?.estado == EstadoEncuentro.PENDIENTE && propia.estado == EstadoEncuentro.ACTIVO) {
                _aviso.value = "$nombre aceptó. Ya se comparten las ubicaciones."
            }
            return
        }

        if (local == null) return
        // Recién creada o aceptada: el sondeo en curso pudo consultar antes de que existiera.
        if (ahora - local.timestamp < GRACIA_SESION_NUEVA_MS) return

        val vencio = vencidos.any { it.id == local.id }
        val cierre = if (vencio) null else capturar { d.repositorio.obtener(local.id) }.getOrNull()
        if (vencio || cierre?.estado in listOf(EstadoEncuentro.EXPIRADO, EstadoEncuentro.RECHAZADO, EstadoEncuentro.TERMINADO)) {
            _sesionActiva.update { if (it?.id == local.id) null else it }
            ultimoCalculo = null
            _aviso.value = when {
                vencio && local.estado == EstadoEncuentro.PENDIENTE -> "${local.amigoNombre} no respondió a tiempo."
                vencio || cierre?.estado == EstadoEncuentro.EXPIRADO -> "El encuentro con ${local.amigoNombre} expiró."
                cierre?.estado == EstadoEncuentro.RECHAZADO -> "${local.amigoNombre} rechazó el encuentro."
                else -> "${local.amigoNombre} terminó el encuentro."
            }
        }
    }

    private suspend fun recalcularRuta(d: Dependencias) {
        val sesion = _sesionActiva.value ?: return
        if (sesion.estado != EstadoEncuentro.ACTIVO) return
        val yo = miUbicacion ?: return
        val el = sesion.amigoUbicacion ?: return

        val previo = ultimoCalculo
        val ahora = System.currentTimeMillis()
        val transcurrido = if (previo == null) Long.MAX_VALUE else ahora - previo.enMillis
        val hayQueCalcular = previo == null ||
            previo.modo != sesion.modo ||
            (transcurrido >= PAUSA_RECALCULO_MS &&
                (distanciaMetros(previo.origen, yo) > DESVIO_RECALCULO_M ||
                    distanciaMetros(previo.destino, el) > DESVIO_RECALCULO_M)) ||
            (!previo.porCalles && transcurrido >= PAUSA_REINTENTO_RESPALDO_MS)
        if (!hayQueCalcular) return

        val ruta = capturar { d.calculador.calcular(yo, el, sesion.modo) }.getOrNull() ?: return
        ultimoCalculo = UltimoCalculo(yo, el, sesion.modo, ahora, ruta.porCalles)
        // Si mientras tanto cambió la sesión o el modo, este resultado ya no sirve.
        _sesionActiva.update { if (it?.id == sesion.id && it.modo == sesion.modo) it.copy(ruta = ruta) else it }
    }

    // ─── Utilidades ──────────────────────────────────────────────────────────

    private suspend fun nombreDe(d: Dependencias, id: String): String =
        nombres[id]
            ?: capturar { d.nombreDe(id) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.also { nombres[id] = it }
            ?: "Tu amistad"

    /** Los UUID pueden llegar en mayúsculas o minúsculas o con/sin guiones: se comparan tolerando ambos formatos. */
    private fun String.mismoId(otro: String): Boolean {
        if (equals(otro, ignoreCase = true)) return true
        val u1 = replace("-", "").trim()
        val u2 = otro.replace("-", "").trim()
        return u1.isNotEmpty() && u1.equals(u2, ignoreCase = true)
    }

    /** Como runCatching, pero sin tragarse la cancelación de la corrutina. */
    private suspend inline fun <T> capturar(bloque: () -> T): Result<T> =
        try {
            Result.success(bloque())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    /** Distancia geodésica (Haversine) en metros entre dos ubicaciones. */
    fun calcularDistanciaMetros(origen: Ubicacion, destino: Ubicacion): Double =
        distanciaMetros(origen, destino)

    /** Tiempo estimado en minutos dada la distancia y el modo de transporte. */
    fun calcularTiempoEstimadoMinutos(distanciaMetros: Double, modo: ModoRuta): Int {
        if (distanciaMetros <= 0.0) return 0
        val segundos = distanciaMetros / modo.velocidadMs
        return (segundos / 60.0).toInt().coerceAtLeast(1)
    }

    /** Puntos en línea recta entre origen y destino, para trazar algo cuando aún no hay ruta por calles. */
    fun interpolarPuntos(origen: Ubicacion, destino: Ubicacion, pasos: Int = 5): List<Ubicacion> {
        val puntos = mutableListOf(origen)
        for (i in 1 until pasos) {
            val fraccion = i.toDouble() / pasos
            puntos += Ubicacion(
                latitud = origen.latitud + (destino.latitud - origen.latitud) * fraccion,
                longitud = origen.longitud + (destino.longitud - origen.longitud) * fraccion,
                timestamp = System.currentTimeMillis()
            )
        }
        puntos += destino
        return puntos
    }
}
