package com.renea.arete_social.data.mesh

import com.renea.arete_social.feature.mensajeria.TextoMensaje
import android.util.Log
import com.renea.arete_social.data.local.outbox.GestorOutboxLocal
import com.renea.arete_social.data.local.outbox.MensajeOutbox
import com.renea.arete_social.domain.repository.ID_CHAT_GENERAL
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.Chat
import com.renea.arete_social.domain.model.Mensaje
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.domain.model.TipoChat
import com.renea.arete_social.data.mesh.sync.CommunityMeshSyncManager
import com.renea.arete_social.domain.repository.RepositorioMensajes
import com.renea.arete_social.domain.util.toHex
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val PREFIJO_LOCAL_DM = "local-dm-"
private const val MAX_PENDIENTES_REPUBLICAR = 50
private const val VIGENCIA_REPLICA_PRIVADA_MS = 7 * 24 * 60 * 60_000L
private const val INTERVALO_RETENCION_OUTBOX_MS = 10 * 60_000L

/**
 * Repositorio de mensajería: red Mesh (BLE) + Wi-Fi LAN + historial/Outbox local (SQLite).
 *
 * ## Modelo v2 (simplificado)
 * - **El historial local (SQLite) es la única fuente que alimenta la UI.** Un receptor
 *   global persiste TODO paquete Mesh dirigido a mí (o de un chat que estoy siguiendo) en
 *   [GestorOutboxLocal]; [observarMensajes] observa esa tabla.
 * - **Un chat es directo solo si consta como directo** (mapa local persistido).
 * - Ids de chat: Mesh usa `local-dm-<u1_8>-<u2_8>` (determinista por par).
 */
