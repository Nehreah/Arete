package com.renea.arete_social.data.event

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.data.local.room.AppLocalDatabase
import com.renea.arete_social.data.local.room.entity.EventEntity
import com.renea.arete_social.data.mesh.GestorEventosBle
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.mesh.PeerConnection
import com.renea.arete_social.domain.model.EstadoSolicitudAsistencia
import java.util.UUID
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RsvpDuraderoAndroidTest {
    @Test
    fun conservaLasSolicitudesYReintentaSinAplicarDosVecesNiAceptarUnaAltaObsoleta() = runBlocking<Unit> {
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val nombre = "rsvp-prueba-${UUID.randomUUID()}.db"
        val evento = EventEntity(
            id = "evento-publico", organizerIkHex = "leo", title = "Taller", description = "",
            dateTimeMs = System.currentTimeMillis() + 60_000L, privacy = "PUBLICO"
        )
        val baseOrganizador = Room.inMemoryDatabaseBuilder(contexto, AppLocalDatabase::class.java).build()
        val redOrganizador = RouterDePrueba()
        val organizador = GestorEventosBle(baseOrganizador, redOrganizador, { "leo" }, esAmigo = { false })
        try {
            val primeraBase = Room.databaseBuilder(contexto, AppLocalDatabase::class.java, nombre).build()
            try {
                primeraBase.eventDao().upsertEvent(evento)
                val repo = RepositorioEventosLocalFirst(
                    EventRepositoryLocal(primeraBase, IdentityManager()), primeraBase, miUsuarioId = { "ana" }
                )
                repo.unirse(evento.id, "ana")
                assertEquals(EstadoSolicitudAsistencia.ALTA_PENDIENTE, repo.obtenerPorId(evento.id)?.solicitudAsistencia)
                assertEquals(listOf(evento.id), repo.listarMisEventos("ana").map { it.id })
                assertTrue(primeraBase.eventParticipantDao().getParticipants(evento.id).isEmpty())
                assertTrue(primeraBase.eventRsvpDao().pendientes("otra-cuenta").isEmpty())
            } finally {
                primeraBase.close()
            }

            baseOrganizador.eventDao().upsertEvent(evento)
            organizador.iniciar()
            val reabierta = Room.databaseBuilder(contexto, AppLocalDatabase::class.java, nombre).build()
            val redAsistente = RouterDePrueba()
            val asistente = GestorEventosBle(reabierta, redAsistente, { "ana" }, esAmigo = { false })
            val repo = RepositorioEventosLocalFirst(
                EventRepositoryLocal(reabierta, IdentityManager()), reabierta,
                gestorEventosBleProveedor = { asistente }, miUsuarioId = { "ana" }
            )
            try {
                asistente.iniciar()
                val alta = redAsistente.siguiente("EVT_RSVP_V2:")
                redOrganizador.entrar(alta)
                val reciboPerdido = redOrganizador.siguiente("EVT_RSVP_ACK:")
                assertEquals(2L, baseOrganizador.eventDao().getEvent(evento.id)?.version)
                assertEquals("ana", baseOrganizador.eventParticipantDao().getParticipants(evento.id).single().usuarioId)
                assertEquals(EstadoSolicitudAsistencia.ALTA_PENDIENTE, repo.obtenerPorId(evento.id)?.solicitudAsistencia)

                asistente.reintentarRsvp()
                val reintento = redAsistente.siguiente("EVT_RSVP_V2:")
                assertEquals(alta.contenido, reintento.contenido)
                assertNotEquals(alta.id, reintento.id)
                redOrganizador.entrar(reintento)
                val reciboRepetido = redOrganizador.siguiente("EVT_RSVP_ACK:")
                assertEquals(reciboPerdido.contenido, reciboRepetido.contenido)
                assertEquals(2L, baseOrganizador.eventDao().getEvent(evento.id)?.version)

                repo.salir(evento.id, "ana")
                val baja = redAsistente.siguiente("EVT_RSVP_V2:")
                assertNotEquals(alta.contenido, baja.contenido)
                redAsistente.entrar(reciboPerdido)
                redOrganizador.entrar(baja)
                val reciboBaja = redOrganizador.siguiente("EVT_RSVP_ACK:")
                redAsistente.entrar(reciboBaja)
                assertEquals(3L, baseOrganizador.eventDao().getEvent(evento.id)?.version)
                assertTrue(baseOrganizador.eventParticipantDao().getParticipants(evento.id).isEmpty())
                val confirmada = withTimeout(15_000L) {
                    repo.observarEvento(evento.id).first { it?.solicitudAsistencia == EstadoSolicitudAsistencia.BAJA_CONFIRMADA }
                }
                assertFalse(requireNotNull(confirmada).asistenciaElegida(asisteEnLista = true))
                assertTrue(reabierta.eventRsvpDao().pendientes("ana").isEmpty())

                redOrganizador.entrar(alta.copy(id = UUID.randomUUID().toString()))
                redOrganizador.siguiente("EVT_RSVP_ACK:")
                assertEquals(3L, baseOrganizador.eventDao().getEvent(evento.id)?.version)
                assertTrue(baseOrganizador.eventParticipantDao().getParticipants(evento.id).isEmpty())
            } finally {
                asistente.detener()
                reabierta.close()
            }
        } finally {
            organizador.detener()
            baseOrganizador.close()
            contexto.deleteDatabase(nombre)
        }
    }

    private class RouterDePrueba : MessageRouter {
        private val entrada = Channel<PaqueteMesh>(Channel.UNLIMITED)
        private val salida = Channel<PaqueteMesh>(Channel.UNLIMITED)
        override val peersConectados = MutableStateFlow(1)

        suspend fun entrar(paquete: PaqueteMesh) = entrada.send(paquete)
        suspend fun siguiente(prefijo: String): PaqueteMesh = withTimeout(15_000L) {
            salida.receiveAsFlow().first { it.contenido.startsWith(prefijo) }
        }

        override suspend fun reenviar(paquete: PaqueteMesh) { salida.send(paquete) }
        override suspend fun enviarADestino(destinatarioId: String, paquete: PaqueteMesh): Boolean {
            salida.send(paquete)
            return true
        }

        override fun todosLosPaquetesEntrantes() = entrada.receiveAsFlow()
        override fun paquetesEntrantes(chatId: String) = emptyFlow<PaqueteMesh>()
        override fun paquetesParaMi(miId: String) = emptyFlow<PaqueteMesh>()
        override suspend fun enrutar(paquete: PaqueteMesh, origenMac: String?) = entrar(paquete)
        override fun registrarPeer(peer: PeerConnection) = Unit
        override fun removerPeer(dispositivoId: String) = Unit
    }
}
