package com.renea.arete_social.domain.mesh

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Enrutador de mensajes de la red mallada (Mesh).
 */
interface MessageRouter {
    suspend fun enrutar(paquete: PaqueteMesh, origenMac: String? = null)
    suspend fun reenviar(paquete: PaqueteMesh)

    /** Paquetes recibidos cuyo chatId coincide exactamente con [chatId]. */
    fun paquetesEntrantes(chatId: String): Flow<PaqueteMesh>

    /** Todos los paquetes recibidos por este nodo. */
    fun todosLosPaquetesEntrantes(): Flow<PaqueteMesh>

    /**
     * Paquetes recibidos cuyo destinatarioId es [miId] y cuyo chatId es de
     * formato local ("local-dm-…"). Usado para entregar mensajes directos entrantes.
     */
    fun paquetesParaMi(miId: String): Flow<PaqueteMesh>


    /** Número de peers conectados (incluye puente a Internet si hay red). */
    val peersConectados: StateFlow<Int>

    /** Número de peers conectados por canales locales de baja latencia ("ble" o "wifi"). */
    val peersLocalesConectados: StateFlow<Int>
        get() = peersConectados

    /**
     * §2.1 — Emite el `remitenteId` de un peer cuya clave pública TOFU no coincide con el
     * pin guardado previamente. La UI debe mostrar un banner de
     * advertencia de seguridad cuando recibe este evento.
     */
    val alertaClaveTofu: SharedFlow<String>
        get() = kotlinx.coroutines.flow.MutableSharedFlow()

    /**
     * Consulta si un remitente tiene una alerta TOFU no resuelta actualmente.
     */
    fun tieneAlertaTofu(remitenteId: String): Boolean = false

    /**
     * Permite al usuario confiar explícitamente en una nueva identidad presentada por [remitenteId]
     * tras una alerta TOFU (por ejemplo, si el contacto reinstaló la app o cambió de dispositivo).
     */
    fun confiarEnNuevaIdentidad(remitenteId: String) {}

    /** Olvida estado de sesión (dedup y paquetes pendientes). Se llama al cerrar sesión. */
    fun reiniciar() {}

    fun registrarPeer(peer: PeerConnection)
    fun removerPeer(dispositivoId: String)

    /** Firma criptográficamente un paquete propio usando la identidad del dispositivo actual. */
    fun firmarPaquete(paquete: PaqueteMesh): PaqueteMesh = paquete

    /** H-06: Devuelve el usuarioId autenticado criptográficamente asociado a una MAC Bluetooth. */
    fun usuarioAutenticadoDe(mac: String): String? = null

    /**
     * Entrega un paquete únicamente al peer conectado asociado al [destinatarioId] sin retransmitirlo
     * por broadcast a los demás nodos. Usado por la sincronización P2P para evitar saturar el canal.
     * Retorna true si se encontró la conexión directa y se entregó exitosamente.
     */
    suspend fun enviarADestino(destinatarioId: String, paquete: PaqueteMesh): Boolean = false

    /**
     * Devuelve los tipos de canal conectados directamente para [peerId] ("ble", "wifi", "internet").
     */
    fun canalesDePeer(peerId: String): Set<String> = emptySet()

    /**
     * Entrega un paquete dirigido a [destinatarioId] restringiendo el envío a [canalesPermitidos]
     * ("ble", "wifi", "internet") cuando no es null, ordenando por prioridad de baja latencia.
     */
    suspend fun enviarPorTransporte(
        destinatarioId: String,
        paquete: PaqueteMesh,
        canalesPermitidos: Set<String>? = null
    ): Boolean = enviarADestino(destinatarioId, paquete)

    /**
     * Reenvía [paquete] únicamente por los enlaces locales indicados en [canalesPermitidos]
     * sin pasar por el gateway de Internet ni almacenar balizas efímeras en el Outbox.
     */
    suspend fun reenviarLocal(
        paquete: PaqueteMesh,
        canalesPermitidos: Set<String> = setOf("wifi", "ble")
    ): Boolean {
        reenviar(paquete)
        return true
    }

    /** Reenvía [paquete] y devuelve true si al menos un peer conectado aceptó la transmisión. */
    suspend fun reenviarConConfirmacion(paquete: PaqueteMesh): Boolean {
        reenviar(paquete)
        return true
    }
}
