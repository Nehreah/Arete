package com.renea.arete_social.feature.ahorcado.integration.mesh

import com.renea.arete_social.domain.model.FeatureFlags
import com.renea.arete_social.feature.ahorcado.match.AhCodec
import com.renea.arete_social.feature.ahorcado.match.AhDecode
import com.renea.arete_social.feature.ahorcado.match.AhType
import com.renea.arete_social.feature.ahorcado.match.CoopConfig
import com.renea.arete_social.feature.ahorcado.match.DueloConfig
import com.renea.arete_social.feature.ahorcado.match.DueloTimings
import com.renea.arete_social.feature.juegos.JuegosMichiIds
import com.renea.arete_social.feature.juegos.mesh.AvisoInvitacionMichi
import com.renea.arete_social.feature.juegos.mesh.ClaveInvitacionMichi
import com.renea.arete_social.feature.juegos.mesh.LectorInvitacionMichi
import com.renea.arete_social.feature.juegos.mesh.ModoInvitacionMichi

internal val modoInvitacionDuelo = ModoInvitacionMichi(JuegosMichiIds.Ahorcado, "Ahorcado") {
    FeatureFlags.AHORCADO_DUELO
}
internal val modoInvitacionCoop = ModoInvitacionMichi(JuegosMichiIds.Ahorcado, "Ahorcado cooperativo") {
    FeatureFlags.AHORCADO_COOP
}

internal val lectorInvitacionAhorcado = LectorInvitacionMichi { paquete, remitente, ahora ->
    val sobre = (AhCodec.decode(paquete.contenido) as? AhDecode.Ok)?.envelope
        ?: return@LectorInvitacionMichi null
    if (sobre.messageId != paquete.id || sobre.senderPeerId != paquete.remitenteId) return@LectorInvitacionMichi null
    val clave = ClaveInvitacionMichi(paquete.chatId, remitente, sobre.sessionId)
    if (sobre.type == AhType.LEFT) return@LectorInvitacionMichi AvisoInvitacionMichi.Retirada(clave)
    val margen = DueloTimings.INVITE_MAX_AGE_MS
    if (sobre.type != AhType.INV || sobre.sentAt !in (ahora - margen)..(ahora + margen)) return@LectorInvitacionMichi null
    val coop = CoopConfig.parse(sobre.payload)
    val modo = if (coop == null) modoInvitacionDuelo else modoInvitacionCoop
    val nombre = coop?.hostName ?: DueloConfig.parse(sobre.payload)?.hostName ?: return@LectorInvitacionMichi null
    AvisoInvitacionMichi.Nueva(clave, modo, nombre)
}
