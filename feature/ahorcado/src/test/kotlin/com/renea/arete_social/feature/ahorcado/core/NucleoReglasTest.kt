package com.renea.arete_social.feature.ahorcado.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NucleoReglasTest {
    private val r6 = Reglas(maxErrores = 6, tiempoTotalMs = 120_000)

    private fun jugar(e: Estado, r: Reglas, vararg js: Jugada): Estado = js.fold(e) { acc, j -> aplicar(acc, r, j) }

    private fun letras(e: Estado, r: Reglas, texto: String): Estado =
        texto.fold(e) { acc, c -> aplicar(acc, r, Jugada.Letra(c)) }

    @Test fun `el objetivo del estado nuevo queda normalizado`() {
        assertEquals("CAMION ÑU", Estado.nuevo("Camión ñu").objetivo)
    }

    @Test fun `una letra acertada gasta turno y no suma error`() {
        val e = aplicar(Estado.nuevo("gato"), r6, Jugada.Letra('g'))
        assertEquals(setOf('G'), e.acertadas)
        assertEquals(1, e.turnos)
        assertEquals(0, e.errores)
        assertNull(e.fin)
    }

    @Test fun `una letra fallada gasta turno y suma error`() {
        val e = aplicar(Estado.nuevo("gato"), r6, Jugada.Letra('z'))
        assertEquals(setOf('Z'), e.falladas)
        assertEquals(1, e.turnos)
        assertEquals(1, e.errores)
    }

    @Test fun `mayusculas minusculas y tildes son la misma letra`() {
        var e = Estado.nuevo("camión")
        e = aplicar(e, r6, Jugada.Letra('o'))
        e = aplicar(e, r6, Jugada.Letra('Í'))
        assertEquals(setOf('O', 'I'), e.acertadas)
        assertEquals(0, e.errores)
    }

    @Test fun `una letra repetida no es valida y no cambia el estado`() {
        val e = aplicar(Estado.nuevo("gato"), r6, Jugada.Letra('g'))
        assertFalse(valida(e, Jugada.Letra('G')))
        assertEquals(e, aplicar(e, r6, Jugada.Letra('g')))
        val f = aplicar(e, r6, Jugada.Letra('z'))
        assertFalse(valida(f, Jugada.Letra('Z')))
        assertEquals(f, aplicar(f, r6, Jugada.Letra('z')))
    }

    @Test fun `digitos espacios y signos no son letras jugables`() {
        val e = Estado.nuevo("gato")
        assertFalse(valida(e, Jugada.Letra('1')))
        assertFalse(valida(e, Jugada.Letra(' ')))
        assertFalse(valida(e, Jugada.Letra('?')))
        assertEquals(e, aplicar(e, r6, Jugada.Letra('?')))
    }

    @Test fun `la Ñ es una letra distinta de la N`() {
        val acierta = aplicar(Estado.nuevo("niño"), r6, Jugada.Letra('ñ'))
        assertEquals(setOf('Ñ'), acierta.acertadas)
        assertEquals(0, acierta.errores)
        val falla = aplicar(Estado.nuevo("nino"), r6, Jugada.Letra('ñ'))
        assertEquals(setOf('Ñ'), falla.falladas)
        assertEquals(1, falla.errores)
    }

    @Test fun `resolver letra a letra termina en RESUELTO`() {
        val e = letras(Estado.nuevo("sol"), r6, "sol")
        assertEquals(Fin.RESUELTO, e.fin)
        assertEquals(3, e.turnos)
        assertEquals(0, e.errores)
    }

    @Test fun `en una frase solo se exigen las letras`() {
        val e = letras(Estado.nuevo("¡Hola, mundo!"), r6, "holamund")
        assertEquals(Fin.RESUELTO, e.fin)
        assertEquals(8, e.turnos)
    }

    @Test fun `agotar los errores termina en SIN_INTENTOS`() {
        val r3 = Reglas(maxErrores = 3)
        val e = letras(Estado.nuevo("gato"), r3, "zxq")
        assertEquals(Fin.SIN_INTENTOS, e.fin)
        assertEquals(3, e.errores)
    }

    @Test fun `tras el final ninguna jugada es valida ni cambia el estado`() {
        val r3 = Reglas(maxErrores = 3)
        val e = letras(Estado.nuevo("gato"), r3, "zxq")
        assertFalse(valida(e, Jugada.Letra('g')))
        assertFalse(valida(e, Jugada.Completa("gato")))
        assertFalse(valida(e, Jugada.TiempoAgotado))
        assertEquals(e, aplicar(e, r3, Jugada.Letra('g')))
    }

    @Test fun `resolver tiene prioridad sobre agotar los errores`() {
        val casiResuelto = Estado(objetivo = "SOL", acertadas = setOf('S', 'O'), errores = 3)
        val e = aplicar(casiResuelto, Reglas(maxErrores = 3), Jugada.Letra('l'))
        assertEquals(Fin.RESUELTO, e.fin)
    }

    @Test fun `palabra completa correcta resuelve en un turno`() {
        val e = aplicar(Estado.nuevo("camión"), r6, Jugada.Completa("CAMION"))
        assertEquals(Fin.RESUELTO, e.fin)
        assertEquals(1, e.turnos)
        assertEquals(0, e.errores)
    }

    @Test fun `palabra completa ignora tildes mayusculas espacios y signos`() {
        val e = aplicar(Estado.nuevo("camión"), r6, Jugada.Completa("  ¡Cam-ión! "))
        assertEquals(Fin.RESUELTO, e.fin)
    }

    @Test fun `palabra completa de una frase compara solo letras`() {
        val objetivo = "A buen entendedor, pocas palabras."
        assertEquals(Fin.RESUELTO, aplicar(Estado.nuevo(objetivo), r6, Jugada.Completa("abuenentendedorpocaspalabras")).fin)
        assertEquals(Fin.RESUELTO, aplicar(Estado.nuevo(objetivo), r6, Jugada.Completa("A buen entendedor pocas palabras")).fin)
    }

    @Test fun `palabra completa fallida suma un error y un turno`() {
        val e = aplicar(Estado.nuevo("gato"), r6, Jugada.Completa("pato"))
        assertEquals(1, e.errores)
        assertEquals(1, e.turnos)
        assertNull(e.fin)
        assertTrue(e.acertadas.isEmpty())
    }

    @Test fun `palabra completa sin letras no es una jugada`() {
        val e = Estado.nuevo("gato")
        assertFalse(valida(e, Jugada.Completa("")))
        assertFalse(valida(e, Jugada.Completa("  ?! ")))
        assertFalse(valida(e, Jugada.Completa("123")))
    }

    @Test fun `palabra completa distingue la Ñ de la N`() {
        val e = aplicar(Estado.nuevo("año"), r6, Jugada.Completa("ano"))
        assertEquals(1, e.errores)
        assertNull(e.fin)
    }

    @Test fun `palabra completa fallida con el ultimo error termina en SIN_INTENTOS`() {
        val e = aplicar(Estado.nuevo("gato"), Reglas(maxErrores = 1), Jugada.Completa("pato"))
        assertEquals(Fin.SIN_INTENTOS, e.fin)
    }

    @Test fun `tiempo agotado suma error y turno`() {
        val e = aplicar(Estado.nuevo("gato"), r6, Jugada.TiempoAgotado)
        assertEquals(1, e.errores)
        assertEquals(1, e.turnos)
        assertTrue(e.falladas.isEmpty())
    }

    @Test fun `terminarPorTiempo cierra como SIN_TIEMPO y no pisa un final anterior`() {
        val e = Estado.nuevo("sol")
        val sinTiempo = terminarPorTiempo(e)
        assertEquals(Fin.SIN_TIEMPO, sinTiempo.fin)
        assertFalse(valida(sinTiempo, Jugada.Letra('s')))
        val resuelto = letras(e, r6, "sol")
        assertEquals(Fin.RESUELTO, terminarPorTiempo(resuelto).fin)
    }

    @Test fun `las reglas rechazan valores no positivos`() {
        assertThrows(IllegalArgumentException::class.java) { Reglas(maxErrores = 0) }
        assertThrows(IllegalArgumentException::class.java) { Reglas(tiempoTotalMs = 0) }
    }

    @Test fun `el estado original no se modifica al aplicar`() {
        val e = Estado.nuevo("gato")
        jugar(e, r6, Jugada.Letra('g'), Jugada.Letra('z'))
        assertEquals(Estado.nuevo("gato"), e)
    }
}
