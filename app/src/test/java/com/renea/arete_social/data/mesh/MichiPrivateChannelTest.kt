package com.renea.arete_social.data.mesh

import com.renea.arete_social.data.crypto.*
import com.renea.arete_social.domain.mesh.*
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.testutils.FakeSharedPreferences
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class MichiPrivateChannelTest {
    @Test fun `direct channel only accepts authenticated encrypted traffic during explicit session`() = runTest {
        val local = "local-user"
        val remote = "remote-user"
        val a = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val b = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val bKey = requireNotNull(b.obtenerClavePublicaBase64())
        val pins = PinesIdentidad(prefsOverride = FakeSharedPreferences()).apply {
            fijar(remote, bKey, EstadoVerificacionIdentidad.VERIFICADO)
        }
        val ca = CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        val cb = CifradorE2eeAndroid(prefsOverride = FakeSharedPreferences())
        val aEnc = ca.obtenerClavePublicaPropia(local)
        val bEnc = cb.obtenerClavePublicaPropia(remote)
        ca.guardarClavePublicaConocida(remote, bEnc, "verificado")
        val router = MessageRouterMesh({ local }, a, pins, cifradorE2ee = ca)
        val sent = mutableListOf<PaqueteMesh>()
        val origin = "wifi:$remote"
        val peer = object : PeerConnection {
            override val dispositivo = Dispositivo(origin, "Test", null, 0, remote, null)
            override suspend fun conectar() = true
            override suspend fun desconectar() {}
            override suspend fun enviar(paquete: PaqueteMesh): Boolean { sent.add(paquete); return true }
            override fun observarPaquetes() = emptyFlow<PaqueteMesh>()
            override fun estaConectado() = true
        }
        router.registrarPeer(peer)
        fun sign(p: PaqueteMesh) = p.copy(firma = b.firmar(p.datosFirmados()), clavePublicaRemitente = bKey)
        val ping = sign(PaqueteMesh(UUID.randomUUID().toString(), "DIRECTO", remote, local, "[PING_DIRECTO]", ttl = 1))
        assertTrue(router.verificarPresenciaGatt(ping, origin))
        val received = mutableListOf<String>()
        var permitted = true
        val channel = MichiPrivateChannel.ID
        fun incoming() = sign(PaqueteMesh(UUID.randomUUID().toString(), channel, remote, local,
            cb.cifrar("test", aEnc, remote, local, channel), ttl = 1))
        router.enrutar(incoming(), origin)
        assertTrue(received.isEmpty())
        val session = requireNotNull(router.abrirMichiPrivado(local, remote, { permitted }) { received.add(it) })
        val p = incoming()
        router.enrutar(p.copy(ttl = 2), origin)
        router.enrutar(p.copy(contenido = "plaintext"), origin)
        router.recibirDesdeRelay(p)
        assertTrue(received.isEmpty())
        router.enrutar(p, origin)
        router.enrutar(p, origin)
        assertEquals(listOf("test"), received)
        assertFalse(router.enviarPorTransporte(remote, p))
        assertFalse(router.reenviarLocal(p))
        assertFalse(router.reenviarConConfirmacion(p))
        assertTrue(sent.isEmpty())
        assertTrue(session.transmit("response"))
        val out = sent.single()
        assertEquals("response", cb.descifrarVerificado(out.contenido, aEnc, remote, local, remote, channel))
        assertTrue(a.verificarFirma(out.datosFirmados(), requireNotNull(out.firma), requireNotNull(out.clavePublicaRemitente)))
        permitted = false
        assertFalse(session.transmit("denied"))
        permitted = true
        assertFalse(session.transmit("still denied"))
        val replacement = requireNotNull(router.abrirMichiPrivado(local, remote, { permitted }) {})
        assertFalse(session.transmit("stale"))
        session.close()
        assertTrue(replacement.live())
        replacement.close()
        router.reiniciar()
        assertFalse(session.transmit("closed"))
    }
}
