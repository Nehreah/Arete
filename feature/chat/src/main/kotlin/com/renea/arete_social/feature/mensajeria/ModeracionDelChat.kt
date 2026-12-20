package com.renea.arete_social.feature.mensajeria

import com.renea.arete_social.domain.model.MotivoReporte
import com.renea.arete_social.domain.model.TipoReporte
import com.renea.arete_social.domain.repository.RepositorioModeracion

internal class ModeracionDelChat(
    private val repositorio: RepositorioModeracion,
    private val chatId: String
) {
    suspend fun bloquear(interlocutor: String): Boolean {
        runCatching { repositorio.bloquearUsuario(interlocutor) }
        return runCatching { repositorio.estaBloqueado(interlocutor) }.getOrDefault(false)
    }

    suspend fun reportar(interlocutor: String, motivo: MotivoReporte, descripcion: String): Result<Unit> =
        runCatching {
            repositorio.enviarReporte(
                tipo = TipoReporte.MENSAJE,
                motivo = motivo,
                reportadoId = interlocutor,
                referenciaId = chatId,
                descripcion = descripcion
            ).getOrThrow()
        }
}
