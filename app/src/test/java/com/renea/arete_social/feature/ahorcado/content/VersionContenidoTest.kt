package com.renea.arete_social.feature.ahorcado.content

import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.bolsaSintetica
import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.contenidoReal
import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.entrada
import com.renea.arete_social.feature.ahorcado.core.indiceDesdeSemilla
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Random

class VersionContenidoTest {
    @Test fun `golden de versionContenido`() {
        val bolsa = listOf(entrada(id = "p1_001", texto = "gato"), entrada(id = "p1_002", texto = "perro"))
        assertEquals("b54a03c6", versionContenido(bolsa))
    }

    @Test fun `la version no depende del orden de la lista`() {
        val b = bolsaSintetica(40)
        assertEquals(versionContenido(b), versionContenido(b.shuffled(Random(7))))
        assertEquals(versionContenido(b), versionContenido(b.reversed()))
    }

    @Test fun `la version cambia si cambia un texto o un id`() {
        val b = bolsaSintetica(10)
        val otroTexto = b.toMutableList().also { it[3] = it[3].copy(texto = "zzzz") }
        val otroId = b.toMutableList().also { it[3] = it[3].copy(id = "p1_099") }
        assertNotEquals(versionContenido(b), versionContenido(otroTexto))
        assertNotEquals(versionContenido(b), versionContenido(otroId))
    }

    @Test fun `la fuente y la categoria no cambian la version`() {
        val b = bolsaSintetica(5)
        val c = b.map { it.copy(fuente = "otra", categoria = "otra") }
        assertEquals(versionContenido(b), versionContenido(c))
    }

    @Test fun `dos cargas del contenido real dan la misma version por bolsa`() {
        val a = contenidoReal()
        val b = contenidoReal()
        for (bolsa in Bolsa.entries) assertEquals(a.version(bolsa), b.version(bolsa))
    }

    @Test fun `las versiones de bolsas distintas difieren`() {
        val c = contenidoReal()
        assertEquals(Bolsa.entries.size, Bolsa.entries.map { c.version(it) }.toSet().size)
    }

    @Test fun `elegir da la misma entrada aunque la lista llegue barajada`() {
        val b = bolsaSintetica(60)
        for (semilla in listOf(0L, 1L, 42L, 12345L, -1L)) {
            val esperada = elegir(semilla, b)
            assertEquals(esperada, elegir(semilla, b.shuffled(Random(semilla))))
            assertEquals(esperada, elegir(semilla, b.reversed()))
        }
    }

    @Test fun `elegir usa la lista ordenada por id con los valores de referencia de la Fase 1`() {
        val b = bolsaSintetica(60)
        val indices = mapOf(0L to 34, 1L to 49, 42L to 20, 12345L to 27, -1L to 39)
        for ((semilla, i) in indices) {
            assertEquals(i, indiceDesdeSemilla(semilla, 60))
            assertEquals("p1_%03d".format(i + 1), elegir(semilla, b.shuffled(Random(3))).id)
        }
    }

    @Test fun `elegir sobre el contenido real es estable entre dos cargas`() {
        val a = contenidoReal()
        val b = contenidoReal()
        for (bolsa in Bolsa.entries) for (semilla in -20L..20L) {
            assertEquals(elegir(semilla, a.bolsa(bolsa)), elegir(semilla, b.bolsa(bolsa)))
        }
    }

    @Test fun `elegir en una bolsa vacia es un error`() {
        assertThrows(IllegalArgumentException::class.java) { elegir(1L, emptyList()) }
    }

    @Test fun `Contenido ordena por id y encuentra por id`() {
        val c = contenidoReal()
        val p1 = c.bolsa(Bolsa.P1)
        assertEquals(p1.map { it.id }.sorted(), p1.map { it.id })
        assertEquals("p1_001", c.entrada("p1_001")?.id)
        assertEquals(null, c.entrada("no_existe"))
        assertEquals(Bolsa.entries.sumOf { it.meta }, c.todas.size)
    }
}
