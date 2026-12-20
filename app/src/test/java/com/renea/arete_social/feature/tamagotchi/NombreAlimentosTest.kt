package com.renea.arete_social.feature.tamagotchi

import com.renea.arete_social.feature.tamagotchi.model.FoodType
import com.renea.arete_social.feature.tamagotchi.regalos.TipoRegalo
import com.renea.arete_social.feature.tamagotchi.regalos.ResultadoEnvioRegalo
import org.junit.Assert.*
import org.junit.Test

class NombreAlimentosTest {
    @Test fun nombresYBalanceConservados() {
        val normal = FoodType.valueOf("RACION_SOLAR")
        val especial = FoodType.valueOf("CHISPA_SOCIAL")
        assertEquals("Croquetas de datos", normal.title)
        assertEquals("Ración solar", especial.title)
        assertFalse(normal.costsSpark)
        assertTrue(especial.costsSpark)
        assertEquals(listOf(50, 3, 8, 12), listOf(normal.hungerGain, normal.energyGain, normal.happinessGain, normal.xpGain))
        assertEquals(listOf(70, 8, 25, 40), listOf(especial.hungerGain, especial.energyGain, especial.happinessGain, especial.xpGain))
    }
    @Test fun regaloMantieneProtocoloYNombreVisible() {
        val tipo = TipoRegalo.valueOf("CHISPA")
        assertEquals("☀ Ración solar enviada a Ana.", ResultadoEnvioRegalo.Enviado.texto(tipo, "Ana"))
        assertTrue(ResultadoEnvioRegalo.SinChispas.texto(tipo, "Ana").contains("raciones solares"))
    }
}
