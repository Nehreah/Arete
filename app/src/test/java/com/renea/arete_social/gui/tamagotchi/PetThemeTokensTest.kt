package com.renea.arete_social.gui.tamagotchi

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.renea.arete_social.gui.tamagotchi.theme.FormaTarjetaMichi
import org.junit.Assert.assertEquals
import org.junit.Test

class PetThemeTokensTest {
    @Test
    fun `los colores de las acciones conservan sus valores originales`() {
        val coloresAnteriores = mapOf(
            PetActionType.FEED to 0xFF16A34A,
            PetActionType.PLAY to 0xFF0EA5E9,
            PetActionType.CLEAN to 0xFF0284C7,
            PetActionType.SLEEP to 0xFF6366F1,
            PetActionType.HEAL to 0xFFE5484D,
            PetActionType.TRAIN to 0xFFEAB308,
            PetActionType.REBOOT to 0xFFEC4899
        )
        for ((accion, esperado) in coloresAnteriores) {
            assertEquals(accion.name, esperado.toInt(), accion.color.toArgb())
        }
    }

    @Test
    fun `las tarjetas de cuidado mantienen esquinas de 16 dp`() {
        assertEquals(RoundedCornerShape(16.dp), FormaTarjetaMichi)
    }
}
