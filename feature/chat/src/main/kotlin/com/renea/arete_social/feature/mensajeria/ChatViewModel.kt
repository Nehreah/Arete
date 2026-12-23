package com.renea.arete_social.feature.mensajeria

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.model.Mensaje
import com.renea.arete_social.domain.model.MotivoReporte
import com.renea.arete_social.domain.repository.EnvioDeReporteNoDisponible
import com.renea.arete_social.domain.repository.RepositorioMensajes
import com.renea.arete_social.domain.repository.RepositorioModeracion
import com.renea.arete_social.domain.repository.RepositorioUsuarios
import com.renea.arete_social.domain.repository.ResolverIdentidad
import com.renea.arete_social.domain.repository.ResolverPerfiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Gestiona un chat individual o grupal identificado por [chatId].
 * Si el chat es persona a persona (1-a-1) y ambos cuentan con claves públicas,
 * activa automáticamente el Cifrado de Extremo a Extremo (E2EE) con ECDH + AES-GCM.
 *
 * @param messageRouter Opcional. Cuando se proporciona, este ViewModel observa
 *   [MessageRouter.alertaClaveTofu] y expone los eventos de cambio de clave TOFU
 *   a la UI para mostrar un banner de advertencia de seguridad (§2.1).
 */
class ChatViewModel(
    private val repositorioMensajes: RepositorioMensajes,
    repositorioUsuarios: RepositorioUsuarios,
    cifradorE2ee: CifradorE2ee,
    private val chatId: String,
    private val usuarioId: String,
    messageRouter: MessageRouter? = null,
    repositorioModeracion: RepositorioModeracion? = null,
    resolverPerfiles: ResolverPerfiles? = null,
    resolverIdentidad: ResolverIdentidad? = null
) : ViewModel() {

    private val _estado = MutableStateFlow<ChatUiState>(ChatUiState.Listo(mensajes = emptyList()))
    val estado: StateFlow<ChatUiState> = _estado.asStateFlow()
    private val identidad = IdentidadDelChat(
        repositorioUsuarios, cifradorE2ee, resolverIdentidad, messageRouter, usuarioId, viewModelScope
    )

    /**
     * §2.1 — ID del peer cuya clave TOFU cambió y no pudo validarse contra una clave previa conocida.
     * La UI muestra un banner de advertencia de seguridad mientras este valor no sea null.
     * El usuario puede descartar el banner llamando a [descartarAlertaTofu].
     */
    val alertaTofuPeerId: StateFlow<String?> = identidad.alertaTofu

    fun descartarAlertaTofu() = identidad.descartarAlertaTofu()

    /**
     * Confirma la nueva identidad criptográfica de un contacto (por ejemplo tras reinstalación de app).
     * Reinicia el pin TOFU en el router, borra la clave E2EE obsoleta, solicita nuevo IDENT v2
     * y reintenta el descifrado de los mensajes en pantalla.
     */
    fun confiarEnNuevaIdentidad(peerId: String) {
        identidad.confiarEnNuevaIdentidad(peerId)
        if (historial.tieneMensajesObservados) {
            viewModelScope.launch {
                actualizarMensajes()
            }
        }
    }

    private val perfiles = PerfilesDelChat(repositorioUsuarios, resolverPerfiles)
    private val envio = EnvioDelChat(repositorioMensajes, cifradorE2ee, chatId, usuarioId)
    private val moderacion = repositorioModeracion?.let { ModeracionDelChat(it, chatId) }
    private val recepcion = RecepcionDelChat(
        cifrador = cifradorE2ee,
        usuarioId = usuarioId,
        destinatarioDirecto = { identidad.destinatario },
        claveDelDestinatario = { identidad.claveDestinatario },
        clavePublicaDe = identidad::clavePublicaDe
    )

    private val historial = HistorialDelChat(usuarioId)
    private var jobObservar: kotlinx.coroutines.Job? = null
    /** Carga inicial (destinatario y clave E2EE). Enviar sin abrir el chat debe esperarla para cifrar bien. */
    private var jobInicial: kotlinx.coroutines.Job? = null

    init {
        jobInicial = viewModelScope.launch {
            // E2EE solo en chats 1-a-1. Qué chat es directo lo decide el repositorio.
            val destinatario = runCatching {
                repositorioMensajes.obtenerDestinatarioChatDirecto(chatId, usuarioId)
            }.getOrNull()
            destinatario?.let { destId ->
                val destUsuario = identidad.cargar(destId)
                perfiles.recordar(destId, destUsuario?.nombre, destUsuario?.foto)
                // Cabecera del chat 1-a-1: se publica ya, antes de que llegue el primer mensaje.
                val actual = _estado.value
                if (actual is ChatUiState.Listo) {
                    _estado.value = actual.copy(
                        interlocutor = InterlocutorUi(destId, perfiles.nombreDe(destId), destUsuario?.foto)
                    )
                }
            }
            reanudar()
        }
        identidad.observar {
            val actual = _estado.value
            if (actual is ChatUiState.Listo && actual.errorEnvio != null) {
                _estado.value = actual.copy(errorEnvio = null)
            }
            if (historial.tieneMensajesObservados) {
                actualizarMensajes()
            }
        }
    }

    fun reanudar() {
        if (jobObservar?.isActive == true) return
        jobObservar = viewModelScope.launch {
            repositorioMensajes.observarMensajes(chatId)
                .catch {
                    // Si falla el sondeo en la red, mantenemos los mensajes locales
                }
                .collect { mensajes ->
                    historial.actualizarObservados(mensajes)
                    actualizarMensajes()
                }
        }
    }

    fun pausar() {
        jobObservar?.cancel()
        jobObservar = null
    }

    private suspend fun actualizarMensajes() {
        val mensajesUi = historial.mensajesVisibles().map { mensaje ->
            val contenido = recepcion.mostrar(mensaje)

            MensajeUi(
                id = mensaje.id,
                remitenteId = mensaje.remitenteId,
                remitenteNombre = perfiles.nombreDe(mensaje.remitenteId),
                remitenteFoto = perfiles.fotoDe(mensaje.remitenteId),
                contenido = contenido.texto,
                timestamp = mensaje.timestamp,
                esPropio = mensaje.remitenteId == usuarioId,
                esE2ee = contenido.cifrado,
                estadoEntrega = mensaje.estadoEntrega
            )
        }

        val esE2eeActivo = identidad.claveDestinatario != null
        val actual = _estado.value
        _estado.value = if (actual is ChatUiState.Listo) {
            actual.copy(mensajes = mensajesUi, esE2ee = esE2eeActivo)
        } else {
            ChatUiState.Listo(mensajes = mensajesUi, esE2ee = esE2eeActivo)
        }
    }

    /**
     * Envía un mensaje directo sin tener el chat abierto (p. ej. responder al estado de un Michi desde el mapa).
     * Espera a conocer al destinatario y su clave pública para respetar el E2EE, igual que [enviar].
     * Devuelve true si el mensaje se entregó o quedó en cola; false si no se pudo cifrar o enviar.
     */
    suspend fun enviarSinAbrir(contenido: String, requiereChatDirecto: Boolean = false): Boolean {
        val textoLimpio = contenido.trim()
        if (textoLimpio.isBlank()) return false
        jobInicial?.join()
        if (requiereChatDirecto && identidad.destinatario == null) return false
        identidad.recuperarClaveParaRespuestaRapida()
        val preparada = envio.preparar(textoLimpio, identidad.destinatario, identidad.claveDestinatario)
        if (preparada !is EnvioDelChat.Preparacion.Lista) return false
        return envio.guardar(preparada).isSuccess
    }

    fun enviar(contenido: String) {
        val textoLimpio = contenido.trim()
        if (textoLimpio.isBlank()) return
        val actual = _estado.value
        if (actual !is ChatUiState.Listo) return

        // H-03: Si la carga inicial (destinatario + clave E2EE) aún no terminó,
        // esperar su finalización en lugar de degradar silenciosamente a texto plano.
        if (jobInicial?.isActive == true) {
            viewModelScope.launch {
                jobInicial?.join()
                enviarInterno(textoLimpio)
            }
            return
        }

        if (!identidad.intentarEnvioInmediato()) {
            viewModelScope.launch {
                identidad.esperarClaveParaEnvio()
                enviarInterno(textoLimpio)
            }
            return
        }

        enviarInterno(textoLimpio)
    }

    private fun enviarInterno(textoLimpio: String) {
        val actual = _estado.value
        if (actual !is ChatUiState.Listo) return

        identidad.recuperarClaveParaEnvio()
        val resultadoPreparacion = envio.preparar(textoLimpio, identidad.destinatario, identidad.claveDestinatario)
        val preparada = when (resultadoPreparacion) {
            is EnvioDelChat.Preparacion.Lista -> resultadoPreparacion
            EnvioDelChat.Preparacion.FalloCifrado -> {
                _estado.value = actual.copy(errorEnvio = "No se pudo cifrar el mensaje; NO se envió. Inténtalo de nuevo.")
                return
            }
            EnvioDelChat.Preparacion.SinClave -> {
                _estado.value = actual.copy(errorEnvio = "Intercambiando clave segura con esta persona. Por favor reintenta en unos segundos.")
                return
            }
        }
        if (actual.errorEnvio != null) _estado.value = actual.copy(errorEnvio = null)

        val ahora = System.currentTimeMillis()
        val nuevoMensajeId = UUID.randomUUID().toString()

        // Eco local inmediato: guarda en pendientes con el ID definitivo
        val pendiente = Mensaje(
            id = nuevoMensajeId,
            chatId = chatId,
            remitenteId = usuarioId,
            contenido = preparada.contenido,
            timestamp = ahora
        )
        historial.agregarPendiente(pendiente)

        viewModelScope.launch {
            actualizarMensajes()
            _estado.value = (_estado.value as? ChatUiState.Listo)?.copy(enviando = true) ?: _estado.value

            val resultado = envio.guardar(preparada, idMensaje = nuevoMensajeId, timestamp = ahora)
            historial.terminarEnvio(nuevoMensajeId, resultado.getOrNull())

            actualizarMensajes()
            _estado.value = (_estado.value as? ChatUiState.Listo)?.copy(
                enviando = false,
                errorEnvio = if (resultado.isFailure) "No se pudo guardar o enviar el mensaje." else null
            ) ?: _estado.value
        }
    }

    // ========================================================
    // Moderación — solo aplica en chats 1-a-1
    // ========================================================

    /** Bloquea al interlocutor de este chat. No aplica en salas o chat general. */
    fun bloquearInterlocutor() {
        val destId = identidad.destinatario ?: return
        val moderacion = moderacion ?: return
        viewModelScope.launch {
            val aviso = if (moderacion.bloquear(destId))
                "Usuario bloqueado." else "No se pudo bloquear. Intenta de nuevo."
            publicarAvisoModeracion(aviso)
        }
    }

    /** Envía un reporte de conversación contra el interlocutor. */
    fun enviarReporteConversacion(motivo: MotivoReporte, descripcion: String) {
        val destId = identidad.destinatario ?: return
        val moderacion = moderacion ?: return
        viewModelScope.launch {
            val aviso = moderacion.reportar(destId, motivo, descripcion).fold(
                onSuccess = { "Reporte enviado." },
                onFailure = { (it as? EnvioDeReporteNoDisponible)?.message ?: "No se pudo enviar el reporte." }
            )
            publicarAvisoModeracion(aviso)
        }
    }

    /** Limpia el aviso de moderación una vez que la UI lo ha mostrado. */
    fun consumirAvisoModeracion() = publicarAvisoModeracion(null)

    private fun publicarAvisoModeracion(aviso: String?) {
        _estado.value = (_estado.value as? ChatUiState.Listo)
            ?.copy(avisoModeracion = aviso) ?: _estado.value
    }

    /** Elimina un mensaje propio del chat (actualización optimista inmediata en UI y borrado en repositorio). */
    fun eliminarMensaje(mensajeId: String, onEliminado: () -> Unit = {}) {
        val actual = _estado.value
        if (actual !is ChatUiState.Listo) return

        viewModelScope.launch {
            if (!repositorioMensajes.eliminarMensaje(mensajeId)) {
                _estado.value = (_estado.value as? ChatUiState.Listo)?.copy(errorEnvio = "No se pudo borrar el mensaje.") ?: return@launch
                return@launch
            }
            historial.eliminarPropio(mensajeId)
            onEliminado()
            actualizarMensajes()
        }
    }

    /** Elimina la conversación entera con todos sus mensajes e historial. */
    fun eliminarConversacion(onCompletado: () -> Unit = {}) {
        viewModelScope.launch {
            repositorioMensajes.eliminarConversacion(chatId)
            historial.vaciar()
            actualizarMensajes()
            onCompletado()
        }
    }

    /** Elimina cualquier conversación por su chatId directamente (ej. desde lista de Activos). */
    fun eliminarConversacionDirecta(chatIdABorrar: String, onCompletado: () -> Unit = {}) {
        viewModelScope.launch {
            repositorioMensajes.eliminarConversacion(chatIdABorrar)
            if (chatIdABorrar == chatId) {
                historial.vaciar()
                actualizarMensajes()
            }
            onCompletado()
        }
    }
}
