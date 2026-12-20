package com.renea.arete_social.gui.theme

import androidx.annotation.DrawableRes
import com.renea.arete_social.R

/**
 * Resolver centralizado de assets de imagen ambiental por pantalla según el [CicloDia] activo.
 * Sigue la regla de oro: las imágenes responden a la hora (Día/Noche), no al tema de la UI (Claro/Oscuro).
 */
object AmbienteAssets {
    @DrawableRes
    fun plazoletaComunidad(ciclo: CicloDia): Int = when (ciclo) {
        CicloDia.DIA -> R.drawable.ui_campus_day
        CicloDia.NOCHE -> R.drawable.ui_campus_night
    }

    @DrawableRes
    fun bannerPerfil(ciclo: CicloDia): Int = when (ciclo) {
        CicloDia.DIA -> R.drawable.ui_rooftop_day
        CicloDia.NOCHE -> R.drawable.ui_rooftop_night
}
}
