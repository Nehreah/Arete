package com.renea.arete_social.feature.mensajeria

import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.model.Mensaje

internal class RecepcionDelChat(
    private val cifrador: CifradorE2ee,
    private val usuarioId: String,
    private val destinatarioDirecto: () -> String?,
    private val claveDelDestinatario: () -> String?,
    private val clavePublicaDe: suspend (String) -> String?
) {
    data class ContenidoVisible(val texto: String, val cifrado: Boolean)

    suspend fun mostrar(mensaje: Mensaje): ContenidoVisible {
        val propio = mensaje.remitenteId == usuarioId
        val cifrado = runCatching { cifrador.esCifrado(mensaje.contenido) }.getOrDefault(false)
        val texto = when {
            cifrado -> descifrar(mensaje, propio)
            !propio && destinatarioDirecto() != null && !TextoMensaje.esProtocolo(mensaje.contenido) ->
                "⚠️ [Sin cifrado E2EE] ${mensaje.contenido}"
            else -> mensaje.contenido
        }
        return ContenidoVisible(TextoMensaje.textoBurbuja(texto, propio), cifrado)
    }

    private suspend fun descifrar(mensaje: Mensaje, propio: Boolean): String {
        val clave = if (propio) {
            claveDelDestinatario() ?: clavePublicaDe(destinatarioDirecto().orEmpty())
        } else {
            clavePublicaDe(mensaje.remitenteId)
        } ?: return CIFRADO_NO_ABIERTO

        return runCatching {
            cifrador.descifrar(
                textoCifrado = mensaje.contenido,
                clavePublicaContraparteBase64 = clave,
                miUsuarioId = usuarioId,
                remitenteOriginalId = mensaje.remitenteId,
                destinatarioOriginalId = mensaje.destinatarioId
                    ?: if (propio) destinatarioDirecto().orEmpty() else usuarioId,
                chatId = cifrador.chatIdCifrado(mensaje.contenido) ?: mensaje.chatId
            )
        }.getOrDefault(CIFRADO_NO_ABIERTO)
    }

    private companion object {
        const val CIFRADO_NO_ABIERTO = "[🔒 Mensaje cifrado E2EE]"
    }
}
