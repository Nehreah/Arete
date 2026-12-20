package com.renea.arete_social.feature.ahorcado.campaign

import com.renea.arete_social.feature.ahorcado.data.InMemoryAhorcadoStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgresoCampanaTest {
    private fun n(id: String) = CatalogoCampana.nivel(id)!!

    /** Supera en orden todos los niveles hasta [hasta] inclusive, con [estrellas] cada uno. */
    private fun superando(hasta: String, estrellas: Int = 1): ProgresoCampana {
        var p = ProgresoCampana.VACIO
        for (nivel in CatalogoCampana.niveles) {
            p = p.registrar(nivel, estrellas).progreso
            if (nivel.id == hasta) break
        }
        return p
    }

    @Test fun `una campana nueva solo tiene abierto el primer nivel`() {
        val p = ProgresoCampana.VACIO
        assertTrue(p.desbloqueado(n("m1n1")))
        for (nivel in CatalogoCampana.niveles.drop(1)) assertFalse(nivel.id, p.desbloqueado(nivel))
        assertEquals(0, p.totalEstrellas)
        assertEquals(0, p.nivelesSuperados)
        assertEquals("m1n1", p.proximoNivel()!!.id)
    }

    @Test fun `superar un nivel abre el siguiente`() {
        val r = ProgresoCampana.VACIO.registrar(n("m1n1"), 1)
        assertTrue(r.primeraVez); assertFalse(r.mejoro); assertTrue(r.cambio)
        assertEquals("m1n2", r.desbloqueo!!.id)
        assertTrue(r.progreso.desbloqueado(n("m1n2")))
        assertFalse(r.progreso.desbloqueado(n("m1n3")))
        assertEquals("m1n2", r.progreso.proximoNivel()!!.id)
    }

    @Test fun `superar el jefe de un mundo abre el primer nivel del siguiente`() {
        val p = superando("m1n4")
        assertFalse(p.desbloqueado(n("m2n1")))
        val r = p.registrar(n("m1n5"), 2)
        assertEquals("m2n1", r.desbloqueo!!.id)
        assertTrue(r.progreso.mundoSuperado(1))
        assertFalse(r.progreso.mundoSuperado(2))
        assertTrue(r.progreso.desbloqueado(n("m2n1")))
    }

    @Test fun `se guarda la mejor marca y repetir nunca baja las estrellas`() {
        var p = ProgresoCampana.VACIO.registrar(n("m1n1"), 2).progreso
        val peor = p.registrar(n("m1n1"), 1)
        assertSame(p, peor.progreso); assertFalse(peor.cambio)
        assertEquals(2, peor.progreso.estrellas(n("m1n1")))
        val igual = p.registrar(n("m1n1"), 2)
        assertFalse(igual.cambio)
        val mejor = p.registrar(n("m1n1"), 3)
        assertTrue(mejor.mejoro); assertFalse(mejor.primeraVez); assertNull(mejor.desbloqueo)
        p = mejor.progreso
        assertEquals(3, p.estrellas(n("m1n1")))
        assertEquals(3, p.totalEstrellas)
        assertEquals(1, p.nivelesSuperados) // mejorar no cuenta como otro nivel
    }

    @Test fun `una derrota no registra nada`() {
        val r = ProgresoCampana.VACIO.registrar(n("m1n1"), 0)
        assertSame(ProgresoCampana.VACIO, r.progreso)
        assertFalse(r.cambio)
        assertNull(r.mensaje())
        assertTrue(ProgresoCampana.VACIO.registrar(n("m1n1"), -3).progreso == ProgresoCampana.VACIO)
    }

    @Test fun `mas de tres estrellas se recortan a tres`() {
        assertEquals(3, ProgresoCampana.VACIO.registrar(n("m1n1"), 99).progreso.estrellas(n("m1n1")))
    }

    @Test fun `no se pueden saltar niveles`() {
        val r = ProgresoCampana.VACIO.registrar(n("m1n3"), 3)
        assertFalse(r.cambio)
        assertSame(ProgresoCampana.VACIO, r.progreso)
        assertEquals(0, r.progreso.estrellas(n("m1n3")))
    }

    @Test fun `un nivel ajeno al catalogo se ignora`() {
        val ajeno = n("m1n1").copy(entradaId = "p1_002")
        assertFalse(ProgresoCampana.VACIO.desbloqueado(ajeno))
        assertFalse(ProgresoCampana.VACIO.registrar(ajeno, 3).cambio)
    }

    @Test fun `estrellas por mundo y totales`() {
        var p = ProgresoCampana.VACIO
        for ((id, e) in listOf("m1n1" to 3, "m1n2" to 2, "m1n3" to 1)) p = p.registrar(n(id), e).progreso
        assertEquals(6, p.estrellasDelMundo(1))
        assertEquals(0, p.estrellasDelMundo(2))
        assertEquals(6, p.totalEstrellas)
        assertEquals(3, p.nivelesSuperados)
        assertEquals("m1n4", p.proximoNivel()!!.id)
    }

    @Test fun `completar toda la campana`() {
        val p = superando("m5n4", estrellas = 3)
        assertFalse(p.completa)
        val r = p.registrar(n("m5n5"), 3)
        assertNull(r.desbloqueo)
        assertEquals("¡Completaste toda la campaña!", r.mensaje())
        assertTrue(r.progreso.completa)
        assertEquals(75, r.progreso.totalEstrellas)
        assertNull(r.progreso.proximoNivel())
    }

    @Test fun `los mensajes de resultado`() {
        assertEquals(
            "¡Nivel superado! Se desbloqueó el nivel 2.",
            ProgresoCampana.VACIO.registrar(n("m1n1"), 1).mensaje()
        )
        assertEquals(
            "¡Nivel superado! Se desbloqueó el jefe del mundo.",
            superando("m1n3").registrar(n("m1n4"), 1).mensaje()
        )
        assertEquals("¡Mundo 2 desbloqueado: Callejero!", superando("m1n4").registrar(n("m1n5"), 1).mensaje())
        val mejora = ProgresoCampana.VACIO.registrar(n("m1n1"), 1).progreso.registrar(n("m1n1"), 3)
        assertEquals("¡Nuevo mejor resultado! ★★★", mejora.mensaje())
        assertNull(mejora.progreso.registrar(n("m1n1"), 2).mensaje())
    }

    // ── persistencia ──

    @Test fun `el texto se lee igual que se escribio`() {
        val p = superando("m2n3", estrellas = 2).registrar(n("m1n1"), 3).progreso
        assertEquals(p, ProgresoCampana.deTexto(p.aTexto()))
        assertEquals(p.totalEstrellas, ProgresoCampana.deTexto(p.aTexto()).totalEstrellas)
    }

    @Test fun `el texto sale en el orden del catalogo y es estable`() {
        val a = ProgresoCampana.VACIO.registrar(n("m1n1"), 1).progreso.registrar(n("m1n2"), 2).progreso
        assertEquals("v=1\nm1n1=1\nm1n2=2\n", a.aTexto())
        assertEquals("v=1\n", ProgresoCampana.VACIO.aTexto())
    }

    @Test fun `sin texto o con texto vacio la campana empieza de cero`() {
        assertEquals(ProgresoCampana.VACIO, ProgresoCampana.deTexto(null))
        assertEquals(ProgresoCampana.VACIO, ProgresoCampana.deTexto(""))
        assertEquals(ProgresoCampana.VACIO, ProgresoCampana.deTexto("   \n  "))
    }

    @Test fun `un texto de otra version o sin version se descarta entero`() {
        assertEquals(ProgresoCampana.VACIO, ProgresoCampana.deTexto("v=2\nm1n1=3\n"))
        assertEquals(ProgresoCampana.VACIO, ProgresoCampana.deTexto("m1n1=3\n"))
        assertEquals(ProgresoCampana.VACIO, ProgresoCampana.deTexto("v=abc\nm1n1=3\n"))
        assertEquals(ProgresoCampana.VACIO, ProgresoCampana.deTexto("basura sin formato"))
    }

    @Test fun `las lineas rotas se ignoran pero el resto del progreso se conserva`() {
        val texto = listOf("v=1", "m1n1=3", "m9n9=3", "m1n2=0", "m1n3=4", "m1n4=x", "=2", "sin igual", "m2n1=2").joinToString("\n")
        val p = ProgresoCampana.deTexto(texto)
        assertEquals(3, p.estrellas(n("m1n1")))
        assertEquals(2, p.estrellas(n("m2n1")))
        assertEquals(0, p.estrellas(n("m1n2")))
        assertEquals(0, p.estrellas(n("m1n3")))
        assertEquals(2, p.nivelesSuperados)
    }

    @Test fun `una linea repetida se queda con la mejor marca`() {
        assertEquals(3, ProgresoCampana.deTexto("v=1\nm1n1=3\nm1n1=1\n").estrellas(n("m1n1")))
    }

    @Test fun `el progreso sobrevive a reiniciar la app`() {
        val store = InMemoryAhorcadoStore()
        assertEquals(ProgresoCampana.VACIO, store.cargarProgreso())
        val jugado = superando("m1n5", estrellas = 2).registrar(n("m2n1"), 3).progreso
        store.guardarProgreso(jugado)
        // «Reiniciar»: la app solo conserva el texto; un store nuevo lo lee de cero.
        val texto = jugado.aTexto()
        val reiniciado = ProgresoCampana.deTexto(texto)
        assertEquals(jugado, reiniciado)
        assertTrue(reiniciado.desbloqueado(n("m2n2")))
        assertEquals(store.cargarProgreso(), reiniciado)
    }
}
