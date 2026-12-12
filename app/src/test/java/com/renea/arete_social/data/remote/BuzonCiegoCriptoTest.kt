package com.renea.arete_social.data.remote

import com.renea.arete_social.data.community.EpochKeyManager
import com.renea.arete_social.data.crypto.CifradorE2eeAndroid
import com.renea.arete_social.testutils.FakeSharedPreferences
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BuzonCiegoCriptoTest {

    @Test
    fun derivarTagBuzonUsuario_esDeterministaParaMismaVentana() {
        val userId = "user_abc_123"
        val timestamp = 1700000000000L

        val tag1 = BuzonCiegoCripto.derivarTagBuzonUsuario(userId, timestamp)
        val tag2 = BuzonCiegoCripto.derivarTagBuzonUsuario(userId, timestamp + 1000) // Dentro de la misma ventana de 24h

        assertEquals(tag1, tag2)
        assertEquals(64, tag1.length) // SHA-256 en hexadecimal = 64 chars
    }

    @Test
    fun derivarTagBuzonUsuario_rotaEnVentanaSiguiente() {
        val userId = "user_abc_123"
        val ventana1 = 1700000000000L
        val ventana2 = ventana1 + BuzonCiegoCripto.VENTANA_ROTACION_MS + 1000

        val tag1 = BuzonCiegoCripto.derivarTagBuzonUsuario(userId, ventana1)
        val tag2 = BuzonCiegoCripto.derivarTagBuzonUsuario(userId, ventana2)

        assertNotEquals(tag1, tag2)
    }

    @Test
    fun derivarTagComunidad_esDistintoDeUsuario() {
        val id = "comunidad_general"
        val tagComunidad = BuzonCiegoCripto.derivarTagComunidad(id)
        val tagUsuario = BuzonCiegoCripto.derivarTagBuzonUsuario(id)

        assertNotEquals(tagComunidad, tagUsuario)
    }

    @Test
    fun tagsActivosParaUsuario_retornaVentanaActualYAnterior() {
        val userId = "user_test_xyz"
        val tags = BuzonCiegoCripto.tagsActivosParaUsuario(userId)

        assertEquals(2, tags.size)
        assertNotEquals(tags[0], tags[1])
    }

    @Test
    fun padding_multiploDeBloqueYReversible() {
        val mensajeOriginal = "Hola mundo desde Aréte!".toByteArray(Charsets.UTF_8)
        val padded = BuzonCiegoCripto.aplicarPadding(mensajeOriginal)

        // El tamaño con padding debe ser múltiplo exacto de TAMANO_BLOQUE_PADDING (256)
        assertEquals(0, padded.size % BuzonCiegoCripto.TAMANO_BLOQUE_PADDING)
        assertTrue(padded.size >= mensajeOriginal.size)

        val recuperado = BuzonCiegoCripto.removerPadding(padded)
        assertEquals(String(mensajeOriginal, Charsets.UTF_8), String(recuperado, Charsets.UTF_8))
    }

    @Test
    fun padding_reversibleCuandoElContenidoYaEstaAlineado() {
        val mensaje = ByteArray(BuzonCiegoCripto.TAMANO_BLOQUE_PADDING) { it.toByte() }
        val relleno = BuzonCiegoCripto.aplicarPadding(mensaje)
        assertEquals(mensaje.size * 2, relleno.size)
        assertArrayEquals(mensaje, BuzonCiegoCripto.removerPadding(relleno))
    }

    @Test
    fun sobreV2Dm_ecdhAnonimoCifraYDescifraCorrectamente() {
        val cifradorAlice = CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        val cifradorBob = CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        val bobPub = cifradorBob.obtenerClavePublicaPropia("bob-1")
        cifradorAlice.guardarClavePublicaConocida("bob-1", bobPub, "verificado")

        val tag = BuzonCiegoCripto.derivarTagBuzonUsuario("bob-1")
        val secreto = """{"id":"m1","remitenteId":"alice-1","contenido":"hola secreto"}""".toByteArray()
        val sobre = BuzonCiegoCripto.envolverSobreV2Dm(secreto, "bob-1", tag, cifradorAlice)!!
        val padded = BuzonCiegoCripto.aplicarPadding(sobre)
        val sinPad = BuzonCiegoCripto.removerPadding(padded)

        val res = BuzonCiegoCripto.desenvolverSobreV2(
            payloadSinPadding = sinPad,
            tagHex = tag,
            misUsuarioIds = listOf("bob-1"),
            cifradorE2ee = cifradorBob
        )
        assertTrue(res is BuzonCiegoCripto.ResultadoDesenvolverSobre.Ok)
        assertArrayEquals(secreto, (res as BuzonCiegoCripto.ResultadoDesenvolverSobre.Ok).payloadBytes)

        // Otro tag u otro usuario no debe poder abrirlo
        val resEve = BuzonCiegoCripto.desenvolverSobreV2(
            payloadSinPadding = sinPad,
            tagHex = tag,
            misUsuarioIds = listOf("eve-1"),
            cifradorE2ee = cifradorAlice
        )
        assertTrue(resEve is BuzonCiegoCripto.ResultadoDesenvolverSobre.FalloDescifradoContacto)
    }

    @Test
    fun sobreV2Comunidad_keYFallbackFuncionan() {
        val commId = "0123456789abcdef0123456789abcdef"
        val epochId = byteArrayOf(0x00, 0x01, 0x02, 0x03)
        val ekm = EpochKeyManager()
        val ke = ekm.generateEpochKey()
        ekm.storeEpochKey(commId.chunked(2).map { it.toInt(16).toByte() }.toByteArray(), epochId, ke)

        val tag = BuzonCiegoCripto.derivarTagComunidad(commId)
        val datos = """{"id":"c1","contenido":"post comunidad"}""".toByteArray()
        val sobre = BuzonCiegoCripto.envolverSobreV2Comunidad(datos, commId, tag, ekm)!!

        val res = BuzonCiegoCripto.desenvolverSobreV2(
            payloadSinPadding = sobre,
            tagHex = tag,
            misUsuarioIds = listOf("bob-1"),
            comunidadesActivas = listOf(commId),
            epochKeyManager = ekm
        )
        assertTrue(res is BuzonCiegoCripto.ResultadoDesenvolverSobre.Ok)
        assertArrayEquals(datos, (res as BuzonCiegoCripto.ResultadoDesenvolverSobre.Ok).payloadBytes)
    }

    @Test
    fun sobreV2_sinClavesCriptograficasRetornaNull_yNoUsaFallbackPredecible() {
        val tagUser = BuzonCiegoCripto.derivarTagBuzonUsuario("bob-1")
        val cifradorSinContacto = CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        assertEquals(
            null,
            BuzonCiegoCripto.envolverSobreV2Dm("secreto".toByteArray(), "bob-1", tagUser, cifradorSinContacto)
        )

        val commId = "0123456789abcdef0123456789abcdef"
        val tagComm = BuzonCiegoCripto.derivarTagComunidad(commId)
        assertEquals(
            null,
            BuzonCiegoCripto.envolverSobreV2Comunidad("post".toByteArray(), commId, tagComm, epochKeyManager = null)
        )
    }

    @Test
    fun corteLimpio_detectaVersionAntiguaYFutura() {
        val tag = BuzonCiegoCripto.derivarTagBuzonUsuario("bob-1")
        val legacyV1 = """{"id":"legacy","contenido":"texto plano"}""".toByteArray()
        assertEquals(
            BuzonCiegoCripto.ResultadoDesenvolverSobre.VersionAntiguaSinCifrar,
            BuzonCiegoCripto.desenvolverSobreV2(legacyV1, tag, listOf("bob-1"))
        )

        val futura = "ARE3\u0001datos".toByteArray()
        assertEquals(
            BuzonCiegoCripto.ResultadoDesenvolverSobre.AppPropiaDesactualizada,
            BuzonCiegoCripto.desenvolverSobreV2(futura, tag, listOf("bob-1"))
        )
    }
}
