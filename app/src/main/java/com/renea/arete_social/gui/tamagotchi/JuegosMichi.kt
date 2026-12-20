package com.renea.arete_social.gui.tamagotchi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import com.renea.arete_social.feature.juegos.JuegoMichiId
import com.renea.arete_social.feature.juegos.JuegosMichiIds
import com.renea.arete_social.feature.juegos.mesh.InvitacionMichiVigente
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoPlayBridgeLocal
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoSesionViewModel
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoSesionViewModelFactory
import com.renea.arete_social.feature.ahorcado.integration.CierreAhorcado
import com.renea.arete_social.feature.ahorcado.integration.texto
import com.renea.arete_social.feature.ahorcado.ui.AhorcadoEnMichi
import com.renea.arete_social.feature.miausnake.integration.CierreSnake
import com.renea.arete_social.feature.miausnake.integration.MiauSnakeSesionViewModel
import com.renea.arete_social.feature.miausnake.integration.MiauSnakeSesionViewModelFactory
import com.renea.arete_social.feature.miausnake.integration.MichiPlayBridgeLocal
import com.renea.arete_social.feature.miausnake.integration.texto
import com.renea.arete_social.feature.miausnake.ui.host.MiauSnakeEnMichi
import com.renea.arete_social.feature.tamagotchi.data.PetRepository

internal data class EntradaJuegoMichi(
    val nombreMascota: String,
    val desdeTunel: Boolean,
    val interrumpirPorLlamada: Boolean,
    val invitacion: InvitacionMichiVigente? = null
)

internal data class CelebracionJuegoMichi(val texto: String, val accion: PetActionType)

internal typealias PantallaJuegoMichi =
    @Composable (EntradaJuegoMichi, (CelebracionJuegoMichi?) -> Unit) -> Unit

@Composable
internal fun MostrarJuegoMichi(
    juego: JuegoMichiId,
    catalogo: Map<JuegoMichiId, PantallaJuegoMichi>,
    entrada: EntradaJuegoMichi,
    onCerrar: (CelebracionJuegoMichi?) -> Unit
) {
    val pantalla = catalogo.getValue(juego)
    key(juego) { pantalla(entrada, onCerrar) }
}

@Composable
internal fun recordarJuegosMichi(
    repository: PetRepository,
    ownerId: String
): Map<JuegoMichiId, PantallaJuegoMichi> {
    val snakeFactory = remember(repository, ownerId) {
        MiauSnakeSesionViewModelFactory(MichiPlayBridgeLocal(repository, ownerId))
    }
    val snakeVm: MiauSnakeSesionViewModel = viewModel(key = "snake_$ownerId", factory = snakeFactory)
    val ahorcadoFactory = remember(repository, ownerId) {
        AhorcadoSesionViewModelFactory(AhorcadoPlayBridgeLocal(repository, ownerId))
    }
    val ahorcadoVm: AhorcadoSesionViewModel = viewModel(key = "ahorcado_$ownerId", factory = ahorcadoFactory)

    return remember(snakeVm, ahorcadoVm) {
        val snake: PantallaJuegoMichi = { entrada, cerrar ->
            MiauSnakeEnMichi(
                coordinator = snakeVm.coordinator,
                nombreMascota = entrada.nombreMascota,
                iniciarDirecto = entrada.desdeTunel,
                interrumpirPorLlamada = entrada.interrumpirPorLlamada,
                invitacionInicial = entrada.invitacion?.paquete,
                onCerrar = { cierre ->
                    val celebracion = (cierre as? CierreSnake.Recompensado)?.let {
                        CelebracionJuegoMichi(it.texto(entrada.nombreMascota), PetActionType.FEED)
                    }
                    cerrar(celebracion)
                }
            )
        }
        val ahorcado: PantallaJuegoMichi = { entrada, cerrar ->
            AhorcadoEnMichi(
                coordinator = ahorcadoVm.coordinator,
                nombreMascota = entrada.nombreMascota,
                interrumpirPorLlamada = entrada.interrumpirPorLlamada,
                invitacionInicial = entrada.invitacion,
                onCerrar = { cierre ->
                    val celebracion = (cierre as? CierreAhorcado.Recompensado)?.let {
                        CelebracionJuegoMichi(it.texto(entrada.nombreMascota), PetActionType.CLEAN)
                    }
                    cerrar(celebracion)
                }
            )
        }
        mapOf(JuegosMichiIds.Snake to snake, JuegosMichiIds.Ahorcado to ahorcado)
    }
}
