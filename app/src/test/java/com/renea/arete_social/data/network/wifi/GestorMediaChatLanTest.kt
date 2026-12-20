package com.renea.arete_social.data.network.wifi

import android.content.Context
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GestorMediaChatLanTest {

    private fun crearGestor(
        bloqueados: Set<String> = emptySet(),
        participantes: Set<String> = emptySet(),
        ahora: () -> Long = { 1_000_000L }
    ): Pair<GestorMediaChatLan, MessageRouter> {
        val context = mockk<Context>(relaxed = true)
        every { context.applicationContext } returns context
        val router = mockk<MessageRouter>(relaxed = true)
        every { router.todosLosPaquetesEntrantes() } returns emptyFlow()
        every { router.firmarPaquete(any()) } answers { firstArg() }
        coEvery { router.enviarPorTransporte(any(), any(), any()) } returns true

        val gestor = GestorMediaChatLan(
            context = context,
            router = router,
            miIdProveedor = { "user-a" },
            estaBloqueado = { it in bloqueados },
            esParticipanteChat = { _, uid -> uid in participantes },
            relojMs = ahora
        )
        return gestor to router
    }

    @Test
    fun `tercer dispositivo en misma LAN no puede descargar adjunto de DM`() = runTest {
        val (gestor, router) = crearGestor()
        val oferta = GestorMediaChatLan.Oferta(
            attachmentId = "att-dm-1",
            chatId = "local-dm-a-b",
            remitenteId = "user-a",
            destinatarioId = "user-b",
            sha256Cipher = "0".repeat(64),
            totalBytes = 100,
            totalChunks = 1,
            expiraEnMs = 2_000_000L
        )

        assertTrue(gestor.estaAutorizadoParaOferta(oferta, "user-b"))
        assertFalse(gestor.estaAutorizadoParaOferta(oferta, "user-intruso-lan"))

        // Si un intruso envía GET, el router nunca debe enviar nada
        gestor.procesarPaquete(
            PaqueteMesh(
                id = "req-1",
                chatId = "${GestorMediaChatLan.CHAT_PREFIX}att-dm-1",
                remitenteId = "user-intruso-lan",
                destinatarioId = "user-a",
                contenido = "GET|att-dm-1|0",
                timestamp = 1_000_000L
            )
        )
        coVerify(exactly = 0) { router.enviarPorTransporte(any(), any(), any()) }
    }

    @Test
    fun `usuario no miembro de comunidad es rechazado en LAN`() = runTest {
        val (gestor, _) = crearGestor(participantes = setOf("miembro-1"))
        val ofertaComunidad = GestorMediaChatLan.Oferta(
            attachmentId = "att-com-1",
            chatId = "sala-com-1",
            remitenteId = "user-a",
            destinatarioId = null,
            sha256Cipher = "0".repeat(64),
            totalBytes = 100,
            totalChunks = 1,
            expiraEnMs = 2_000_000L
        )

        assertTrue(gestor.estaAutorizadoParaOferta(ofertaComunidad, "miembro-1"))
        assertFalse(gestor.estaAutorizadoParaOferta(ofertaComunidad, "no-miembro-lan"))
    }

    @Test
    fun `oferta expirada, revocada o de usuario bloqueado es rechazada`() = runTest {
        var tiempo = 1_000_000L
        val (gestor, _) = crearGestor(bloqueados = setOf("user-bloqueado"), ahora = { tiempo })

        val oferta = GestorMediaChatLan.Oferta(
            attachmentId = "att-dm-2",
            chatId = "local-dm-a-b",
            remitenteId = "user-a",
            destinatarioId = "user-b",
            sha256Cipher = "0".repeat(64),
            totalBytes = 100,
            totalChunks = 1,
            expiraEnMs = 1_500_000L
        )

        assertFalse(gestor.estaAutorizadoParaOferta(oferta, "user-bloqueado"))

        oferta.revocada = true
        assertFalse(gestor.estaAutorizadoParaOferta(oferta, "user-b"))

        oferta.revocada = false
        tiempo = 2_000_000L // Expirada
        assertFalse(gestor.estaAutorizadoParaOferta(oferta, "user-b"))
    }
}
