package com.renea.arete_social.feature.miausnake.integration.mesh

import com.renea.arete_social.domain.model.FeatureFlags
import com.renea.arete_social.feature.juegos.JuegosMichiIds
import com.renea.arete_social.feature.juegos.mesh.AvisoInvitacionMichi
import com.renea.arete_social.feature.juegos.mesh.ClaveInvitacionMichi
import com.renea.arete_social.feature.juegos.mesh.LectorInvitacionMichi
import com.renea.arete_social.feature.juegos.mesh.ModoInvitacionMichi
import com.renea.arete_social.feature.juegos.mesh.normalizarIdJuego
import com.renea.arete_social.feature.miausnake.match.EnvelopeDecode
import com.renea.arete_social.feature.miausnake.match.LobbyConfig
import com.renea.arete_social.feature.miausnake.match.MatchCodec
import com.renea.arete_social.feature.miausnake.match.MatchType

internal val modoInvitacionSnake = ModoInvitacionMichi(JuegosMichiIds.Snake, "Miau Snake") {
    FeatureFlags.MIAUSNAKE_CERCANIA
}

internal val lectorInvitacionSnake = LectorInvitacionMichi { paquete, remitente, _ ->
    val sobre = (MatchCodec.decode(paquete.contenido) as? EnvelopeDecode.Ok)?.envelope
        ?: return@LectorInvitacionMichi null
    if (sobre.messageId != paquete.id ||
        normalizarIdJuego(sobre.senderPeerId).removePrefix("invitadolocal") != remitente.removePrefix("invitadolocal")
    ) return@LectorInvitacionMichi null
    val clave = ClaveInvitacionMichi(paquete.chatId, remitente, sobre.sessionId)
    if (sobre.type == MatchType.PLAYER_LEFT) return@LectorInvitacionMichi AvisoInvitacionMichi.Retirada(clave)
    if (sobre.type != MatchType.LOBBY_INVITE) return@LectorInvitacionMichi null
    val config = LobbyConfig.parse(sobre.payload) ?: return@LectorInvitacionMichi null
    if (config.liveCompetitive && !config.scheduledTurns) return@LectorInvitacionMichi null
    // Igual que el coordinador, no compara relojes de pared para invitaciones de Snake.
    AvisoInvitacionMichi.Nueva(clave, modoInvitacionSnake, config.hostName)
}
