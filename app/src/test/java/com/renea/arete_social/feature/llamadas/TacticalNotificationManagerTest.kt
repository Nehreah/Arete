package com.renea.arete_social.feature.llamadas

import com.renea.arete_social.domain.model.NotificacionTactica
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.domain.model.TipoNotificacionTactica
import com.renea.arete_social.domain.repository.ID_CHAT_GENERAL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TacticalNotificationManagerTest {

    @Test
    fun `deduplica por claveDedupe aunque el id UUID sea distinto`() {
        var ahora = 1_000_000L
        var elapsed = 10_000L
        var pitidos = 0
        val mgr = TacticalNotificationManager(
            context = null,
            onSonarTono = { _, _ -> pitidos++ },
            ahoraMs = { ahora },
            ahoraElapsedMs = { elapsed },
            esAppEnPrimerPlano = { true }
        )

        mgr.mostrarNotificacion(
            NotificacionTactica(
                tipo = TipoNotificacionTactica.MENSAJE,
                titulo = "MENSAJE",
                subtitulo = "Hola!",
                remitenteId = "user-1",
                remitenteNombre = "Ana",
                chatId = "local-dm-1",
                timestamp = ahora,
                claveDedupe = "msg:m-1"
            )
        )
        assertEquals(1, pitidos)
        assertEquals("Hola!", mgr.notificacionActiva.value?.subtitulo)

        // Llega el mismo mensaje otra vez con distinto UUID
        mgr.descartarNotificacion()
        elapsed += 10_000L
        ahora += 10_000L

        mgr.mostrarNotificacion(
            NotificacionTactica(
                tipo = TipoNotificacionTactica.MENSAJE,
                titulo = "MENSAJE",
                subtitulo = "Hola!",
                remitenteId = "user-1",
                remitenteNombre = "Ana",
                chatId = "local-dm-1",
                timestamp = ahora,
                claveDedupe = "msg:m-1"
            )
        )
        assertEquals(1, pitidos)
        assertNull(mgr.notificacionActiva.value)
    }

    @Test
    fun `suprime aviso generico Nuevo mensaje cuando ya llego el mensaje real`() {
        var ahora = 1_000_000L
        var elapsed = 10_000L
        var pitidos = 0
        val mgr = TacticalNotificationManager(
            context = null,
            onSonarTono = { _, _ -> pitidos++ },
            ahoraMs = { ahora },
            ahoraElapsedMs = { elapsed },
            esAppEnPrimerPlano = { true }
        )

        mgr.mostrarNotificacion(
            NotificacionTactica(
                tipo = TipoNotificacionTactica.MENSAJE,
                titulo = "MENSAJE",
                subtitulo = "¿Vienes hoy?",
                remitenteId = "user-1",
                remitenteNombre = "Ana",
                chatId = "local-dm-1",
                timestamp = ahora,
                claveDedupe = "msg:m-10"
            )
        )
        assertEquals("¿Vienes hoy?", mgr.notificacionActiva.value?.subtitulo)
        assertEquals(1, pitidos)

        // Llega el fallback legado "Nuevo mensaje"
        elapsed += 5_000L
        ahora += 5_000L
        mgr.mostrarNotificacion(
            NotificacionTactica(
                tipo = TipoNotificacionTactica.MENSAJE,
                titulo = "MENSAJE",
                subtitulo = "Nuevo mensaje",
                remitenteId = "user-1",
                remitenteNombre = "Ana",
                chatId = "local-dm-1",
                timestamp = ahora
            )
        )
        // No pisa el banner real ni suena de nuevo
        assertEquals("¿Vienes hoy?", mgr.notificacionActiva.value?.subtitulo)
        assertEquals(1, pitidos)
    }

    @Test
    fun `mismo chat usa el mismo notificationId para no acumular notificaciones`() {
        val mgr = TacticalNotificationManager(context = null)
        val n1 = NotificacionTactica(
            tipo = TipoNotificacionTactica.MENSAJE,
            titulo = "MENSAJE",
            subtitulo = "Uno",
            remitenteId = "user-1",
            remitenteNombre = "Ana",
            chatId = "local-dm-1"
        )
        val n2 = NotificacionTactica(
            tipo = TipoNotificacionTactica.MENSAJE,
            titulo = "MENSAJE",
            subtitulo = "Dos",
            remitenteId = "user-1",
            remitenteNombre = "Ana",
            chatId = "local-dm-1"
        )
        val otroChat = NotificacionTactica(
            tipo = TipoNotificacionTactica.MENSAJE,
            titulo = "MENSAJE",
            subtitulo = "Hola",
            remitenteId = "user-2",
            remitenteNombre = "Luis",
            chatId = "local-dm-2"
        )
        assertEquals(mgr.notificationIdPara(n1), mgr.notificationIdPara(n2))
        assertNotEquals(mgr.notificationIdPara(n1), mgr.notificationIdPara(otroChat))
    }

    @Test
    fun `suprime notificaciones del chat visible por chatId o interlocutor y limpia al abrir`() {
        val ahora = 1_000_000L
        val mgr = TacticalNotificationManager(
            context = null,
            ahoraMs = { ahora },
            ahoraElapsedMs = { 10_000L },
            esAppEnPrimerPlano = { true }
        )

        mgr.chatVisibleId = "user-1"
        mgr.mostrarNotificacion(
            NotificacionTactica(
                tipo = TipoNotificacionTactica.MENSAJE,
                titulo = "MENSAJE",
                subtitulo = "En DM abierto",
                remitenteId = "user-1",
                remitenteNombre = "Ana",
                chatId = "local-dm-1",
                timestamp = ahora,
                claveDedupe = "msg:1"
            )
        )
        assertNull(mgr.notificacionActiva.value)

        // Si el mismo usuario escribe en el chat general, sí notifica porque solo está abierto el DM
        mgr.mostrarNotificacion(
            NotificacionTactica(
                tipo = TipoNotificacionTactica.MENSAJE,
                titulo = "MENSAJE",
                subtitulo = "En general",
                remitenteId = "user-1",
                remitenteNombre = "Ana",
                chatId = ID_CHAT_GENERAL,
                timestamp = ahora,
                claveDedupe = "msg:2"
            )
        )
        assertEquals("En general", mgr.notificacionActiva.value?.subtitulo)

        // Al abrir el chat general se limpia el banner activo de ese chat
        mgr.cancelarNotificacionesDeChat(ID_CHAT_GENERAL)
        assertNull(mgr.notificacionActiva.value)
    }

    @Test
    fun `limita sonido en rafagas y deduplica solicitudes repetidas`() {
        var ahora = 1_000_000L
        var elapsed = 10_000L
        var pitidos = 0
        val mgr = TacticalNotificationManager(
            context = null,
            onSonarTono = { _, _ -> pitidos++ },
            ahoraMs = { ahora },
            ahoraElapsedMs = { elapsed },
            esAppEnPrimerPlano = { true }
        )

        mgr.mostrarNotificacion(
            NotificacionTactica(
                tipo = TipoNotificacionTactica.MENSAJE,
                titulo = "MENSAJE",
                subtitulo = "Msg 1",
                remitenteId = "user-1",
                remitenteNombre = "Ana",
                chatId = "local-dm-1",
                timestamp = ahora,
                claveDedupe = "msg:a"
            )
        )
        elapsed += 1_000L
        ahora += 1_000L
        mgr.mostrarNotificacion(
            NotificacionTactica(
                tipo = TipoNotificacionTactica.MENSAJE,
                titulo = "MENSAJE",
                subtitulo = "Msg 2",
                remitenteId = "user-1",
                remitenteNombre = "Ana",
                chatId = "local-dm-1",
                timestamp = ahora,
                claveDedupe = "msg:b"
            )
        )
        // Dos mensajes distintos en 1 segundo suenan una sola vez
        assertEquals(1, pitidos)

        // Solicitud repetida sin claveDedupe dentro del cooldown no suena ni cambia banner
        elapsed += 10_000L
        ahora += 10_000L
        mgr.mostrarNotificacion(
            NotificacionTactica(
                tipo = TipoNotificacionTactica.SOLICITUD_AMISTAD,
                titulo = "SOLICITUD DE AMISTAD",
                subtitulo = "Ana te envió una solicitud",
                remitenteId = "user-1",
                remitenteNombre = "Ana",
                timestamp = ahora
            )
        )
        assertEquals(2, pitidos)
        mgr.descartarNotificacion()

        elapsed += 5_000L
        ahora += 5_000L
        mgr.mostrarNotificacion(
            NotificacionTactica(
                tipo = TipoNotificacionTactica.SOLICITUD_AMISTAD,
                titulo = "SOLICITUD DE AMISTAD",
                subtitulo = "Ana te envió una solicitud",
                remitenteId = "user-1",
                remitenteNombre = "Ana",
                timestamp = ahora
            )
        )
        assertEquals(2, pitidos)
        assertNull(mgr.notificacionActiva.value)
    }

    @Test
    fun `canales de control P2P incluyen visitas, ambiente, encuentros y archivos LAN`() {
        assertTrue(ProtocoloCanalesMesh.esCanalP2P("encuentros-mesh"))
        assertTrue(ProtocoloCanalesMesh.esCanalP2P("visita-sync"))
        assertTrue(ProtocoloCanalesMesh.esCanalP2P("ambiente-sync"))
        assertTrue(ProtocoloCanalesMesh.esCanalP2P("com-files-lan:comunidad-1"))
    }
}
