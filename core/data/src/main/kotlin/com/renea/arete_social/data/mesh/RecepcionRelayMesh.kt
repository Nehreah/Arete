package com.renea.arete_social.data.mesh

import com.renea.arete_social.domain.mesh.PaqueteMesh

/** Resultado del consumidor local que permite al puente decidir si confirma el sobre. */
interface RecepcionRelayMesh {
    suspend fun recibirDesdeRelay(paquete: PaqueteMesh): Boolean
    suspend fun recibirSincronizacionDesdeRelay(paquete: PaqueteMesh): ResultadoComunidadRelay
}
