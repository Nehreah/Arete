package com.renea.arete_social.feature.ahorcado.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SemillaTest {
    private fun secuencia(seed: Int, n: Int): List<Int> = Xorshift32(seed).let { g -> List(n) { g.next() } }

    @Test fun `golden de Xorshift32 con semilla 1`() {
        assertEquals(listOf(270369, 67634689, -1647531835, 307599695), secuencia(1, 4))
    }

    @Test fun `golden de Xorshift32 con semilla 42`() {
        assertEquals(listOf(11355432, -1458948948, 476557059, -646921280), secuencia(42, 4))
    }

    @Test fun `golden de Xorshift32 con semilla negativa`() {
        assertEquals(listOf(253983, -66585089, 1958451267, -238253862), secuencia(-1, 4))
    }

    @Test fun `la semilla cero se sustituye por 0x9E3779B9`() {
        assertEquals(listOf(1359758873, -533834434, 2075758394, 25405621), secuencia(0, 4))
    }

    @Test fun `la misma semilla da la misma secuencia`() {
        assertEquals(secuencia(12345, 50), secuencia(12345, 50))
    }

    @Test fun `golden de indiceDesdeSemilla`() {
        val tamanos = listOf(1, 7, 10, 60)
        val esperado = mapOf(
            0L to listOf(0, 2, 4, 34),
            1L to listOf(0, 3, 9, 49),
            42L to listOf(0, 0, 0, 20),
            12345L to listOf(0, 4, 7, 27),
            -1L to listOf(0, 5, 9, 39)
        )
        for ((semilla, indices) in esperado) {
            assertEquals("semilla $semilla", indices, tamanos.map { indiceDesdeSemilla(semilla, it) })
        }
    }

    @Test fun `el indice siempre cae dentro del rango`() {
        for (n in listOf(1, 2, 7, 60)) {
            for (s in -500L..500L) {
                val i = indiceDesdeSemilla(s, n)
                assertTrue("semilla $s tamano $n indice $i", i in 0 until n)
            }
        }
    }

    @Test fun `solo cuentan los 32 bits bajos de la semilla`() {
        assertEquals(indiceDesdeSemilla(7L, 60), indiceDesdeSemilla(7L + (1L shl 40), 60))
    }

    @Test fun `semillas distintas alcanzan todos los indices`() {
        val vistos = (0L until 600L).map { indiceDesdeSemilla(it, 10) }.toSet()
        assertEquals((0 until 10).toSet(), vistos)
    }

    @Test fun `un tamano no positivo es un error`() {
        assertThrows(IllegalArgumentException::class.java) { indiceDesdeSemilla(1L, 0) }
        assertThrows(IllegalArgumentException::class.java) { indiceDesdeSemilla(1L, -3) }
    }

    @Test fun `empiezaAnfitrion depende de la paridad de la semilla`() {
        assertTrue(empiezaAnfitrion(0L))
        assertTrue(empiezaAnfitrion(42L))
        assertTrue(empiezaAnfitrion(-2L))
        assertFalse(empiezaAnfitrion(1L))
        assertFalse(empiezaAnfitrion(-1L))
    }
}
