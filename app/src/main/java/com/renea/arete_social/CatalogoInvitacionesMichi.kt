package com.renea.arete_social

import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.feature.ahorcado.integration.mesh.lectorInvitacionAhorcado
import com.renea.arete_social.feature.miausnake.integration.mesh.lectorInvitacionSnake

internal val lectoresInvitacionesMichi = mapOf(
    ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH to lectorInvitacionSnake,
    ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH to lectorInvitacionAhorcado
)
