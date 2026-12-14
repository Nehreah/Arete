package com.renea.arete_social.data.local

import com.renea.arete_social.data.local.moderacion.RepositorioModeracionLocal
import com.renea.arete_social.data.local.outbox.EstadoEnvioOutbox
import com.renea.arete_social.data.local.outbox.GestorOutboxLocal
import com.renea.arete_social.data.local.outbox.MensajeOutbox
import com.renea.arete_social.data.local.perfil.GestorInteresesUsuario
import com.renea.arete_social.domain.model.EstadoEntregaMensaje
import com.renea.arete_social.testutils.FakeSharedPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class AislamientoAlmacenesYCuotasTest {

    @Test
    fun cuotasYRetencionEnOutboxConservanPendientesOffline() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val outbox = GestorOutboxLocal(ctx)
        outbox.purgarTodo()
        val ahora = 2_000_000_000_000L

        try {
            // Antiguos confirmados y pendientes sin entregar
            outbox.guardarMensaje(
                MensajeOutbox("old-sent", "chat-1", "yo", "amigo", "v", ahora - 200 * 3_600_000L, EstadoEnvioOutbox.ENTREGADO)
            )
            outbox.guardarMensaje(
                MensajeOutbox("old-pend", "chat-1", "yo", "amigo", "pend", ahora - 300 * 3_600_000L, EstadoEnvioOutbox.PENDIENTE)
            )
            outbox.guardarMensaje(
                MensajeOutbox("old-ack", "chat-1", "yo", "amigo", "ack", ahora - 300 * 3_600_000L, EstadoEnvioOutbox.ACEPTADO_POR_ENLACE)
            )
            // 5 mensajes recientes confirmados en chat-1
            for (i in 1..5) {
                outbox.guardarMensaje(
                    MensajeOutbox("rec-$i", "chat-1", "yo", "amigo", "m$i", ahora - (10 - i) * 1000L, EstadoEnvioOutbox.ENTREGADO)
                )
            }
            // Otro chat con 3 recientes confirmados
            for (i in 1..3) {
                outbox.guardarMensaje(
                    MensajeOutbox("c2-$i", "chat-2", "yo", "amigo", "o$i", ahora - (4 - i) * 1000L, EstadoEnvioOutbox.ENTREGADO)
                )
            }

            val borradas = outbox.aplicarRetencionYCuotas(
                ahoraMs = ahora,
                maxHorasConfirmados = 48L,
                maxPorChat = 3,
                maxTotal = 4
            )
            assertTrue(borradas >= 5)

            val restantes = outbox.obtenerTodosLosMensajes().map { it.id }.toSet()
            assertTrue("PENDIENTE antiguo nunca debe purgarse", "old-pend" in restantes)
            assertTrue("ACEPTADO_POR_ENLACE nunca debe purgarse", "old-ack" in restantes)
            assertFalse("ENTREGADO viejo debe purgarse", "old-sent" in restantes)
            assertEquals("Solo 4 confirmados más recientes + 2 pendientes = 6", 6, restantes.size)
        } finally {
            outbox.purgarTodo()
            outbox.close()
        }
    }

    @Test
    fun aislamientoDeChatsYModeracionEInteresesEntreCuentas() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val outbox = GestorOutboxLocal(ctx)
        outbox.purgarTodo()
        val ahora = 2_000_000_000_000L

        try {
            outbox.guardarRecibido(
                MensajeOutbox("g-a", "sala_comun", "otro", null, "Para A", ahora, cuentaLocal = "cuenta-A")
            )
            outbox.guardarRecibido(
                MensajeOutbox("g-b", "sala_comun", "otro", null, "Para B", ahora + 1, cuentaLocal = "cuenta-B")
            )
            outbox.guardarMensaje(
                MensajeOutbox("dm-a", "local-dm-1", "cuenta-A", "amigo-1", "Hola 1", ahora + 2)
            )
            outbox.guardarMensaje(
                MensajeOutbox("dm-b", "local-dm-2", "cuenta-B", "amigo-2", "Hola 2", ahora + 3)
            )

            assertEquals(listOf("Para A"), outbox.obtenerMensajesPorChat("sala_comun", "cuenta-A").map { it.contenido })
            assertEquals(listOf("Para B"), outbox.obtenerMensajesPorChat("sala_comun", "cuenta-B").map { it.contenido })
            assertEquals(listOf("dm-a"), outbox.obtenerMensajesDirectosDeUsuario("cuenta-A").map { it.id })
            assertEquals(listOf("dm-b"), outbox.obtenerMensajesDirectosDeUsuario("cuenta-B").map { it.id })

            var cuentaActiva = "cuenta-A"
            val mod = RepositorioModeracionLocal(
                context = null,
                miUsuarioIdProveedor = { cuentaActiva },
                prefsOverride = FakeSharedPreferences()
            )
            mod.bloquearUsuario("usr-spam")
            assertTrue(mod.estaBloqueado("usr-spam"))

            cuentaActiva = "cuenta-B"
            assertFalse("El bloqueo de cuenta A no debe heredarse a cuenta B", mod.estaBloqueado("usr-spam"))
            assertTrue(mod.obtenerUsuariosBloqueados().isEmpty())

            GestorInteresesUsuario.inicializar(ctx)
            GestorInteresesUsuario.establecerUsuario("cuenta-A")
            GestorInteresesUsuario.agregarGustoPersonalizado("botánica")
            assertTrue("botánica" in GestorInteresesUsuario.intereses.value.gustosPersonalizados)

            GestorInteresesUsuario.limpiarSesion()
            GestorInteresesUsuario.establecerUsuario("cuenta-B")
            assertFalse(
                "Los intereses de cuenta A no deben filtrarse a cuenta B",
                "botánica" in GestorInteresesUsuario.intereses.value.gustosPersonalizados
            )
        } finally {
            GestorInteresesUsuario.limpiarSesion()
            outbox.purgarTodo()
            outbox.close()
        }
    }

    @Test
    fun outboxDistinguePublicadoDeReplicadoYRechazaConfirmsDeDm() = runBlocking {
        val ctx = RuntimeEnvironment.getApplication()
        val outbox = GestorOutboxLocal(ctx)
        outbox.purgarTodo()
        val ahora = 2_000_000_000_000L

        try {
            val grpMsg = MensajeOutbox(
                id = "grp-1",
                chatId = "sala_publica",
                remitenteId = "yo",
                destinatarioId = null,
                contenido = "Hola grupo",
                timestamp = ahora,
                estado = EstadoEnvioOutbox.PUBLICADO_POR_ENLACE
            )
            val dmMsg = MensajeOutbox(
                id = "dm-1",
                chatId = "local-dm-1",
                remitenteId = "yo",
                destinatarioId = "amigo",
                contenido = "Hola DM",
                timestamp = ahora,
                estado = EstadoEnvioOutbox.ACEPTADO_POR_ENLACE
            )
            outbox.guardarMensaje(grpMsg)
            outbox.guardarMensaje(dmMsg)
            assertEquals(listOf("grp-1", "dm-1").toSet(), outbox.obtenerPendientes("yo", 10).map { it.id }.toSet())

            assertEquals(EstadoEntregaMensaje.PUBLICADO, grpMsg.toDomain().estadoEntrega)
            assertEquals(EstadoEntregaMensaje.ACEPTADO_POR_ENLACE, dmMsg.toDomain().estadoEntrega)

            assertFalse(
                "Un DM nunca debe pasar a REPLICADO",
                outbox.confirmarReplicacionGrupo("dm-1", "yo", "local-dm-1")
            )
            assertFalse(
                "Un chat distinto no debe confirmar replicación",
                outbox.confirmarReplicacionGrupo("grp-1", "yo", "otro_chat")
            )
            assertTrue(outbox.confirmarReplicacionGrupo("grp-1", "yo", "sala_publica"))
            assertEquals(
                EstadoEntregaMensaje.REPLICADO,
                outbox.obtenerMensajePropio("grp-1", "yo")?.toDomain()?.estadoEntrega
            )
            assertFalse(
                "Confirmación repetida debe ser idempotente (false)",
                outbox.confirmarReplicacionGrupo("grp-1", "yo", "sala_publica")
            )
        } finally {
            outbox.purgarTodo()
            outbox.close()
        }
    }

    @Test
    fun `grupo conserva la entrega pendiente de otro miembro tras cerrar y abrir la base`() = runBlocking {
        val contexto = RuntimeEnvironment.getApplication()
        val mensaje = MensajeOutbox("g-offline", "grupo", "yo", contenido = "Hola", timestamp = System.currentTimeMillis())
        GestorOutboxLocal(contexto).use { outbox ->
            outbox.purgarTodo()
            outbox.guardarMensaje(mensaje)
            assertEquals(listOf("ana", "leo"), outbox.prepararDestinosGrupo("yo", mensaje.id, listOf("ana", "leo")))
            assertTrue(outbox.cerrarDestinoGrupo("yo", mensaje.id, "ana", mensaje.chatId))
        }
        GestorOutboxLocal(contexto).use { outbox ->
            try {
                assertEquals(mensaje.id, outbox.obtenerPendientes("yo", 10).single().id)
                assertEquals(listOf("leo"), outbox.prepararDestinosGrupo("yo", mensaje.id, listOf("ana", "leo")))
                assertTrue(outbox.cerrarDestinoGrupo("yo", mensaje.id, "leo", mensaje.chatId))
                assertTrue(outbox.obtenerPendientes("yo", 10).isEmpty())
            } finally {
                outbox.purgarTodo()
            }
        }
    }

    @Test
    fun `aceptacion de enlace y reintento atrasado no sustituyen el recibo de un directo`() = runBlocking {
        val mensaje = MensajeOutbox("dm-recibo", "local-dm-1", "yo", "amigo", "cifrado", 1000L)
        GestorOutboxLocal(RuntimeEnvironment.getApplication()).use { outbox ->
            outbox.purgarTodo()
            try {
                outbox.guardarMensaje(mensaje)
                outbox.registrarIntento(mensaje, aceptado = true)
                val enEspera = requireNotNull(outbox.obtenerMensajePropio(mensaje.id, "yo"))
                assertEquals(EstadoEnvioOutbox.ACEPTADO_POR_ENLACE, enEspera.estado)
                assertFalse(outbox.confirmarEntrega(mensaje.id, "yo", "otro"))
                assertTrue(outbox.confirmarEntrega(mensaje.id, "yo", "amigo"))
                outbox.registrarIntento(enEspera, aceptado = false)
                assertEquals(EstadoEnvioOutbox.ENTREGADO, outbox.obtenerMensajePropio(mensaje.id, "yo")?.estado)
                assertTrue(outbox.obtenerPendientes("yo", 10).isEmpty())
            } finally {
                outbox.purgarTodo()
            }
        }
    }

    @Test
    fun `un directo repetido se confirma sin duplicar el historial y un contenido distinto no lo sustituye`() = runBlocking {
        val mensaje = MensajeOutbox("dm-repetido", "local-dm-1", "amigo", "yo", "cifrado", 1000L)
        GestorOutboxLocal(RuntimeEnvironment.getApplication()).use { outbox ->
            outbox.purgarTodo()
            try {
                assertEquals(GestorOutboxLocal.RecepcionDirecta.NUEVO, outbox.confirmarRecepcionDirecta(mensaje, "yo"))
                assertEquals(GestorOutboxLocal.RecepcionDirecta.YA_GUARDADO, outbox.confirmarRecepcionDirecta(mensaje, "yo"))
                assertEquals(
                    GestorOutboxLocal.RecepcionDirecta.CONFLICTO,
                    outbox.confirmarRecepcionDirecta(mensaje.copy(contenido = "distinto"), "yo")
                )
                assertEquals(listOf(mensaje.contenido), outbox.obtenerMensajesPorChat(mensaje.chatId).map { it.contenido })
            } finally {
                outbox.purgarTodo()
            }
        }
    }
}
