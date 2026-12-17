package com.renea.arete_social.domain.model

sealed interface ProgresoArchivoLan {
    data object BuscandoOrigen : ProgresoArchivoLan
    data object SinOrigen : ProgresoArchivoLan
    data object SinDescriptor : ProgresoArchivoLan
    data class Descargando(val bytes: Long, val total: Long) : ProgresoArchivoLan
    data object EsperandoConexion : ProgresoArchivoLan
    data object Fallo : ProgresoArchivoLan
    data object Completo : ProgresoArchivoLan
}
