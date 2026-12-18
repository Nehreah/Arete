package com.renea.arete_social.feature.mensajeria

import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.model.Mensaje
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RecepcionDelChatTest {
    @Test
    fun paraUnMensajeAjenoUsaLaClaveDelRemitenteYElContextoOriginal() = runTest {
        val cifrador = mockk<CifradorE2ee>()
        val mensaje = Mensaje(
            remitenteId = "remitente-ik", destinatarioId = "mi-ik", chatId = "chat-local",
            contenido = "ENC:v4:sobre"
        )
        every { cifrador.esCifrado(mensaje.contenido) } returns true
        every { cifrador.chatIdCifrado(mensaje.contenido) } returns "chat-original"
        every {
            cifrador.descifrar(mensaje.contenido, "clave-remitente", "yo", "remitente-ik", "mi-ik", "chat-original")
        } returns "hola"
        val recepcion = RecepcionDelChat(cifrador, "yo", { "par" }, { "otra-clave" }) { id ->
            assertEquals(mensaje.remitenteId, id)
            "clave-remitente"
        }

        assertEquals(RecepcionDelChat.ContenidoVisible("hola", cifrado = true), recepcion.mostrar(mensaje))
    }

    @Test
    fun elEcoPropioConsultaLaClaveDelDestinoYReintentaConLaClaveDisponible() = runTest {
        val cifrador = mockk<CifradorE2ee>()
        val mensaje = Mensaje(remitenteId = "yo", chatId = "chat", contenido = "ENC:v3:sobre")
        every { cifrador.esCifrado(mensaje.contenido) } returns true
        every { cifrador.chatIdCifrado(mensaje.contenido) } returns null
        every { cifrador.descifrar(mensaje.contenido, "clave", "yo", "yo", "par", "chat") } returns "mi mensaje"
        var claveDisponible: String? = null
        val recepcion = RecepcionDelChat(cifrador, "yo", { "par" }, { null }) { id ->
            assertEquals("par", id)
            claveDisponible
        }

        assertEquals(
            RecepcionDelChat.ContenidoVisible("[🔒 Mensaje cifrado E2EE]", cifrado = true),
            recepcion.mostrar(mensaje)
        )
        verify(exactly = 0) { cifrador.descifrar(any(), any(), any(), any(), any(), any()) }
        claveDisponible = "clave"
        assertEquals(RecepcionDelChat.ContenidoVisible("mi mensaje", cifrado = true), recepcion.mostrar(mensaje))
    }

    @Test
    fun avisaEnDirectosAjenosEnClaroYTraduceLosMensajesDeProtocolo() = runTest {
        val cifrador = mockk<CifradorE2ee>()
        every { cifrador.esCifrado(any()) } returns false
        val recepcion = RecepcionDelChat(cifrador, "yo", { "par" }, { null }) { error("No requiere clave") }
        val ajeno = recepcion.mostrar(Mensaje(remitenteId = "par", contenido = "hola"))
        val propio = recepcion.mostrar(Mensaje(remitenteId = "yo", contenido = "hola"))
        val solicitud = """{"type":"SOLICITUD_AMISTAD"}"""
        val protocolo = recepcion.mostrar(Mensaje(remitenteId = "par", contenido = solicitud))

        assertFalse(ajeno.cifrado)
        assertEquals("⚠️ [Sin cifrado E2EE] hola", ajeno.texto)
        assertEquals("hola", propio.texto)
        assertEquals(TextoMensaje.textoBurbuja(solicitud, esPropio = false), protocolo.texto)
    }
}
