package com.renea.arete_social.gui.tamagotchi.theme

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.renea.arete_social.R
import com.renea.arete_social.feature.tamagotchi.model.PetStage
import com.renea.arete_social.gui.tamagotchi.HabitatFacing
import com.renea.arete_social.gui.theme.PixelArtImage

/** Retrato sin suavizado para escenas, juegos y tarjetas que muestran a Michi. */
@Composable
internal fun RetratoMichiEnReposo(
    etapa: PetStage,
    modifier: Modifier = Modifier,
    rumbo: HabitatFacing = HabitatFacing.SOUTH
) {
    PixelArtImage(spriteMichiEnReposo(etapa, rumbo), modifier, ContentScale.Fit)
}

/** Ilustración base de Michi en reposo, sin efectos de estado, iluminación ni pelaje. */
@DrawableRes
internal fun spriteMichiEnReposo(etapa: PetStage, rumbo: HabitatFacing): Int = when (etapa) {
    PetStage.HUEVO -> R.drawable.michi_huevo_idle_03
    PetStage.BEBE -> when (rumbo) {
        HabitatFacing.NORTH -> R.drawable.michi_bebe_idle_north
        HabitatFacing.SOUTH -> R.drawable.michi_bebe_idle_south
        HabitatFacing.EAST -> R.drawable.michi_bebe_idle_east
        HabitatFacing.WEST -> R.drawable.michi_bebe_idle_west
    }
    PetStage.NINO -> when (rumbo) {
        HabitatFacing.NORTH -> R.drawable.michi_nino_idle_north
        HabitatFacing.SOUTH -> R.drawable.michi_nino_idle_south
        HabitatFacing.EAST -> R.drawable.michi_nino_idle_east
        HabitatFacing.WEST -> R.drawable.michi_nino_idle_west
    }
    PetStage.ADULTO -> when (rumbo) {
        HabitatFacing.NORTH -> R.drawable.michi_adult_idle_north
        HabitatFacing.SOUTH -> R.drawable.michi_adult_idle_south
        HabitatFacing.EAST -> R.drawable.michi_adult_idle_east
        HabitatFacing.WEST -> R.drawable.michi_adult_idle_west
    }
    PetStage.ANCIANO -> when (rumbo) {
        HabitatFacing.NORTH -> R.drawable.michi_anciano_idle_north
        HabitatFacing.SOUTH -> R.drawable.michi_anciano_idle_south
        HabitatFacing.EAST -> R.drawable.michi_anciano_idle_east
        HabitatFacing.WEST -> R.drawable.michi_anciano_idle_west
    }
}
