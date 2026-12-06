package com.renea.arete_social.feature.ahorcado.content

import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.entrada
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidadorContenidoTest {
    private fun problemas(vararg e: Entrada) = ValidadorContenido.problemas(e.toList())

    @Test fun `una entrada correcta no da problemas`() {
        assertEquals(emptyList<String>(), problemas(entrada()))
    }

    @Test fun `ids duplicados se rechazan`() {
        val p = problemas(entrada(id = "p1_001", texto = "gato"), entrada(id = "p1_001", texto = "perro"))
        assertTrue(p.any { "id duplicado" in it })
    }

    @Test fun `textos duplicados se rechazan aunque cambien tildes mayusculas o signos`() {
        val a = entrada(id = "f1_001", texto = "Más vale tarde.", bolsa = Bolsa.F1)
        val b = entrada(id = "f1_002", texto = "mas VALE, tarde", bolsa = Bolsa.F1)
        assertTrue(problemas(a, b).any { "texto duplicado" in it })
    }

    @Test fun `la Ñ y la N no se confunden al buscar duplicados`() {
        val a = entrada(id = "p1_001", texto = "pino")
        val b = entrada(id = "p1_002", texto = "piño")
        assertEquals(emptyList<String>(), problemas(a, b))
    }

    @Test fun `los digitos se rechazan`() {
        assertTrue(problemas(entrada(id = "f1_001", texto = "Tengo 2 gatos", bolsa = Bolsa.F1)).any { "no permitidos" in it })
    }

    @Test fun `un caracter extraño se rechaza`() {
        assertTrue(problemas(entrada(id = "f1_001", texto = "Hola @ mundo", bolsa = Bolsa.F1)).any { "no permitidos" in it })
    }

    @Test fun `una letra que el teclado no puede jugar se rechaza`() {
        // La «ø» no se convierte en A-Z ni en Ñ: la partida sería imposible de ganar.
        assertTrue(problemas(entrada(id = "f1_001", texto = "Søl y luna", bolsa = Bolsa.F1)).any { "no puede jugar" in it })
    }

    @Test fun `una Ñ descompuesta en N mas tilde combinante se rechaza`() {
        assertTrue(problemas(entrada(id = "p1_001", texto = "ni\u006E\u0303o")).isNotEmpty())
    }

    @Test fun `el largo se controla por bolsa`() {
        assertTrue(problemas(entrada(texto = "uva")).any { "largo" in it })
        assertTrue(problemas(entrada(texto = "gatitosx")).any { "largo" in it })
        assertTrue(problemas(entrada(id = "p2_001", texto = "gato", bolsa = Bolsa.P2)).any { "largo" in it })
        assertTrue(problemas(entrada(id = "f1_001", texto = "a".repeat(41), bolsa = Bolsa.F1)).any { "largo" in it })
        assertTrue(problemas(entrada(id = "f2_001", texto = "a".repeat(56), bolsa = Bolsa.F2)).any { "largo" in it })
        assertTrue(problemas(entrada(id = "f3_001", texto = "a".repeat(76), bolsa = Bolsa.F3)).any { "largo" in it })
        assertEquals(emptyList<String>(), problemas(entrada(id = "f3_001", texto = "a ".repeat(37) + "b", bolsa = Bolsa.F3)))
    }

    @Test fun `una palabra suelta no lleva espacios ni signos`() {
        assertTrue(problemas(entrada(id = "p2_001", texto = "buen dia", bolsa = Bolsa.P2)).any { "solo lleva letras" in it })
        assertTrue(problemas(entrada(texto = "gato.")).any { "solo lleva letras" in it })
    }

    @Test fun `espacios sobrantes se rechazan`() {
        assertTrue(problemas(entrada(id = "f1_001", texto = " Hola", bolsa = Bolsa.F1)).any { "inicio o al final" in it })
        assertTrue(problemas(entrada(id = "f1_001", texto = "Hola  mundo", bolsa = Bolsa.F1)).any { "dobles" in it })
    }

    @Test fun `texto vacio o sin letras se rechaza`() {
        assertTrue(problemas(entrada(id = "f1_001", texto = "", bolsa = Bolsa.F1)).any { "vacío" in it })
        assertTrue(problemas(entrada(id = "f1_001", texto = "...", bolsa = Bolsa.F1)).any { "sin letras" in it })
    }

    @Test fun `falta de fuente o categoria se rechaza`() {
        assertTrue(problemas(entrada(fuente = " ")).any { "fuente" in it })
        assertTrue(problemas(entrada(categoria = "")).any { "categoría" in it })
    }

    @Test fun `el id debe tener formato y prefijo de su bolsa`() {
        assertTrue(problemas(entrada(id = "gato")).any { "formato" in it })
        assertTrue(problemas(entrada(id = "p2_001")).any { "no corresponde" in it })
    }

    @Test fun `validar lanza ContenidoInvalido con todos los problemas`() {
        val ex = assertThrows(ContenidoInvalido::class.java) {
            ValidadorContenido.validar(listOf(entrada(fuente = ""), entrada(id = "p1_002", texto = "x1")))
        }
        assertTrue(ex.problemas.size >= 2)
    }

    @Test fun `la cantidad minima se controla por bolsa`() {
        val p = ValidadorContenido.problemasDeCantidad(listOf(entrada())) { 2 }
        assertEquals(Bolsa.entries.size, p.size)
        assertEquals(emptyList<String>(), ValidadorContenido.problemasDeCantidad(listOf(entrada())) { 0 })
    }
}
