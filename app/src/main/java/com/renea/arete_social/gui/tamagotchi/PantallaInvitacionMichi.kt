package com.renea.arete_social.gui.tamagotchi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.renea.arete_social.feature.juegos.mesh.InvitacionMichiVigente
import com.renea.arete_social.feature.tamagotchi.data.PetRepository
import com.renea.arete_social.gui.theme.RadarBody
import com.renea.arete_social.gui.theme.RadarButton
import com.renea.arete_social.gui.theme.RadarScreenColumn
import kotlinx.coroutines.flow.first

@Composable
internal fun PantallaInvitacionMichi(
    id: String,
    cuenta: String,
    repository: PetRepository,
    consultar: suspend () -> InvitacionMichiVigente?,
    interrumpirPorLlamada: Boolean,
    onCerrar: () -> Unit
) {
    var vencida by remember(id, cuenta) { mutableStateOf(false) }
    var montada by remember(id, cuenta) { mutableStateOf<InvitacionMichiVigente?>(null) }
    if (vencida) {
        RadarScreenColumn {
            RadarBody("Esta invitación ya no está disponible. Pídele a tu amistad que vuelva a invitarte.")
            RadarButton(texto = "Volver", onClick = onCerrar)
        }
        return
    }

    val nombre by produceState<String?>(null, repository, cuenta) {
        value = repository.observePet(cuenta).first()?.name ?: "Michi"
    }
    MichiWindowMode(MichiOrientationMode.GAME_PORTRAIT)
    val orientacionLista = MichiOrientationReady(MichiOrientationMode.GAME_PORTRAIT)
    LaunchedEffect(id, cuenta, orientacionLista, nombre, interrumpirPorLlamada) {
        if (montada == null && orientacionLista && nombre != null && !interrumpirPorLlamada) {
            montada = consultar()
            vencida = montada == null
        }
    }
    val invitacion = montada
    val nombreMascota = nombre
    if (invitacion == null || nombreMascota == null) {
        MichiRotationCover()
        return
    }

    MostrarJuegoMichi(
        juego = invitacion.modo.juego,
        catalogo = recordarJuegosMichi(repository, cuenta),
        entrada = EntradaJuegoMichi(nombreMascota, false, interrumpirPorLlamada, invitacion),
        onCerrar = { onCerrar() }
    )
}
