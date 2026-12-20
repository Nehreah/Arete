package com.renea.arete_social.feature.ahorcado.content

import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.json
import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.jsonEntrada
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CargadorContenidoTest {
    private fun rechaza(texto: String): ContenidoInvalido =
        assertThrows(ContenidoInvalido::class.java) { CargadorContenido.parsear(texto) }

    @Test fun `parsea una entrada valida`() {
        val l = CargadorContenido.parsear(json(jsonEntrada("p1_001", "gato", "P1", "Léxico", "Animal")))
        assertEquals(listOf(Entrada("p1_001", "gato", Bolsa.P1, "Léxico", "Animal")), l)
    }

    @Test fun `un JSON ilegible se rechaza`() {
        assertTrue(rechaza("esto no es json").problemas.single().contains("ilegible"))
        assertTrue(rechaza("[1,2]").problemas.single().contains("ilegible"))
    }

    @Test fun `un formato distinto se rechaza`() {
        assertTrue(rechaza(json(formato = 2)).problemas.single().contains("formato"))
        assertTrue(rechaza("""{"entradas": []}""").problemas.single().contains("formato"))
    }

    @Test fun `sin lista de entradas se rechaza`() {
        assertTrue(rechaza("""{"formato": 1}""").problemas.single().contains("entradas"))
    }

    @Test fun `una bolsa desconocida se rechaza`() {
        assertTrue(rechaza(json(jsonEntrada("x_001", "gato", "P9"))).problemas.single().contains("bolsa"))
    }

    @Test fun `un campo que falta se rechaza`() {
        val sinFuente = """{"id":"p1_001","texto":"gato","bolsa":"P1","categoria":"c"}"""
        assertTrue(rechaza(json(sinFuente)).problemas.single().contains("faltan campos"))
    }

    @Test fun `un campo que no es texto se rechaza`() {
        val numero = """{"id":"p1_001","texto":5,"bolsa":"P1","fuente":"f","categoria":"c"}"""
        assertTrue(rechaza(json(numero)).problemas.single().contains("faltan campos"))
    }

    @Test fun `una entrada que no es objeto se rechaza`() {
        assertTrue(rechaza(json("5")).problemas.single().contains("no es un objeto"))
    }

    @Test fun `cargar rechaza una bolsa por debajo del minimo`() {
        val ex = assertThrows(ContenidoInvalido::class.java) {
            CargadorContenido.cargar(
                json(jsonEntrada("p1_001", "gato", "P1")),
                json(jsonEntrada("f1_001", "Hola mundo", "F1"))
            )
        }
        assertTrue(ex.problemas.any { "se necesitan al menos" in it })
    }

    @Test fun `cargar rechaza ids repetidos entre palabras y frases`() {
        val ex = assertThrows(ContenidoInvalido::class.java) {
            CargadorContenido.cargar(
                json(jsonEntrada("p1_001", "gato", "P1")),
                json(jsonEntrada("p1_001", "Hola mundo", "F1"))
            )
        }
        assertTrue(ex.problemas.any { "id duplicado" in it })
    }

    @Test fun `un contenido con una entrada invalida nunca llega a cargarse`() {
        val ex = assertThrows(ContenidoInvalido::class.java) {
            CargadorContenido.cargar(
                json(jsonEntrada("p1_001", "gato", "P1", fuente = "")),
                json()
            )
        }
        assertTrue(ex.problemas.any { "falta la fuente" in it })
    }
}