class RepositorioMensajesHibrido(
    private val messageRouter: MessageRouter,
    private val miUsuarioIdProveedor: () -> String? = { null },
    private val gestorOutboxLocal: GestorOutboxLocal? = null,
    private val cifradorE2ee: com.renea.arete_social.domain.crypto.CifradorE2ee? = null,
    private val pinesIdentidad: com.renea.arete_social.data.crypto.PinesIdentidad? = null,
    private val resolverIdentidad: com.renea.arete_social.domain.repository.ResolverIdentidad? = null,
    private val gestorIdentidad: com.renea.arete_social.data.crypto.GestorIdentidadEcdsa? = null,
    private val estaBloqueado: suspend (String) -> Boolean = { false },
    private val chatGrupalRestringido: suspend (String) -> Boolean = { false },
    private val puedeEnChatRestringido: suspend (String, String) -> Boolean = { _, _ -> false },
    private val audienciaChatRestringido: suspend (String) -> List<String> = { emptyList() },
    private val cifrarGrupoRestringido: suspend (String, String, ByteArray) -> ByteArray? = { _, _, _ -> null },
    private val descifrarGrupoRestringido: suspend (String, String, ByteArray) -> ByteArray? = { _, _, _ -> null },
    private val requiereCifradoEpocaGrupo: suspend (String) -> Boolean = { false },
    private val cambiosAccesoChat: (String) -> Flow<Unit> = { emptyFlow() }
) : RepositorioMensajes {

    @Serializable
    private data class MensajeGrupoRestringido(
        val id: String,
        val texto: String,
        val timestamp: Long? = null
    )

    companion object {
        internal const val PREFIX_GRP_MSG = "GRP_MSG:1:"
        internal const val PREFIJO_RECIBO_GRUPO = "GRP:"
        internal const val SEP_RECIBO_GRUPO = '|'

        internal fun esDifusionChat(p: PaqueteMesh): Boolean =
            !ProtocoloCanalesMesh.esCanalP2P(p.chatId) &&
                p.chatId != com.renea.arete_social.domain.model.ProtocoloPerfilBle.CHAT_ID &&
                p.chatId != com.renea.arete_social.domain.model.ProtocoloPaseBle.CHAT_ID &&
                p.chatId != "senales-mesh" && !TextoMensaje.esProtocolo(p.contenido) &&
                !p.contenido.startsWith("[IDENT:") && !p.contenido.startsWith("[SENAL:")
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mutexDrenaje = Mutex()
    private val despertarOutbox = Channel<Unit>(Channel.CONFLATED)
    private val ultimoIdentEnviadoPorPeer = ConcurrentHashMap<String, Long>()
    @Volatile private var ultimaRetencionOutboxMs: Long = 0L

    /** Chats (ids UI y ids Mesh) que el usuario abrió: sus mensajes de grupo se persisten aunque la pantalla se cierre. */
    private val chatsSeguidos: MutableSet<Pair<String, String>> = ConcurrentHashMap.newKeySet()

    @Volatile
    var onMensajeNuevoRecibido: ((remitenteId: String, chatId: String, contenido: String, mensajeId: String, timestamp: Long) -> Unit)? = null

    private fun coincidenIds(id1: String?, id2: String?): Boolean {
        if (id1 == null || id2 == null) return false
        if (id1.trim().equals(id2.trim(), ignoreCase = true)) return true
        return resolverIdentidad?.mismoUsuario(id1, id2) == true
    }

    init {
        (messageRouter as? MessageRouterMesh)?.let { router ->
            router.recibirDirecto = ::recibirDirecto
            router.guardarDifusionLocal = ::guardarDifusion
            scope.launch {
                router.rutasLocalesDisponibles.collect { ruta ->
                    runCatching { republicarPendientesPorMesh(ruta) }
                }
            }
        }
        // Receptor global: ningún paquete se pierde por estar la pantalla del chat cerrada.
        scope.launch {
            messageRouter.todosLosPaquetesEntrantes().collect { paquete ->
                runCatching { persistirPaqueteEntrante(paquete) }
            }
        }
        gestorOutboxLocal?.let { outbox ->
            scope.launch {
                messageRouter.peersConectados.collect { despertarOutbox.trySend(Unit) }
            }
            scope.launch { programarDrenajeOutbox(outbox) }
        }
    }

    private suspend fun programarDrenajeOutbox(outbox: GestorOutboxLocal) {
        while (true) {
            val miId = miUsuarioIdProveedor()
            if (miId == null || messageRouter.peersConectados.value == 0) {
                despertarOutbox.receive()
                continue
            }
            try {
                val proximo = outbox.proximoVencimientoOutbox(miId)
                val retencion = ultimaRetencionOutboxMs + INTERVALO_RETENCION_OUTBOX_MS
                val ahora = System.currentTimeMillis()
                val esperaRetencion = retencion - ahora
                val espera = if (proximo == null) esperaRetencion
                    else minOf(proximo - ahora, esperaRetencion, 60_000L)
                if (espera > 0L) {
                    withTimeoutOrNull(espera) { despertarOutbox.receive() }
                } else {
                    if (miUsuarioIdProveedor() == miId && messageRouter.peersConectados.value > 0) {
                        republicarPendientesPorMesh()
                    }
                    // Cede entre lotes y evita girar si una fila vencida no pudo avanzar.
                    withTimeoutOrNull(500L) { despertarOutbox.receive() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("RepositorioHibrido", "No se pudo programar el reintento del outbox", e)
                withTimeoutOrNull(5_000L) { despertarOutbox.receive() }
            }
        }
    }

    private suspend fun recibirDirecto(p: PaqueteMesh): Boolean {
        val outbox = gestorOutboxLocal ?: return false
        val miId = miUsuarioIdProveedor() ?: return false
        if (!coincidenIds(p.destinatarioId, miId) || estaBloqueado(p.remitenteId)) return false
        if (p.chatId == ProtocoloCanalesMesh.CANAL_RECIBO_DM) {
            return procesarAcuseRecibo(p, outbox, miId)
        }
        val cifrador = cifradorE2ee ?: return false
        val destino = p.destinatarioId ?: return false
        val claveRemitente = cifrador.obtenerClavePublicaConocida(p.remitenteId) ?: return false
        if (cifrador.descifrarVerificado(
                p.contenido, claveRemitente, miId, p.remitenteId, destino, cifrador.chatIdCifrado(p.contenido).orEmpty()
            ) == null
        ) return false
        val chat = localChatId(miId, p.remitenteId)
        val mensaje = MensajeOutbox(p.id, chat, p.remitenteId, p.destinatarioId, p.contenido, p.timestamp)
        val resultado = outbox.confirmarRecepcionDirecta(mensaje, miId)
        if (resultado == GestorOutboxLocal.RecepcionDirecta.CONFLICTO) return false
        emitirAcuseRecibo(miId = miId, destino = p.remitenteId, contenido = p.id)
        if (resultado == GestorOutboxLocal.RecepcionDirecta.NUEVO) {
            runCatching { onMensajeNuevoRecibido?.invoke(p.remitenteId, chat, p.contenido, p.id, p.timestamp) }
        }
        return true
    }

    private suspend fun procesarAcuseRecibo(
        p: PaqueteMesh,
        outbox: GestorOutboxLocal,
        miId: String
    ): Boolean {
        if (p.contenido.startsWith(PREFIJO_RECIBO_GRUPO)) {
            val cuerpo = p.contenido.removePrefix(PREFIJO_RECIBO_GRUPO)
            val sep = cuerpo.lastIndexOf(SEP_RECIBO_GRUPO)
            if (sep <= 0 || sep >= cuerpo.lastIndex) return false
            val chatGrupo = cuerpo.substring(0, sep)
            val msgId = cuerpo.substring(sep + 1)
            val original = outbox.obtenerMensajePropio(msgId, miId) ?: return false
            if (original.destinatarioId != null || original.chatId != chatGrupo) return false
            if (chatGrupalRestringido(chatGrupo)) {
                if (!puedeEnChatRestringido(chatGrupo, miId) || !puedeEnChatRestringido(chatGrupo, p.remitenteId)) return false
                val destino = outbox.prepararDestinosGrupo(miId, msgId, emptyList())
                    .firstOrNull { coincidenIds(it, p.remitenteId) } ?: return false
                return outbox.cerrarDestinoGrupo(miId, msgId, destino, chatGrupo)
            }
            return outbox.confirmarReplicacionGrupo(original.id, miId, chatGrupo)
        }
        val original = outbox.obtenerMensajePropio(p.contenido, miId) ?: return false
        val destino = original.destinatarioId ?: return false
        return coincidenIds(destino, p.remitenteId) && outbox.confirmarEntrega(original.id, miId, destino)
    }

    private fun emitirAcuseRecibo(
        miId: String,
        destino: String,
        contenido: String
    ) {
        scope.launch {
            if (miUsuarioIdProveedor() != miId) return@launch
            val recibo = PaqueteMesh(
                id = UUID.randomUUID().toString(),
                chatId = ProtocoloCanalesMesh.CANAL_RECIBO_DM,
                remitenteId = miId,
                destinatarioId = destino,
                contenido = contenido
            )
            if (!messageRouter.enviarADestino(destino, recibo)) messageRouter.reenviar(recibo)
        }
    }

    private suspend fun persistirPaqueteEntrante(p: PaqueteMesh) {
        if (p.chatId == ProtocoloCanalesMesh.CANAL_IDENT_SYNC && p.contenido.startsWith("[IDENT_REQ:") && p.contenido.endsWith("]")) {
            val partes = p.contenido.removePrefix("[IDENT_REQ:").removeSuffix("]").split(":")
            if (partes.size >= 2) {
                val destId = partes[0]
                val requesterId = partes[1]
                if (!coincidenIds(requesterId, p.remitenteId)) return
                val miId = miUsuarioIdProveedor()
                val coincide = coincidenIds(destId, miId) ||
                    (miId != null && resolverIdentidad?.esMio(destId) == true)
                if (coincide && miId != null) {
                    val pubFirma = gestorIdentidad?.obtenerClavePublicaBase64()
                    val pubE2ee = cifradorE2ee?.obtenerClavePublicaPropia(miId)
                    if (pubFirma != null && pubE2ee != null) {
                        val respuesta = PaqueteMesh(
                            id = "ident-resp-${java.util.UUID.randomUUID()}",
                            chatId = com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_IDENT_SYNC,
                            remitenteId = miId,
                            destinatarioId = requesterId,
                            contenido = "[IDENT:v2:$pubFirma:$pubE2ee]",
                            timestamp = System.currentTimeMillis()
                        )
                        scope.launch {
                            val directo = messageRouter.enviarADestino(requesterId, respuesta)
                            if (!directo) messageRouter.reenviar(respuesta)
                        }
                    }
                }
            }
            return
        }

        if (p.chatId == ProtocoloCanalesMesh.CANAL_IDENT_SYNC && p.contenido.startsWith("[IDENT:v2:") && p.contenido.endsWith("]")) {
            val partes = p.contenido.removePrefix("[IDENT:v2:").removeSuffix("]").split(":")
            if (partes.size == 2) {
                val firmaPub = partes[0]
                val e2eePub = partes[1]

                // Garantizar coherencia criptográfica: la clave de firma anunciada debe coincidir
                // con la clave pública que firmó el paquete mesh.
                if (p.clavePublicaRemitente != null && firmaPub != p.clavePublicaRemitente) {
                    Log.w("RepositorioHibrido", "IDENT:v2 rechazado: firmaPub no coincide con clavePublicaRemitente")
                    return
                }

                // 1. Clave de firma en pines
                if (firmaPub.isNotBlank()) {
                    pinesIdentidad?.fijar(p.remitenteId, firmaPub, com.renea.arete_social.data.crypto.EstadoVerificacionIdentidad.NO_VERIFICADO)
                }

                // 2. Clave E2EE en CifradorE2ee
                if (e2eePub.isNotBlank()) {
                    cifradorE2ee?.let { cifrador ->
                        cifrador.guardarClavePublicaConocida(p.remitenteId, e2eePub, "mesh_no_verificada")
                        // Sincronizar alias conocidos (IK <-> UUID)
                        resolverIdentidad?.let { res ->
                            res.ikDe(p.remitenteId)?.let { ik ->
                                cifrador.guardarClavePublicaConocida(ik, e2eePub, "mesh_no_verificada")
                            }
                            res.usuarioDe(p.remitenteId)?.let { uid ->
                                cifrador.guardarClavePublicaConocida(uid, e2eePub, "mesh_no_verificada")
                            }
                        }
                    }
                }

                // 3. Respuesta recíproca automática: garantiza que el peer remitente también obtenga nuestra clave E2EE
                val miId = miUsuarioIdProveedor()
                if (miId != null && !coincidenIds(p.remitenteId, miId)) {
                    val ahora = System.currentTimeMillis()
                    val ultimoEnvio = ultimoIdentEnviadoPorPeer[p.remitenteId] ?: 0L
                    if (ahora - ultimoEnvio > 15_000L) {
                        ultimoIdentEnviadoPorPeer[p.remitenteId] = ahora
                        val pubFirma = gestorIdentidad?.obtenerClavePublicaBase64()
                        val pubE2ee = cifradorE2ee?.obtenerClavePublicaPropia(miId)
                        if (pubFirma != null && pubE2ee != null) {
                            val respuesta = PaqueteMesh(
                                id = "ident-resp-${java.util.UUID.randomUUID()}",
                                chatId = com.renea.arete_social.domain.model.ProtocoloCanalesMesh.CANAL_IDENT_SYNC,
                                remitenteId = miId,
                                destinatarioId = p.remitenteId,
                                contenido = "[IDENT:v2:$pubFirma:$pubE2ee]",
                                timestamp = ahora
                            )
                            scope.launch {
                                val directo = messageRouter.enviarADestino(p.remitenteId, respuesta)
                                if (!directo) messageRouter.reenviar(respuesta)
                            }
                        }
                    }
                }
            }
            return
        }

        // Ignorar formato legado IDENT v1 sin modificar claves
        if (p.contenido.startsWith("[IDENT:") && p.contenido.endsWith("]")) {
            Log.d("RepositorioHibrido", "Ignorando paquete IDENT legado v1")
            return
        }

        // Canales dedicados al plano de control y sincronización P2P: nunca son mensajes de chat.
        if (com.renea.arete_social.domain.model.ProtocoloCanalesMesh.esCanalP2P(p.chatId)) return
        // Peticiones/respuestas de perfil por Bluetooth: las atiende GestorPerfilBle, no son mensajes.
        if (p.chatId == com.renea.arete_social.domain.model.ProtocoloPerfilBle.CHAT_ID) return
        // Pases de descubrimiento (lugares y eventos compartidos por cercanía): los atiende GestorPasesBle, no son mensajes.
        if (p.chatId == com.renea.arete_social.domain.model.ProtocoloPaseBle.CHAT_ID) return
        // Señales de llamadas y notificaciones de timbre: las procesa GestorLlamadasYAudio, nunca son mensajes de chat.
        if (p.chatId == "senales-mesh" || p.contenido.startsWith("[SENAL:")) return

        // Paquetes internos de la app (JSON con "type"): solo regalos y avisos de amistad se
        // conservan como mensaje (se ven en texto amable). El resto son datos técnicos: nunca
        // deben aparecer como mensajes ni crear chats fantasma.
        if (p.destinatarioId == null) {
            if (messageRouter !is MessageRouterMesh && !chatGrupalRestringido(p.chatId)) {
                miUsuarioIdProveedor()?.let { guardarDifusion(p, it) }
            }
            return
        }
        if (chatGrupalRestringido(p.chatId)) {
            recibirMensajeGrupoRestringido(p)
            return
        }
        // Los DMs de texto se guardan en recibirDirecto; aquí solo van avisos visibles del protocolo.
        if (!TextoMensaje.esProtocolo(p.contenido) || !TextoMensaje.protocoloVisibleEnChat(p.contenido)) return
        val outbox = gestorOutboxLocal ?: return
        val miId = miUsuarioIdProveedor() ?: return
        if (coincidenIds(p.remitenteId, miId) || !coincidenIds(p.destinatarioId, miId) || estaBloqueado(p.remitenteId)) return
        val chatDestino = localChatId(miId, p.remitenteId)
        outbox.registrarChatDirecto(chatDestino, miId, p.remitenteId)
        outbox.guardarRecibido(
            MensajeOutbox(
                id = p.id,
                chatId = chatDestino,
                remitenteId = p.remitenteId,
                destinatarioId = p.destinatarioId,
                contenido = p.contenido,
                timestamp = p.timestamp
            )
        )
    }

    private suspend fun recibirMensajeGrupoRestringido(p: PaqueteMesh) {
        val outbox = gestorOutboxLocal ?: return
        val miId = miUsuarioIdProveedor() ?: return
        if (coincidenIds(p.remitenteId, miId) || !coincidenIds(p.destinatarioId, miId) || estaBloqueado(p.remitenteId)) return
        if (!puedeEnChatRestringido(p.chatId, p.remitenteId) || !puedeEnChatRestringido(p.chatId, miId)) return

        val contenidoClaro = if (p.contenido.startsWith(CommunityMeshSyncManager.PREFIX_CIFRADO)) {
            val datos = runCatching {
                Base64.getDecoder().decode(p.contenido.removePrefix(CommunityMeshSyncManager.PREFIX_CIFRADO))
            }.getOrNull() ?: return
            val contexto = p.copy(contenido = "").datosFirmados()
            val descifrado = descifrarGrupoRestringido(p.chatId, contexto, datos) ?: return
            descifrado.toString(Charsets.UTF_8)
        } else {
            if (requiereCifradoEpocaGrupo(p.chatId)) return
            p.contenido
        }
        if (!contenidoClaro.startsWith(PREFIX_GRP_MSG)) return
        val msg = runCatching {
            json.decodeFromString(MensajeGrupoRestringido.serializer(), contenidoClaro.removePrefix(PREFIX_GRP_MSG))
        }.getOrNull() ?: return
        if (msg.id.isBlank() || msg.id.length > 64 || msg.texto.isBlank()) return
        if (miUsuarioIdProveedor() != miId) return

        val fila = MensajeOutbox(
            id = msg.id,
            chatId = p.chatId,
            remitenteId = p.remitenteId,
            destinatarioId = null,
            contenido = msg.texto,
            timestamp = msg.timestamp?.takeIf { it in 1..p.timestamp } ?: p.timestamp,
            cuentaLocal = miId
        )
        val nuevo = outbox.guardarRecibido(fila)
        if ((nuevo || outbox.coincideGrupoGuardado(fila)) && miUsuarioIdProveedor() == miId) {
            emitirAcuseRecibo(
                miId = miId,
                destino = p.remitenteId,
                contenido = "$PREFIJO_RECIBO_GRUPO${p.chatId}$SEP_RECIBO_GRUPO${msg.id}"
            )
            if (nuevo) runCatching {
                onMensajeNuevoRecibido?.invoke(p.remitenteId, p.chatId, msg.texto, msg.id, p.timestamp)
            }
        }
    }

    private suspend fun guardarDifusion(paquete: PaqueteMesh, miId: String) {
        val almacen = gestorOutboxLocal ?: return
        if (paquete.chatId != ID_CHAT_GENERAL && (miId to paquete.chatId) !in chatsSeguidos) return
        if (!esDifusionChat(paquete) ||
            coincidenIds(paquete.remitenteId, miId) || estaBloqueado(paquete.remitenteId)
        ) return
        if (miUsuarioIdProveedor() != miId) return
        val fila = MensajeOutbox(
            paquete.id, paquete.chatId, paquete.remitenteId,
            contenido = paquete.contenido, timestamp = paquete.timestamp, cuentaLocal = miId
        )
        val nuevo = almacen.guardarRecibido(fila)
        if (nuevo || almacen.coincideGrupoGuardado(fila)) {
            if (miUsuarioIdProveedor() != miId) return
            emitirAcuseRecibo(
                miId = miId,
                destino = paquete.remitenteId,
                contenido = "$PREFIJO_RECIBO_GRUPO${paquete.chatId}$SEP_RECIBO_GRUPO${paquete.id}"
            )
            if (nuevo) runCatching {
                onMensajeNuevoRecibido?.invoke(
                    paquete.remitenteId, paquete.chatId, paquete.contenido, paquete.id, paquete.timestamp
                )
            }
        }
    }

    /** Olvida el estado de sesión en memoria (chats seguidos y cachés efímeras). Se llama al cerrar sesión. */
    fun reiniciarSesion() {
        chatsSeguidos.clear()
        ultimoIdentEnviadoPorPeer.clear()
        ultimaRetencionOutboxMs = 0L
        despertarOutbox.trySend(Unit)
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /** Deriva el chatId Mesh determinístico y único a partir de dos IDs de usuario normalizados. */
    private fun localChatId(uid1: String, uid2: String): String {
        val u1 = (resolverIdentidad?.usuarioDe(uid1) ?: uid1).removePrefix("invitado-local-").trim().lowercase()
        val u2 = (resolverIdentidad?.usuarioDe(uid2) ?: uid2).removePrefix("invitado-local-").trim().lowercase()
        val primero = if (u1 < u2) u1 else u2
        val segundo = if (u1 < u2) u2 else u1
        val hash = java.security.MessageDigest.getInstance("SHA-256")
            .digest("$primero:$segundo".toByteArray(Charsets.UTF_8))
            .toHex()
            .take(16)
        return "$PREFIJO_LOCAL_DM$hash"
    }

    /** Resuelve el id del interlocutor a partir de los mensajes guardados en el chat local. */
    private suspend fun resolverPorPrefijo(chatId: String, miId: String): String? {
        return gestorOutboxLocal?.obtenerMensajesPorChat(chatId, miId)?.firstNotNullOfOrNull { m ->
            when {
                coincidenIds(m.destinatarioId, miId) && !coincidenIds(m.remitenteId, miId) -> m.remitenteId
                m.destinatarioId != null && coincidenIds(m.remitenteId, miId) -> m.destinatarioId
                else -> null
            }
        }
    }

    // ── chats ────────────────────────────────────────────────────────────────

    override suspend fun crearChat(tipo: TipoChat): Chat =
        Chat(id = UUID.randomUUID().toString(), tipo = tipo)

    override suspend fun obtenerOCrearChatDirecto(usuarioId1: String, usuarioId2: String): String {
        val miId = miUsuarioIdProveedor() ?: usuarioId1
        val otro = if (usuarioId1 == miId) usuarioId2 else usuarioId1
        val local = localChatId(usuarioId1, usuarioId2)
        gestorOutboxLocal?.registrarChatDirecto(local, miId, otro)
        return local
    }

    override suspend fun buscarChatDirectoExistente(usuarioId1: String, usuarioId2: String): String? {
        val local = localChatId(usuarioId1, usuarioId2)
        val tieneLocal = gestorOutboxLocal?.obtenerMensajesPorChat(local, usuarioId1)?.any {
            coincidenIds(it.remitenteId, usuarioId1) || coincidenIds(it.destinatarioId, usuarioId1)
        } == true
        return if (tieneLocal) local else null
    }

    override suspend fun obtenerDestinatarioChatDirecto(chatId: String, usuarioIdActual: String): String? {
        if (chatId == ID_CHAT_GENERAL || chatGrupalRestringido(chatId)) return null
        val outbox = gestorOutboxLocal

        // 1. Mapa local persistido (sin red, sin adivinar).
        outbox?.obtenerOtroDeChatDirecto(chatId, usuarioIdActual)?.takeIf { it.isNotBlank() }?.let { return it }

        // 2. Historial local: solo filas con destinatario (DMs). Las de grupo tienen destinatario NULL.
        outbox?.obtenerDestinatarioDirecto(chatId, usuarioIdActual)?.takeIf { it.isNotBlank() }?.let { return it }

        // 3. `local-dm-…`: resolver por prefijo o derivación directa
        if (chatId.startsWith(PREFIJO_LOCAL_DM)) return resolverPorPrefijo(chatId, usuarioIdActual)

        return null
    }

    override suspend fun obtenerTodosMisChatsDirectos(usuarioIdActual: String): Map<String, String> {
        val mapa = mutableMapOf<String, String>()
        val outbox = gestorOutboxLocal
        if (outbox != null) {
            outbox.obtenerChatsDirectosLocales(usuarioIdActual).forEach { (chat, otro) ->
                if (!mapa.containsKey(chat)) mapa[chat] = otro
            }
            // Historial de versiones anteriores: solo mensajes directos de la cuenta actual, nunca grupos ni otras sesiones.
            for (msg in outbox.obtenerMensajesDirectosDeUsuario(usuarioIdActual)) {
                val dest = msg.destinatarioId ?: continue
                val otro = when {
                    coincidenIds(msg.remitenteId, usuarioIdActual) -> dest
                    coincidenIds(dest, usuarioIdActual) -> msg.remitenteId
                    else -> continue
                }
                if (otro != usuarioIdActual && !mapa.containsKey(msg.chatId)) mapa[msg.chatId] = otro
            }
        }
        return mapa.entries
            .groupBy({ it.value }, { it.key })
            .map { (otro, chats) -> (chats.firstOrNull { !it.startsWith(PREFIJO_LOCAL_DM) } ?: chats.first()) to otro }
            .toMap()
    }

    override suspend fun obtenerUltimoMensajeLocal(chatId: String, usuarioIdActual: String): Mensaje? {
        if (chatGrupalRestringido(chatId)) return null
        val outbox = gestorOutboxLocal ?: return null
        val otro = outbox.obtenerOtroDeChatDirecto(chatId, usuarioIdActual)
        val candidatos = setOfNotNull(chatId, otro?.let { localChatId(usuarioIdActual, it) })
        return candidatos.flatMap { outbox.obtenerMensajesPorChat(it, usuarioIdActual) }
            .filter { it.destinatarioId == null || coincidenIds(it.remitenteId, usuarioIdActual) ||
                coincidenIds(it.destinatarioId, usuarioIdActual) }
            .maxByOrNull { it.timestamp }?.toDomain()
    }

    override suspend fun obtenerUltimosMensajes(chatIds: List<String>): Map<String, Mensaje> {
        if (chatIds.isEmpty()) return emptyMap()
        val miId = miUsuarioIdProveedor() ?: ""
        val resultado = mutableMapOf<String, Mensaje>()

        for (cId in chatIds) {
            val localMsg = obtenerUltimoMensajeLocal(cId, miId)
            if (localMsg != null) {
                resultado[cId] = localMsg
            }
        }
        return resultado
    }

    // ── Outbox ───────────────────────────────────────────────────────────────

    /**
     * Drena la Outbox republicando paquetes pendientes a la red Mesh.
     */
    suspend fun drenarOutbox() {
        republicarPendientesPorMesh()
    }

    /** Store-and-forward PERSISTENTE: reemite por Mesh lo pendiente (sobrevive a reinicios del proceso). */
    suspend fun republicarPendientesPorMesh() = republicarPendientesPorMesh(ruta = null)

    private suspend fun republicarPendientesPorMesh(ruta: MessageRouterMesh.RutaLocalDisponible?) = mutexDrenaje.withLock {
        val outbox = gestorOutboxLocal ?: return@withLock
        val miId = miUsuarioIdProveedor() ?: return@withLock
        if (ruta != null && miId != ruta.cuenta) return@withLock
        val ahoraMs = System.currentTimeMillis()
        if (ahoraMs - ultimaRetencionOutboxMs >= INTERVALO_RETENCION_OUTBOX_MS) {
            outbox.aplicarRetencionYCuotas(ahoraMs = ahoraMs)
            ultimaRetencionOutboxMs = ahoraMs
        }
        if (messageRouter.peersConectados.value == 0) return@withLock
        outbox.obtenerPendientes(miId, MAX_PENDIENTES_REPUBLICAR, destinatario = ruta?.destinatario)
            .forEach { item ->
                if (miUsuarioIdProveedor() != miId) return@withLock
                if (chatGrupalRestringido(item.chatId)) {
                    if (ruta != null) return@forEach
                    if (ahoraMs - item.timestamp >= VIGENCIA_REPLICA_PRIVADA_MS ||
                        item.contenido.length > PaqueteMesh.MAX_CONTENIDO_MESH_CHARS
                    ) {
                        for (destino in outbox.prepararDestinosGrupo(miId, item.id, emptyList())) {
                            outbox.cerrarDestinoGrupo(miId, item.id, destino, chatId = null)
                        }
                        outbox.marcarIncompatible(item)
                        return@forEach
                    }
                    if (!puedeEnChatRestringido(item.chatId, miId)) {
                        outbox.registrarIntento(item, aceptado = false, grupoRestringido = true)
                        return@forEach
                    }
                    val audiencia = audienciaChatRestringido(item.chatId)
                        .filter { it.isNotBlank() && !coincidenIds(it, miId) && !estaBloqueado(it) &&
                            puedeEnChatRestringido(item.chatId, it) }
                        .distinct()
                    val destinos = outbox.prepararDestinosGrupo(miId, item.id, audiencia)
                    if (destinos.isEmpty()) {
                        outbox.registrarIntento(item, aceptado = false, grupoRestringido = true)
                        return@forEach
                    }
                    val payloadClaro = PREFIX_GRP_MSG + json.encodeToString(
                        MensajeGrupoRestringido.serializer(),
                        MensajeGrupoRestringido(item.id, item.contenido, item.timestamp)
                    )
                    val requiereEpoca = requiereCifradoEpocaGrupo(item.chatId)
                    var algunoEnviado = false
                    for (registrado in destinos) {
                        if (miUsuarioIdProveedor() != miId || !puedeEnChatRestringido(item.chatId, miId)) return@withLock
                        if (!puedeEnChatRestringido(item.chatId, registrado) || estaBloqueado(registrado)) {
                            outbox.cerrarDestinoGrupo(miId, item.id, registrado, chatId = null)
                            continue
                        }
                        val dest = resolverIdentidad?.usuarioDe(registrado) ?: registrado
                        val base = PaqueteMesh(
                            id = UUID.randomUUID().toString(),
                            chatId = item.chatId,
                            remitenteId = item.remitenteId,
                            destinatarioId = dest,
                            contenido = payloadClaro,
                            timestamp = System.currentTimeMillis()
                        )
                        val contenidoFinal = if (requiereEpoca) {
                            val sobre = cifrarGrupoRestringido(
                                item.chatId,
                                base.copy(contenido = "").datosFirmados(),
                                payloadClaro.toByteArray(Charsets.UTF_8)
                            ) ?: continue
                            CommunityMeshSyncManager.PREFIX_CIFRADO + Base64.getEncoder().encodeToString(sobre)
                        } else payloadClaro
                        if (contenidoFinal.length > PaqueteMesh.MAX_CONTENIDO_MESH_CHARS) continue
                        val paqueteFinal = base.copy(contenido = contenidoFinal)
                        val directo = messageRouter.enviarADestino(dest, paqueteFinal)
                        val ok = directo || messageRouter.reenviarConConfirmacion(paqueteFinal)
                        if (ok) algunoEnviado = true
                    }
                    outbox.registrarIntento(item, algunoEnviado, grupoRestringido = true)
                    return@forEach
                }
                if (item.contenido.length > PaqueteMesh.MAX_CONTENIDO_MESH_CHARS ||
                    (item.destinatarioId != null && cifradorE2ee?.esCifrado(item.contenido) != true)
                ) {
                    outbox.marcarIncompatible(item)
                    return@forEach
                }
                val meshChat = item.destinatarioId?.let { localChatId(miId, it) } ?: item.chatId
                val paquete = PaqueteMesh(
                    id = item.id,
                    chatId = meshChat,
                    remitenteId = item.remitenteId,
                    destinatarioId = item.destinatarioId,
                    contenido = item.contenido,
                    timestamp = item.timestamp,
                    reintentoDifusion = item.intentos.takeIf { it > 0 && item.destinatarioId == null }
                )
                val destino = item.destinatarioId
                if (ruta != null && destino != null) {
                    if (messageRouter.enviarPorTransporte(destino, paquete, setOf(ruta.canal))) {
                        outbox.registrarIntento(item, aceptado = true)
                    }
                } else {
                    val directo = item.intentos == 0 && destino != null &&
                        messageRouter.enviarADestino(destino, paquete)
                    outbox.registrarIntento(item, directo || messageRouter.reenviarConConfirmacion(paquete))
                }
            }
    }

    // ── enviar ───────────────────────────────────────────────────────────────

    override suspend fun enviarMensaje(
        chatId: String,
        remitenteId: String,
        contenido: String,
        idMensaje: String?,
        timestamp: Long?
    ): Mensaje {
        if (chatGrupalRestringido(chatId)) {
            check(coincidenIds(miUsuarioIdProveedor(), remitenteId) && puedeEnChatRestringido(chatId, remitenteId)) {
                "No tienes permiso para escribir en este chat restringido."
            }
        }
        val mensajeId = idMensaje ?: UUID.randomUUID().toString()
        val ahora = timestamp ?: System.currentTimeMillis()

        // null para general/salas/eventos: NUNCA se inventa un destinatario.
        val destinatario = obtenerDestinatarioChatDirecto(chatId, remitenteId)
        if (destinatario != null && estaBloqueado(destinatario)) {
            throw IllegalStateException("No puedes enviar mensajes a un usuario bloqueado.")
        }
        chatsSeguidos.add(remitenteId to chatId)

        // El chat directo requiere cifrado incluso para texto que parece una señal de control.
        if (destinatario != null) {
            val cifrado = cifradorE2ee?.esCifrado(contenido) == true
            if (!cifrado) {
                Log.e("RepositorioHibrido", "H-03: se bloqueó un intento de enviar un DM sin cifrar")
                throw IllegalStateException("DM sin cifrar bloqueado por seguridad")
            }
        }
        require(!chatId.startsWith(PREFIJO_LOCAL_DM) || destinatario != null) { "No se resolvió el destinatario" }
        require(contenido.length <= PaqueteMesh.MAX_CONTENIDO_MESH_CHARS) { "El mensaje supera el tamaño permitido" }

        // 1. Persistir primero (garantía de no-pérdida).
        val outboxItem = MensajeOutbox(
            id = mensajeId,
            chatId = chatId,
            remitenteId = remitenteId,
            destinatarioId = destinatario,
            contenido = contenido,
            timestamp = ahora
        )
        try {
            gestorOutboxLocal?.guardarMensaje(outboxItem)
        } finally {
            // La escritura puede haberse confirmado aunque la pantalla haya cancelado el envío.
            despertarOutbox.trySend(Unit)
        }

        return outboxItem.toDomain()
    }

    // ── observar ─────────────────────────────────────────────────────────────

    override fun observarMensajes(chatId: String): Flow<List<Mensaje>> = channelFlow {
        val mapa = ConcurrentHashMap<String, Mensaje>()
        suspend fun emitir() = send(mapa.values.sortedBy { it.timestamp })
        send(emptyList())

        val miId = miUsuarioIdProveedor()
        val otroId = if (miId != null) runCatching { obtenerDestinatarioChatDirecto(chatId, miId) }.getOrNull() else null
        val meshChatId = when {
            chatId.startsWith(PREFIJO_LOCAL_DM) -> chatId
            otroId != null && miId != null -> localChatId(miId, otroId)
            else -> chatId
        }
        // Registrar ANTES de suscribirse: el receptor global ya guarda los mensajes de grupo de este chat.
        if (miId != null) {
            chatsSeguidos.add(miId to chatId)
            chatsSeguidos.add(miId to meshChatId)
        }
        val chatsABuscar = setOf(chatId, meshChatId)

        val outbox = gestorOutboxLocal
        if (outbox != null) {
            launch {
                // StateFlow: emite el valor actual al suscribirse (= carga inicial) y luego cada cambio.
                merge(outbox.outboxCambios, cambiosAccesoChat(chatId)).collect {
                    mapa.clear()
                    for (c in chatsABuscar) {
                        if (miId == null || miUsuarioIdProveedor() != miId ||
                            (chatGrupalRestringido(c) && !puedeEnChatRestringido(c, miId))
                        ) continue
                        outbox.obtenerMensajesPorChat(c, miId)
                            .filter { it.destinatarioId == null || coincidenIds(it.remitenteId, miId) || coincidenIds(it.destinatarioId, miId) }
                            .filter { !TextoMensaje.esProtocolo(it.contenido) || TextoMensaje.protocoloVisibleEnChat(it.contenido) }
                            .forEach { mapa["${it.remitenteId}:${it.id}"] = it.toDomain() }
                    }
                    emitir()
                }
            }
        } else {
            // Sin persistencia local (tests): escuchar la Mesh en vivo.
            launch {
                messageRouter.paquetesEntrantes(meshChatId).collect { p ->
                    val actualId = miUsuarioIdProveedor()
                    if (chatGrupalRestringido(chatId) &&
                        (actualId == null || !puedeEnChatRestringido(chatId, actualId) || !puedeEnChatRestringido(chatId, p.remitenteId))
                    ) return@collect
                    mapa[p.id] = Mensaje(p.id, chatId, p.remitenteId, p.contenido, p.timestamp)
                    emitir()
                }
            }
        }
    }

    override suspend fun eliminarMensaje(mensajeId: String): Boolean {
        return gestorOutboxLocal?.eliminarMensaje(mensajeId, miUsuarioIdProveedor() ?: return false) == true
    }

    override suspend fun eliminarConversacion(chatId: String): Boolean {
        val miId = miUsuarioIdProveedor() ?: return false
        val otro = obtenerDestinatarioChatDirecto(chatId, miId)
        val altChatId = otro?.let { localChatId(miId, it) }
        val borrado = gestorOutboxLocal?.eliminarConversacion(chatId, altChatId, miId) ?: false
        chatsSeguidos.remove(miId to chatId)
        altChatId?.let { chatsSeguidos.remove(miId to it) }
        return borrado
    }
}
