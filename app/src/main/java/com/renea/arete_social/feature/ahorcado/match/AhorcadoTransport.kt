package com.renea.arete_social.feature.ahorcado.match

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/** Un teléfono cercano al que se puede retar. [userId] es el id de usuario de Aréte. */
data class AhorcadoPeer(val userId: String, val displayName: String)

/**
 * Un sobre recibido. [authenticatedPeerId] lo pone la malla (paquete firmado y verificado con la identidad
 * de Aréte), NO el contenido del sobre. [signed] es false si el paquete no traía firma.
 */
data class AhInbound(val envelope: AhEnvelope, val authenticatedPeerId: String, val signed: Boolean)

/**
 * Canal del duelo sobre la malla de Aréte. El dominio del juego solo conoce esta interfaz: la implementación
 * real es un adaptador de `MessageRouter` (BLE GATT / Wi‑Fi LAN) y se puede cambiar sin tocar la máquina.
 */
interface AhorcadoTransport {
    /** Sobres ya decodificados y dirigidos a este teléfono. Lo ilegible se descarta antes de llegar aquí. */
    val incoming: Flow<AhInbound>

    /** Teléfonos con enlace directo ahora mismo (BLE o Wi‑Fi). 0 = no hay a quién enviar. */
    val linkedPeers: StateFlow<Int>

    /** true si se entregó a un enlace directo. No es acuse de aplicación: eso lo da el propio protocolo. */
    suspend fun send(peerId: String, envelope: AhEnvelope): Boolean
}

/** Sin malla: la función queda inerte. */
object NoAhorcadoTransport : AhorcadoTransport {
    override val incoming: Flow<AhInbound> = emptyFlow()
    override val linkedPeers: StateFlow<Int> = MutableStateFlow(0)
    override suspend fun send(peerId: String, envelope: AhEnvelope): Boolean = false
}
