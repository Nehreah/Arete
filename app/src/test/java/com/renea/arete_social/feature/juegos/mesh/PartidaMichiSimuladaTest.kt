package com.renea.arete_social.feature.juegos.mesh

import com.renea.arete_social.data.mesh.RouterFalso
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.feature.juegos.JuegoMichiId
import com.renea.arete_social.feature.juegos.partida.AdmisionRetosMichi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PartidaMichiSimuladaTest {
    @Test
    fun `un tercer juego completa una partida con dos pares simulados por BLE`() = runTest {
        jugar(RutaLocalJuego.BLUETOOTH)
    }

    @Test
    fun `un tercer juego completa una partida con dos pares simulados por LAN`() = runTest {
        jugar(RutaLocalJuego.WIFI)
    }

    private suspend fun TestScope.jugar(ruta: RutaLocalJuego) {
        val anfitriona = Par("ana", ruta)
        val invitado = Par("beto", ruta)
        anfitriona.router.destino = invitado
        invitado.router.destino = anfitriona
        assertEquals(invitado.id, anfitriona.descubrir().single().usuarioId)
        assertEquals(anfitriona.id, invitado.descubrir().single().usuarioId)
        assertEquals(setOf(ruta), invitado.descubrir().single().enlaces)

        val avisos = mutableListOf<AvisoInvitacionMichi>()
        val receptor = ReceptorInvitacionesMichi(
            invitado.router, mapOf(CANAL to lector), backgroundScope,
            bloqueado = { false }, relojMonotono = { testScheduler.currentTime },
            avisar = avisos::add, retirarTodos = {}
        )
        receptor.iniciar(invitado.id)
        try {
            val entradaAnfitriona = anfitriona.canal.entrantes().produceIn(backgroundScope)
            runCurrent()
            assertTrue(anfitriona.enviar("mensaje-invitacion", "invitar"))
            runCurrent()
            val aviso = avisos.single() as AvisoInvitacionMichi.Nueva
            val apertura = requireNotNull(aviso.idApertura)
            val invitacion = requireNotNull(receptor.consultar(apertura, invitado.id))
            assertEquals(juego, invitacion.modo.juego)

            val entradaInvitado = invitado.canal.entrantes(invitacion.paquete).produceIn(backgroundScope)
            runCurrent()
            val reto = RetoLocalSeleccionado(invitacion.paquete, SESION)
            val restaurado = entradaInvitado.tryReceive().getOrThrow()
            assertTrue(reto.coincide(SESION, restaurado.remitenteId))
            assertEquals("invitar", restaurado.contenido)
            val admision = AdmisionRetosMichi { testScheduler.currentTime }
            assertEquals(
                AdmisionRetosMichi.Decision.PREPARAR_INVITACION,
                admision.evaluar(SESION, restaurado.remitenteId, sesionActiva = null)
            )
            assertTrue(entradaAnfitriona.tryReceive().isFailure)

            // La apertura solo restaura la invitación. Esta llamada representa pulsar «Aceptar».
            assertTrue(invitado.enviar("mensaje-aceptacion", "aceptar"))
            runCurrent()
            assertEquals("aceptar", entradaAnfitriona.tryReceive().getOrThrow().contenido)

            // El juego ficticio suma dos jugadas, una de cada par.
            assertTrue(anfitriona.enviar("jugada-ana", "2"))
            runCurrent()
            val puntosAna = entradaInvitado.tryReceive().getOrThrow().contenido.toInt()
            assertTrue(invitado.enviar("jugada-beto", "3"))
            runCurrent()
            val puntosBeto = entradaAnfitriona.tryReceive().getOrThrow().contenido.toInt()
            assertEquals(5, puntosAna + puntosBeto)

            assertTrue(anfitriona.enviar("mensaje-salida", "salir"))
            runCurrent()
            assertEquals("salir", entradaInvitado.tryReceive().getOrThrow().contenido)
            admision.registrarCierre(SESION)
            assertNull(receptor.consultar(apertura, invitado.id))
            assertEquals(AdmisionRetosMichi.Decision.IGNORAR, admision.evaluar(SESION, anfitriona.id, null))
            assertEquals(AvisoInvitacionMichi.Retirada(aviso.clave), avisos.last())

            anfitriona.router.destino = null
            invitado.router.destino = null
            assertTrue(invitado.descubrir().isEmpty())
            assertFalse(invitado.enviar("mensaje-tardio", "4", destinatario = anfitriona.id))
        } finally {
            receptor.detener()
        }
    }

    private class Par(val id: String, private val ruta: RutaLocalJuego) {
        val router = RouterPar(ruta)
        val canal = CanalLocalJuegoMichi(router, CANAL) { id }

        fun descubrir(): List<ParLocalJuego> {
            val otro = router.destino ?: return emptyList()
            val observacion = Dispositivo(
                id = "${ruta.canales.single()}:${otro.id}", nombre = otro.id, usuarioId = otro.id,
                señal = -50, ultimaConexion = 0, distanciaMetros = null, ubicacion = null
            )
            return fusionarParesDeRadio(
                bluetooth = listOf(observacion).filter { ruta == RutaLocalJuego.BLUETOOTH },
                wifi = listOf(observacion).filter { ruta == RutaLocalJuego.WIFI },
                miId = id, resolverNombre = { null }, canalesDePeer = { ruta.canales }
            )
        }

        suspend fun enviar(mensaje: String, contenido: String, destinatario: String = requireNotNull(router.destino).id) =
            canal.enviar(id, destinatario, mensaje, contenido, ruta)
    }

    private class RouterPar(
        private val ruta: RutaLocalJuego,
        private val interno: RouterFalso = RouterFalso()
    ) : MessageRouter by interno {
        var destino: Par? = null

        override fun firmarPaquete(paquete: PaqueteMesh) =
            paquete.copy(firma = "firma-simulada", clavePublicaRemitente = "clave-simulada")

        override suspend fun enviarPorTransporte(
            destinatarioId: String,
            paquete: PaqueteMesh,
            canalesPermitidos: Set<String>?
        ): Boolean {
            val par = destino ?: return false
            if (destinatarioId != par.id || canalesPermitidos != ruta.canales) return false
            par.router.interno.entrantes.emit(paquete)
            return true
        }
    }

    companion object {
        private const val CANAL = "juego-suma-prueba"
        private const val SESION = "primera-partida"
        private val juego = JuegoMichiId(CANAL)
        private val modo = ModoInvitacionMichi(juego, "Suma de prueba") { true }
        private val lector = LectorInvitacionMichi { paquete, remitente, _ ->
            val clave = ClaveInvitacionMichi(CANAL, remitente, SESION)
            when (paquete.contenido) {
                "invitar" -> AvisoInvitacionMichi.Nueva(clave, modo, "Ana")
                "salir" -> AvisoInvitacionMichi.Retirada(clave)
                else -> null
            }
        }
    }
}
