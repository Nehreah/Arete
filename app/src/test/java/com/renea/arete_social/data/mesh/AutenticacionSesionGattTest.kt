package com.renea.arete_social.data.mesh

import com.renea.arete_social.data.crypto.GestorIdentidadEcdsa
import com.renea.arete_social.data.crypto.PinesIdentidad
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.testutils.FakeSharedPreferences
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutenticacionSesionGattTest {

    private fun crearNodoRouter(miId: String): Triple<GestorIdentidadEcdsa, PinesIdentidad, MessageRouterMesh> {
        val prefsId = FakeSharedPreferences()
        val prefsPines = FakeSharedPreferences()
        val gi = GestorIdentidadEcdsa(prefsOverride = prefsId)
        val pines = PinesIdentidad(prefsOverride = prefsPines)
        val router = MessageRouterMesh(
            usuarioIdProveedor = { miId },
            gestorIdentidad = gi,
            pinesIdentidad = pines
        )
        return Triple(gi, pines, router)
    }

    private fun crearAuth(router: MessageRouterMesh): AutenticacionSesionGatt =
        AutenticacionSesionGatt(
            clavePublica = { router.miClavePublicaEcdsa() },
            firmar = { router.firmarDatosSesionGatt(it) },
            verificar = { d, f, c -> router.verificarFirmaSesionGatt(d, f, c) },
            validarPin = { id, c -> router.validarPinSesionGatt(id, c) },
            coincidenIds = { a, b -> router.coincidenIdsPublic(a, b) }
        )

    @Test
    fun handshakeMutuoGattAutenticaAmbosLadosYFijaIdentidadPorEnlace() = runTest {
        val (_, _, routerCli) = crearNodoRouter("usr-alice")
        val (_, _, routerSrv) = crearNodoRouter("usr-bob")
        val authCli = crearAuth(routerCli)
        val authSrv = crearAuth(routerSrv)

        val macCli = "AA:BB:CC:DD:EE:01"
        val macSrv = "AA:BB:CC:DD:EE:02"

        val (desafio, helloJson) = authCli.iniciarHandshakeCliente("usr-alice", visible = true, esperadoId = "usr-bob")!!
        val (pendiente, challengeJson) = authSrv.procesarHelloServidor(macCli, "usr-bob", helloJson)!!
        val resChallenge = authCli.procesarChallengeCliente(desafio, challengeJson)
        assertNotNull(resChallenge)
        assertEquals("usr-bob", resChallenge!!.idServidor)
        assertTrue(routerCli.registrarSesionGattAutenticada(macSrv, resChallenge.idServidor, resChallenge.claveServidor))

        val par = authSrv.procesarResponseServidor(pendiente, "usr-bob", resChallenge.responseJson)
        assertNotNull(par)
        assertEquals("usr-alice", par!!.idCliente)
        assertTrue(par.visible)
        assertTrue(routerSrv.registrarSesionGattAutenticada(macCli, par.idCliente, par.claveCliente))
        assertTrue(authCli.confirmarOkCliente(desafio, resChallenge.retoServidor, par.okJson))

        assertEquals("usr-bob", routerCli.usuarioAutenticadoDe(macSrv))
        assertEquals("usr-alice", routerSrv.usuarioAutenticadoDe(macCli))

        routerCli.limpiarSesionGatt(macSrv)
        routerSrv.limpiarSesionGatt(macCli)
        assertNull(routerCli.usuarioAutenticadoDe(macSrv))
        assertNull(routerSrv.usuarioAutenticadoDe(macCli))
    }

    @Test
    fun rechazaReintentoConRetoDistintoYConflictoDePinGatt() = runTest {
        val (_, _, routerCli) = crearNodoRouter("usr-alice")
        val (giBob, _, routerSrv) = crearNodoRouter("usr-bob")
        val (giAtacante, _, _) = crearNodoRouter("usr-bob")
        val authCli = crearAuth(routerCli)
        val authSrv = crearAuth(routerSrv)

        val (_, hello1) = authCli.iniciarHandshakeCliente("usr-alice", visible = false)!!
        val (pendiente1, challenge1) = authSrv.procesarHelloServidor("11:22", "usr-bob", hello1)!!

        // Un reto de otra sesión no acepta la respuesta capturada de una sesión previa
        val (desafio2, hello2) = authCli.iniciarHandshakeCliente("usr-alice", visible = false)!!
        val (pendiente2, _) = authSrv.procesarHelloServidor("11:22", "usr-bob", hello2)!!
        assertNull(authCli.procesarChallengeCliente(desafio2, challenge1))

        val (desafio1, _) = authCli.iniciarHandshakeCliente("usr-alice", visible = false)!!
        assertNull(authCli.procesarChallengeCliente(desafio1, challenge1))
        val resReal = run {
            val (d, h) = authCli.iniciarHandshakeCliente("usr-alice", visible = false)!!
            val (_, ch) = authSrv.procesarHelloServidor("11:22", "usr-bob", h)!!
            authCli.procesarChallengeCliente(d, ch)!!
        }
        assertNull(authSrv.procesarResponseServidor(pendiente1, "usr-bob", resReal.responseJson))
        assertNull(authSrv.procesarResponseServidor(pendiente2, "usr-bob", resReal.responseJson))

        // Conflicto de pin: fijamos clave real de Bob y rechazamos clave suplantada
        assertTrue(routerCli.registrarSesionGattAutenticada("22:33", "usr-bob", giBob.obtenerClavePublicaBase64()!!))
        routerCli.pinesIdentidad_checkFallback(giBob.obtenerClavePublicaBase64()!!, giAtacante.obtenerClavePublicaBase64()!!)

        // Verificación directa del rechazo ante cambio de clave
        assertFalse(
            routerCli.registrarSesionGattAutenticada(
                "22:33",
                "usr-bob",
                giAtacante.obtenerClavePublicaBase64()!!
            )
        )
        assertNull(
            withTimeoutOrNull(100) {
                routerCli.enrutar(
                    PaqueteMesh(
                        id = "auth-no-rutear",
                        chatId = ProtocoloCanalesMesh.CANAL_GATT_AUTH,
                        remitenteId = "usr-bob",
                        destinatarioId = "usr-alice",
                        contenido = "{}"
                    ),
                    origenMac = "22:33"
                )
                routerCli.paquetesEntrantes(ProtocoloCanalesMesh.CANAL_GATT_AUTH).firstOrNull()
            }
        )
    }

    private fun MessageRouterMesh.pinesIdentidad_checkFallback(real: String, fake: String) {
        assertTrue(real != fake)
        assertTrue(validarPinSesionGatt("usr-bob", real))
        assertFalse(validarPinSesionGatt("usr-bob", fake))
    }
}
