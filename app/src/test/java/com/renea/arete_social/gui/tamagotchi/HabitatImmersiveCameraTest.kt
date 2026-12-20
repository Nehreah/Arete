package com.renea.arete_social.gui.tamagotchi

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class HabitatImmersiveCameraTest {
    @Test fun uniformScaleKeepsWorldInsideViewport() {
        for ((vw,vh) in listOf(800f to 360f, 1920f to 1080f, 1024f to 768f, 2500f to 700f)) {
            for ((x,y) in listOf(.5f to .5f, 10.5f to 6.5f, 19.5f to 11.5f, 7.23f to 5.63f)) {
                val c = HabitatCamera.immersive(x,y,20,12,vw,vh)
                assertTrue(c.x >= 0 && c.y >= 0 && c.x+c.width <= 20.001f && c.y+c.height <= 12.001f)
                assertTrue(abs(vw/c.width-vh/c.height)<.001f)
                assertTrue(x in c.x..(c.x+c.width) && y in c.y..(c.y+c.height))
                assertTrue(c.width <= 14.001f && c.height <= 8.001f)
            }
        }
    }
}
