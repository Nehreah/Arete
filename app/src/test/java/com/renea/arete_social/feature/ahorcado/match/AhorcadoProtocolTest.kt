package com.renea.arete_social.feature.ahorcado.match

import com.renea.arete_social.feature.ahorcado.content.Bolsa
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Resultado
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AhorcadoProtocolTest {
    private val config = DueloConfig(0x7F3A9C01L, Bolsa.P1, "1a2b3c4d", "Ana")
    private val jugadas = listOf(Jugada.Letra('G'), Jugada.Letra('Z'), Jugada.Completa("gato"))
    private val resultado = Resultado(true, 3, 1)

    private fun sobre(tipo: AhType, payload: String, seq: Long = 1) =
        AhEnvelope(AH_PROTOCOL_VERSION, AHORCADO_GAME_ID, "S1", "userA", "m1", seq, 1_000, tipo, payload)

    private fun ok(texto: String): AhEnvelope = (AhCodec.decode(texto) as AhDecode.Ok).envelope

    private fun malo(texto: String): AhEnvelopeError = (AhCodec.decode(texto) as AhDecode.Bad).error

    // ---------------- sobre ----------------

    @Test fun `cada tipo de mensaje viaja ida y vuelta`() {
        val id = ResultadoCodec.idDe("S1", resultado, jugadas)
        val casos = listOf(
            AhType.INV to config.encode(),
            AhType.ACC to "Beto",
            AhType.RDY to "Beto",
            AhType.GO to AhGameStart(config.seed, 3_000).encode(),
            AhType.RES to ResultadoCodec.encode("S1", resultado, jugadas),
            AhType.END to AhGameEnd(id, true).encode(),
            AhType.LEFT to MotivoSalida.CONTENIDO.wire,
            AhType.JUG to CoopJugadaWire(7, Jugada.Letra('E')).encode(),
            AhType.ACK to CoopAckWire(7).encode(),
            AhType.FIN to CoopFinWire(CoopFinMotivo.TIEMPO, 12).encode()
        )
        for ((tipo, payload) in casos) {
            val e = sobre(tipo, payload)
            assertEquals("$tipo", e, ok(AhCodec.encode(e)))
        }
    }

    @Test fun `el sobre rechaza lo que no es suyo sin lanzar`() {
        val valido = AhCodec.encode(sobre(AhType.ACC, "Beto"))
        assertEquals(AhEnvelopeError.NOT_ENVELOPE, malo("MSM1|miausnake|S1|A|m|1|1|ACC|x"))
        assertEquals(AhEnvelopeError.NOT_ENVELOPE, malo("hola"))
        assertEquals(AhEnvelopeError.NOT_ENVELOPE, malo(""))
        assertEquals(AhEnvelopeError.UNSUPPORTED_VERSION, malo(valido.replaceFirst("AHM1", "AHM2")))
        assertEquals(AhEnvelopeError.WRONG_GAME, malo(valido.replace("|ahorcado|", "|miausnake|")))
        assertEquals(AhEnvelopeError.UNKNOWN_TYPE, malo(valido.replace("|ACC|", "|XYZ|")))
        assertEquals(AhEnvelopeError.BAD_FIELD, malo("AHM1|ahorcado|S1"))
        assertEquals(AhEnvelopeError.BAD_FIELD, malo(valido.replace("|1|1000|", "|uno|1000|")))
        assertEquals(AhEnvelopeError.BAD_FIELD, malo(valido.replace("|userA|", "|user A|")))
        assertEquals(AhEnvelopeError.TOO_LONG, malo(valido + "x".repeat(AhLimits.MAX_ENVELOPE_CHARS)))
        assertEquals(AhEnvelopeError.BAD_PAYLOAD, malo(AhCodec.encode(sobre(AhType.LEFT, "D")).replace("|D", "|Q")))
    }

    @Test fun `la secuencia fuera de rango y el payload con saltos no son validos`() {
        assertFalse(AhCodec.validEnvelope(sobre(AhType.ACC, "x", seq = -1)))
        assertFalse(AhCodec.validEnvelope(sobre(AhType.ACC, "x", seq = AhLimits.MAX_SEQUENCE + 1)))
        assertFalse(AhCodec.validEnvelope(sobre(AhType.ACC, "a\nb")))
        assertFalse(AhCodec.validEnvelope(sobre(AhType.ACC, "a\rb")))
        assertTrue(AhCodec.validEnvelope(sobre(AhType.ACC, "ok", seq = AhLimits.MAX_SEQUENCE)))
    }

    @Test fun `un sobre manipulado nunca lanza`() {
        val base = AhCodec.encode(sobre(AhType.RES, ResultadoCodec.encode("S1", resultado, jugadas)))
        for (i in base.indices step 3) {
            AhCodec.decode(base.substring(0, i))
            AhCodec.decode(base.substring(i))
            AhCodec.decode(base.replaceRange(i, i + 1, "|"))
        }
    }

    // ---------------- invitación y arranque ----------------

    @Test fun `la invitacion lleva semilla, bolsa, version y nombre`() {
        val p = DueloConfig.parse(config.encode())
        assertEquals(config, p)
        assertEquals("7F3A9C01;P1;1a2b3c4d;Ana", config.encode())
    }

    @Test fun `la invitacion solo admite las bolsas del duelo y datos bien formados`() {
        assertNotNull(DueloConfig.parse("00000001;C3;abc;X"))
        assertNull("las frases cooperativas no son del duelo", DueloConfig.parse("00000001;F1;abc;X"))
        assertNull(DueloConfig.parse("00000001;P9;abc;X"))
        assertNull(DueloConfig.parse("1;P1;abc;X"))               // semilla corta
        assertNull(DueloConfig.parse("7f3a9c01;P1;abc;X"))        // hex en minúscula
        assertNull(DueloConfig.parse("00000001;P1;ABC;X"))        // versión en mayúscula
        assertNull(DueloConfig.parse("00000001;P1;123456789;X"))  // versión demasiado larga
        assertNull(DueloConfig.parse("00000001;P1;abc"))
        assertNull(DueloConfig.parse("00000001;P1;abc;X;Y"))
        assertNull(DueloConfig.parse("00000001;P1;abc; X"))       // nombre sin limpiar
    }

    @Test fun `la semilla se normaliza a 32 bits y la configuracion invalida no se construye`() {
        assertEquals("00000000", DueloConfig(0, Bolsa.P1, "a", "").encode().substringBefore(';'))
        assertEquals("FFFFFFFF", DueloConfig(0xFFFFFFFFL, Bolsa.P1, "a", "").encode().substringBefore(';'))
        runCatching { DueloConfig(-1, Bolsa.P1, "a", "x") }.let { assertTrue(it.isFailure) }
        runCatching { DueloConfig(1L shl 32, Bolsa.P1, "a", "x") }.let { assertTrue(it.isFailure) }
        runCatching { DueloConfig(1, Bolsa.F2, "a", "x") }.let { assertTrue(it.isFailure) }
    }

    @Test fun `el GO exige semilla y cuenta atras razonables`() {
        assertEquals(AhGameStart(0x7F3A9C01L, 3_000), AhGameStart.parse("7F3A9C01;3000"))
        assertNull(AhGameStart.parse("7F3A9C01;999"))
        assertNull(AhGameStart.parse("7F3A9C01;10001"))
        assertNull(AhGameStart.parse("7F3A9C01;x"))
        assertNull(AhGameStart.parse("7F3A9C01"))
        assertNull(AhGameStart.parse("7f3a9c01;3000"))
    }

    @Test fun `el acuse END reconoce OK y BAD y nada mas`() {
        val id = "a".repeat(32)
        assertEquals(AhGameEnd(id, true), AhGameEnd.parse("$id;OK"))
        assertEquals(AhGameEnd(id, false), AhGameEnd.parse("$id;BAD"))
        assertNull(AhGameEnd.parse("$id;ok"))
        assertNull(AhGameEnd.parse("abc;OK"))
        assertNull(AhGameEnd.parse("$id;OK;x"))
    }

    // ---------------- nombres ----------------

    @Test fun `el nombre se limpia y la limpieza es idempotente`() {
        assertEquals("Ana Maria", AhText.cleanName("  Ana|Maria;\n"))
        assertEquals("", AhText.cleanName(" \n\t|;"))
        for (crudo in listOf("Ñandú", "a|b;c", "x".repeat(60), "😀".repeat(30), "ab\u0000cd", "  espacios  ")) {
            val limpio = AhText.cleanName(crudo)
            assertEquals(limpio, AhText.cleanName(limpio))
            assertTrue(limpio.length <= AhText.MAX_NOMBRE)
            assertTrue(limpio.none { it == '|' || it == ';' || it.isISOControl() })
        }
    }

    @Test fun `un nombre largo con emoji nunca deja medio caracter`() {
        val limpio = AhText.cleanName("a".repeat(23) + "😀")
        assertTrue(limpio.none { it.isSurrogate() })
        assertEquals("a".repeat(23), limpio)
    }

    // ---------------- resultado ----------------

    @Test fun `el resultado viaja ida y vuelta con sus jugadas`() {
        val p = ResultadoCodec.encode("S1", resultado, jugadas)
        val w = ResultadoCodec.parse(p)!!
        assertEquals(resultado, w.resultado)
        assertEquals(ResultadoCodec.idDe("S1", resultado, jugadas), w.id)
        assertEquals(listOf(Jugada.Letra('G'), Jugada.Letra('Z'), Jugada.Completa("GATO")), w.jugadas)
        assertTrue(p.startsWith("AH1-"))
    }

    @Test fun `un resultado sin jugadas tambien viaja`() {
        val r = Resultado(false, 0, 0)
        val p = ResultadoCodec.encode("S1", r, emptyList())
        assertTrue(p.endsWith("-"))
        assertEquals(r, ResultadoCodec.parse(p)!!.resultado)
    }

    @Test fun `la Ñ viaja como tilde y vuelve como Ñ`() {
        val js = listOf(Jugada.Letra('ñ'), Jugada.Completa("año"))
        val p = ResultadoCodec.encode("S1", Resultado(true, 2, 0), js)
        assertTrue(p.endsWith("L~,WA~O"))
        assertEquals(listOf(Jugada.Letra('Ñ'), Jugada.Completa("AÑO")), ResultadoCodec.parse(p)!!.jugadas)
    }

    @Test fun `la palabra completa viaja solo con letras y sin tildes`() {
        val p = ResultadoCodec.encode("S1", Resultado(true, 1, 0), listOf(Jugada.Completa("¡Más vale tarde!")))
        assertTrue(p.endsWith("WMASVALETARDE"))
    }

    @Test fun `el id depende de la sesion y del contenido del resultado`() {
        val a = ResultadoCodec.idDe("S1", resultado, jugadas)
        assertEquals(a, ResultadoCodec.idDe("S1", resultado, jugadas))
        assertNotEquals(a, ResultadoCodec.idDe("S2", resultado, jugadas))
        assertNotEquals(a, ResultadoCodec.idDe("S1", resultado.copy(errores = 2), jugadas))
        assertNotEquals(a, ResultadoCodec.idDe("S1", resultado, jugadas.reversed()))
        assertTrue(AhLimits.ID_RESULTADO.matches(a))
    }

    @Test fun `el resultado rechaza sintaxis mala y TiempoAgotado no se puede ni escribir`() {
        val id = "a".repeat(32)
        assertNull(ResultadoCodec.parse("AH1-$id-1-1-0-T"))            // TiempoAgotado: solo existe en el cooperativo
        assertNull(ResultadoCodec.parse("AH2-$id-1-1-0-LA"))
        assertNull(ResultadoCodec.parse("AH1-xyz-1-1-0-LA"))
        assertNull(ResultadoCodec.parse("AH1-$id-2-1-0-LA"))           // resuelto no es 0 ni 1
        assertNull(ResultadoCodec.parse("AH1-$id-1-1-2-LA"))           // más errores que turnos
        assertNull(ResultadoCodec.parse("AH1-$id-1-2-0-LA"))           // turnos distintos de las jugadas
        assertNull(ResultadoCodec.parse("AH1-$id-1-1-0-La"))           // letra en minúscula
        assertNull(ResultadoCodec.parse("AH1-$id-1-1-0-L1"))
        assertNull(ResultadoCodec.parse("AH1-$id-1-1-0-LAB"))
        assertNull(ResultadoCodec.parse("AH1-$id-1-1-0-W"))
        assertNull(ResultadoCodec.parse("AH1-$id-1-1-0-W${"A".repeat(AhLimits.MAX_LARGO_COMPLETA + 1)}"))
        assertNull(ResultadoCodec.parse("AH1-$id-1-1-0-"))              // sin jugadas pero con un turno
        assertNull(ResultadoCodec.parse("AH1-$id-1-1-0"))
        runCatching { ResultadoCodec.encode("S1", resultado, listOf(Jugada.TiempoAgotado)) }.let { assertTrue(it.isFailure) }
    }

    @Test fun `el resultado respeta el tope de jugadas`() {
        val tope = List(AhLimits.MAX_JUGADAS) { Jugada.Letra('A') }
        val p = ResultadoCodec.encode("S1", Resultado(false, tope.size, 0), tope)
        assertNotNull(ResultadoCodec.parse(p))
        val de_mas = List(AhLimits.MAX_JUGADAS + 1) { Jugada.Letra('A') }
        runCatching { ResultadoCodec.encode("S1", Resultado(false, de_mas.size, 0), de_mas) }.let { assertTrue(it.isFailure) }
    }

    @Test fun `el peor resultado honrado cabe holgado en un sobre`() {
        // 27 letras distintas + 6 intentos fallidos de 80 letras + 1 acertado de 75
        val js = ('A'..'Z').map { Jugada.Letra(it) } + Jugada.Letra('Ñ') +
            List(6) { Jugada.Completa("a".repeat(AhLimits.MAX_LARGO_COMPLETA)) } + Jugada.Completa("b".repeat(75))
        val p = ResultadoCodec.encode("S" + "x".repeat(60), Resultado(true, js.size, 6), js)
        assertTrue(p.length <= AhLimits.MAX_RESULT_PAYLOAD)
        val env = AhEnvelope(
            AH_PROTOCOL_VERSION, AHORCADO_GAME_ID, "S" + "x".repeat(60), "u".repeat(132), "m".repeat(64),
            AhLimits.MAX_SEQUENCE, Long.MAX_VALUE, AhType.RES, p
        )
        assertTrue(AhCodec.encode(env).length <= AhLimits.MAX_ENVELOPE_CHARS)
    }

    @Test fun `el canal del duelo no admite un RES con basura`() {
        assertFalse(AhCodec.validPayload(AhType.RES, "hola"))
        assertFalse(AhCodec.validPayload(AhType.RES, "AH1-" + "a".repeat(32) + "-1-1-0-LA".replace("LA", "L!")))
        assertFalse(AhCodec.validPayload(AhType.INV, "basura"))
        assertFalse(AhCodec.validPayload(AhType.GO, "basura"))
        assertFalse(AhCodec.validPayload(AhType.LEFT, "Z"))
        assertFalse(AhCodec.validPayload(AhType.ACC, "con|barra"))
        assertFalse(AhCodec.validPayload(AhType.JUG, "basura"))
        assertFalse(AhCodec.validPayload(AhType.ACK, "-1"))
        assertFalse(AhCodec.validPayload(AhType.FIN, "Z;1"))
    }

    // ---------------- cooperativo ----------------

    @Test fun `la invitacion cooperativa solo admite F1 F2 F3 y no choca con DueloConfig`() {
        val cc = CoopConfig(0x7F3A9C01L, Bolsa.F1, "1a2b3c4d", "Ana")
        val wire = cc.encode()
        assertEquals("COOP;7F3A9C01;F1;1a2b3c4d;Ana", wire)
        assertEquals(cc, CoopConfig.parse(wire))
        assertNull(DueloConfig.parse(wire))
        assertNull(CoopConfig.parse(config.encode()))
        assertTrue(AhCodec.validPayload(AhType.INV, wire))
        assertNull(CoopConfig.parse("COOP;7F3A9C01;P1;1a2b3c4d;Ana"))
        runCatching { CoopConfig(1L, Bolsa.P1, "abc", "Ana") }.let { assertTrue(it.isFailure) }
    }

    @Test fun `las jugadas cooperativas viajan con turno, letra, completa, Ñ y tiempo`() {
        val j1 = CoopJugadaWire(7, Jugada.Letra('ñ'))
        assertEquals("7;L;~", j1.encode())
        assertEquals(CoopJugadaWire(7, Jugada.Letra('Ñ')), CoopJugadaWire.parse(j1.encode()))

        val j2 = CoopJugadaWire(8, Jugada.Completa("¡Año nuevo!"))
        assertEquals("8;W;A~ONUEVO", j2.encode())
        assertEquals(CoopJugadaWire(8, Jugada.Completa("AÑONUEVO")), CoopJugadaWire.parse(j2.encode()))

        val j3 = CoopJugadaWire(9, Jugada.TiempoAgotado)
        assertEquals("9;T;-", j3.encode())
        assertEquals(j3, CoopJugadaWire.parse(j3.encode()))

        assertNull(CoopJugadaWire.parse("07;L;A"))
        assertNull(CoopJugadaWire.parse("-1;L;A"))
        assertNull(CoopJugadaWire.parse("1;L;a"))
        assertNull(CoopJugadaWire.parse("1;T;X"))
        assertNull(CoopJugadaWire.parse("1;W;"))
        assertNull(CoopAckWire.parse("01"))
        assertEquals(CoopAckWire(0), CoopAckWire.parse("0"))
        assertEquals(CoopFinWire(CoopFinMotivo.ACK, 4), CoopFinWire.parse("OK;4"))
    }
}
