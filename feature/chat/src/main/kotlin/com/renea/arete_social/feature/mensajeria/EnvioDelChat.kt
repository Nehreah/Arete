package com.renea.arete_social.feature.mensajeria

import com.renea.arete_social.domain.crypto.CifradoE2eeException
import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.model.Mensaje
import com.renea.arete_social.domain.repository.RepositorioMensajes

internal class EnvioDelChat(
    private val mensajes: RepositorioMensajes,
    private val cifrador: CifradorE2ee,
    private val chatId: String,
    private val usuarioId: String
) {
    sealed interface Preparacion {
        data class Lista(val contenido: String) : Preparacion
        data object SinClave : Preparacion
        data object FalloCifrado : Preparacion
    }

    fun preparar(texto: String, destinatarioId: String?, clavePublica: String?): Preparacion {
        if (clavePublica == null) {
            return if (destinatarioId == null) Preparacion.Lista(texto) else Preparacion.SinClave
        }
        return try {
            Preparacion.Lista(
                cifrador.cifrar(
                    textoPlano = texto,
                    clavePublicaDestinatarioBase64 = clavePublica,
                    miUsuarioId = usuarioId,
                    destinatarioId = destinatarioId.orEmpty(),
                    chatId = chatId
                )
            )
        } catch (_: CifradoE2eeException) {
            Preparacion.FalloCifrado
        }
    }

    suspend fun guardar(
        preparada: Preparacion.Lista,
        idMensaje: String? = null,
        timestamp: Long? = null
    ): Result<Mensaje> = runCatching {
        mensajes.enviarMensaje(chatId, usuarioId, preparada.contenido, idMensaje, timestamp)
    }
}
