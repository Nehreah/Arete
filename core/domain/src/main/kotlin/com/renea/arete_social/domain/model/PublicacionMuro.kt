package com.renea.arete_social.domain.model

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("com.renea.arete_social.feature.comunidades.PublicacionMuro")
data class PublicacionMuro(
    val id: String = "",
    val autorId: String = "",
    val autor: String = "",
    val tiempo: String = "",
    val texto: String = "",
    val imagenUri: String? = null,
    val likes: Int = 0,
    val likedPorMi: Boolean = false,
    val comentarios: Int = 0,
    val esEvento: Boolean = false,
    val categoria: String = "Todos",
    /** La publicación propia se guardó aquí y aún no tiene un recibo de réplica. */
    val pendiente: Boolean = false,
    val firmaAutor: String? = null,
    val miniaturaFirmada: String? = null,
    // Mantener la representación canónica de las publicaciones firmadas antes de separar la Gaceta.
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val oficial: Boolean = false,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val replicada: Boolean = false
) {
    fun fechaCreacionMillis(): Long? = try {
        java.time.Instant.parse(tiempo).toEpochMilli()
    } catch (_: java.time.DateTimeException) {
        null
    } catch (_: ArithmeticException) {
        null
    }
}
