package com.renea.arete_social.domain.repository

import com.renea.arete_social.domain.model.EncuentroRemoto
import com.renea.arete_social.domain.model.EstadoEncuentro
import com.renea.arete_social.domain.model.Ubicacion

/**
 * Registro de encuentros entre amistades. El ID se comparte con el otro dispositivo
 * por mesh y se conserva durante todo el encuentro.
 */
interface RepositorioEncuentros {
    /** Registra la solicitud con el mismo ID que se envía por mesh. */
    suspend fun solicitar(amigoId: String, encuentroId: String)

    /** Responde una invitación recibida. Devuelve el estado resultante (ACTIVO, RECHAZADO o EXPIRADO). */
    suspend fun responder(encuentroId: String, acepta: Boolean): EstadoEncuentro

    /** Termina un encuentro activo o cancela una solicitud sin respuesta. Es idempotente. */
    suspend fun terminar(encuentroId: String)

    /** Publica mi posición dentro de un encuentro ACTIVO. Lanza si ya no está activo. */
    suspend fun publicarUbicacion(encuentroId: String, ubicacion: Ubicacion)

    /** Mis encuentros PENDIENTE o ACTIVO (como solicitante o como invitado/a), incluidos los ya vencidos. */
    suspend fun obtenerAbiertos(): List<EncuentroRemoto>

    suspend fun obtener(encuentroId: String): EncuentroRemoto?

    /** Última posición que [usuarioId] publicó en el encuentro; null si no ha publicado o el encuentro no está activo. */
    suspend fun ubicacionDe(encuentroId: String, usuarioId: String): Ubicacion?
}
