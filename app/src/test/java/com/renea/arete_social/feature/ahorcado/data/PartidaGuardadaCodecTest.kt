package com.renea.arete_social.feature.ahorcado.data

import com.renea.arete_social.feature.ahorcado.content.Dificultad
import com.renea.arete_social.feature.ahorcado.core.Jugada
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartidaGuardadaCodecTest {
    private fun partida(
        sesionId: String? = "3f2a-77",
        jugadas: List<Jugada> = listOf(Jugada.Letra('A'), Jugada.Letra('Ñ'), Jugada.Completa("ARAÑA"))
    ) = PartidaGuardada(
        semilla = -123456789012L, entradaId = "p2_014", dificultad = Dificultad.NORMAL,
        maxErrores = 6, tiempoTotalMs = 120_000, sesionId = sesionId, transcurridoMs = 45_250, jugadas = jugadas
    )

    @Test fun `ida y vuelta conserva todo incluida la Ñ`() {
        val p = partida()
        assertEquals(p, PartidaGuardadaCodec.decode(PartidaGuardadaCodec.encode(p)))
    }

    @Test fun `una practica no lleva sesion`() {
        val p = partida(sesionId = null)
        val texto = PartidaGuardadaCodec.encode(p)
        assertTrue("sesion=" !in texto)
        assertNull(PartidaGuardadaCodec.decode(texto)!!.sesionId)
    }

    @Test fun `sin jugadas tambien se guarda`() {
        val p = partida(jugadas = emptyList())
        assertEquals(p, PartidaGuardadaCodec.decode(PartidaGuardadaCodec.encode(p)))
    }

    @Test fun `la palabra completa se guarda normalizada y solo con letras`() {
        val texto = PartidaGuardadaCodec.encode(partida(jugadas = listOf(Jugada.Completa("¡árbol!"))))
        assertTrue("jugadas=WARBOL" in texto)
    }

    @Test fun `el formato no revela otra cosa que lo necesario`() {
        val texto = PartidaGuardadaCodec.encode(partida())
        assertEquals(
            setOf("v", "semilla", "entrada", "dif", "errores", "tiempo", "sesion", "transcurrido", "jugadas"),
            texto.lines().map { it.substringBefore('=') }.toSet()
        )
    }

    @Test fun `texto vacio o nulo da null`() {
        assertNull(PartidaGuardadaCodec.decode(null))
        assertNull(PartidaGuardadaCodec.decode(""))
        assertNull(PartidaGuardadaCodec.decode("   "))
    }

    @Test fun `cualquier campo roto descarta la partida`() {
        val base = PartidaGuardadaCodec.encode(partida())
        fun roto(de: String, a: String) = PartidaGuardadaCodec.decode(base.replace(de, a))
        assertNotNull(PartidaGuardadaCodec.decode(base))
        assertNull(roto("v=1", "v=2"))
        assertNull(roto("semilla=-123456789012", "semilla=abc"))
        assertNull(roto("entrada=p2_014", "entrada=../x"))
        assertNull(roto("dif=NORMAL", "dif=IMPOSIBLE"))
        assertNull(roto("errores=6", "errores=0"))
        assertNull(roto("errores=6", "errores=999"))
        assertNull(roto("tiempo=120000", "tiempo=5"))
        assertNull(roto("sesion=3f2a-77", "sesion=con espacio"))
        assertNull(roto("transcurrido=45250", "transcurrido=-1"))
        assertNull(roto("jugadas=LA,LÑ,WARAÑA", "jugadas=LA,XX"))
        assertNull(roto("jugadas=LA,LÑ,WARAÑA", "jugadas=LA,,LÑ"))
        assertNull(roto("jugadas=LA,LÑ,WARAÑA", "jugadas=La"))
        assertNull(roto("jugadas=LA,LÑ,WARAÑA", "jugadas=W"))
        assertNull(roto("jugadas=LA,LÑ,WARAÑA", "jugadas=W1234"))
    }

    @Test fun `demasiadas jugadas se rechazan`() {
        val muchas = List(PartidaGuardadaCodec.MAX_JUGADAS + 1) { Jugada.Letra('A') }
        assertNull(PartidaGuardadaCodec.decode(PartidaGuardadaCodec.encode(partida(jugadas = muchas))))
    }

    @Test fun `un transcurrido mayor que el total se recorta`() {
        val texto = PartidaGuardadaCodec.encode(partida()).replace("transcurrido=45250", "transcurrido=120150")
        assertEquals(120_000L, PartidaGuardadaCodec.decode(texto)!!.transcurridoMs)
    }

    @Test fun `el store en memoria guarda lee y borra`() {
        val s = InMemoryAhorcadoStore()
        assertNull(s.cargarPartida())
        s.guardarPartida(partida()); assertEquals(partida(), s.cargarPartida())
        s.borrarPartida(); assertNull(s.cargarPartida())
        s.guardarPrefs(AhorcadoPrefs(Dificultad.NORMAL)); assertEquals(Dificultad.NORMAL, s.cargarPrefs().dificultad)
    }
}
