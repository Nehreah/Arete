package com.renea.arete_social.data.mesh

import com.renea.arete_social.domain.mesh.PaqueteMesh

/** Identidad y registro de pares autenticados que necesita el transporte BLE. */
interface IdentidadSesionGatt {
    fun miClavePublicaEcdsa(): String?
    fun firmarDatosSesionGatt(datos: ByteArray): String?
    fun verificarFirmaSesionGatt(datos: ByteArray, firma: String, clavePublica: String): Boolean
    fun validarPinSesionGatt(usuarioId: String, clavePublica: String): Boolean
    fun coincidenIdsPublic(id1: String?, id2: String?): Boolean
    suspend fun registrarSesionGattAutenticada(mac: String, usuarioId: String, clavePublica: String): Boolean
    suspend fun verificarPresenciaGatt(paquete: PaqueteMesh, mac: String): Boolean
    fun renovarSesionGatt(mac: String, usuarioId: String)
    fun limpiarSesionGatt(mac: String)
}
