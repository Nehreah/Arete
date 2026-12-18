package com.renea.arete_social.domain.mesh

import com.renea.arete_social.domain.model.Dispositivo
import kotlinx.coroutines.flow.Flow

enum class TransporteMesh(val canal: String) {
    WIFI_LAN("wifi"), BLUETOOTH("ble"), INTERNET("internet")
}

/**
 * Representa un enlace de comunicación directo (Punto a Punto) con un dispositivo vecino.
 * Modela el transporte de bajo nivel sobre Bluetooth Low Energy, Wi-Fi Direct o Sockets locales.
 */
interface PeerConnection {
    val dispositivo: Dispositivo
    val transporte: TransporteMesh
        get() = when {
            dispositivo.id.startsWith("wifi:") -> TransporteMesh.WIFI_LAN
            dispositivo.id.startsWith("internet:") -> TransporteMesh.INTERNET
            else -> TransporteMesh.BLUETOOTH
        }
    suspend fun conectar(): Boolean
    suspend fun desconectar()
    suspend fun enviar(paquete: PaqueteMesh): Boolean
    fun observarPaquetes(): Flow<PaqueteMesh>
    fun estaConectado(): Boolean
}
