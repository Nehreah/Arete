package com.renea.arete_social.domain.model

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("com.renea.arete_social.feature.comunidades.FirmaArchivoComunidad")
data class FirmaArchivoComunidad(
    val autorIk: String,
    val sha256: String,
    val revision: Long,
    val firma: String = ""
)

@Serializable
@SerialName("com.renea.arete_social.feature.comunidades.ArchivoComunidad")
data class ArchivoComunidad(
    val id: String = "",
    val comunidadId: String = "",
    val nombre: String = "",
    val url: String = "",
    val tamanoBytes: Long = 0L,
    val tipoMime: String = "",
    val autorNombre: String = "",
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault
    val timestamp: Long = System.currentTimeMillis(),
    val descriptor: FirmaArchivoComunidad? = null
) {
    fun nombreReplicaLan(): String? =
        descriptor?.sha256?.takeIf(HASH_REPLICA::matches)?.let { "$id.$it.replica.dat" }

    fun esNombreLocal(nombre: String): Boolean {
        val base = nombre.removeSuffix(SUFIJO_CIFRADO_LOCAL)
        return base == "$id.dat" || base == nombreReplicaLan()
    }

    companion object {
        const val MAX_BYTES = 54_000_000
        const val SUFIJO_CIFRADO_LOCAL = ".cif"
        private val HASH_REPLICA = Regex("[0-9a-f]{64}")
    }
}
