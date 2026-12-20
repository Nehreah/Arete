package com.renea.arete_social.domain.mesh

interface CanalMichiPrivado {
    fun michiPeerReady(local: String, remote: String): Boolean

    /** El consumidor debe comprobar autorización y consentimiento mientras la sesión esté abierta. */
    fun abrirMichiPrivado(
        local: String, remote: String, permitted: () -> Boolean, recibir: suspend (String) -> Unit
    ): ConexionMichiPrivada?
}

interface ConexionMichiPrivada : AutoCloseable {
    val localKey: String
    val remoteKey: String
    fun live(): Boolean
    suspend fun transmit(clear: String): Boolean
    fun sign(data: String): String?
}
