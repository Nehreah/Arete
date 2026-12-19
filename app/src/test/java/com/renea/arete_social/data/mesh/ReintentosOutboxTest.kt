package com.renea.arete_social.data.mesh

import com.renea.arete_social.data.local.outbox.GestorOutboxLocal
import com.renea.arete_social.data.local.outbox.MensajeOutbox
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.repository.ID_CHAT_GENERAL
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class ReintentosOutboxTest {
    @Test
    fun `al encolar con la bandeja dormida reintenta aunque no cambien los pares`() = runBlocking {
        val pares = MutableStateFlow(1)
        val intentos = Channel<String>(Channel.UNLIMITED)
        val consultaVacia = Channel<Unit>(Channel.CONFLATED)
        val mensaje = AtomicReference<MensajeOutbox?>(null)
        val proximo = AtomicReference<Long?>(null)
        val router = mockk<MessageRouter> {
            every { peersConectados } returns pares
            every { todosLosPaquetesEntrantes() } returns emptyFlow()
            coEvery { reenviarConConfirmacion(any()) } answers {
                intentos.trySend(firstArg<com.renea.arete_social.domain.mesh.PaqueteMesh>().id)
                false
            }
        }
        val outbox = mockk<GestorOutboxLocal>(relaxed = true) {
            coEvery { proximoVencimientoOutbox("yo") } answers {
                proximo.get().also { if (it == null) consultaVacia.trySend(Unit) }
            }
            coEvery { guardarMensaje(any()) } answers {
                mensaje.set(firstArg())
                proximo.set(0L)
            }
            coEvery { obtenerPendientes("yo", any(), null) } answers {
                if ((proximo.get() ?: Long.MAX_VALUE) <= System.currentTimeMillis()) listOfNotNull(mensaje.get())
                else emptyList()
            }
            coEvery { registrarIntento(any(), any(), any()) } answers {
                proximo.set(if (proximo.get() == 0L) System.currentTimeMillis() + 1_000L else null)
            }
        }
        val repo = RepositorioMensajesHibrido(router, { "yo" }, outbox)
        try {
            withTimeout(5_000L) { consultaVacia.receive() }
            repo.enviarMensaje(ID_CHAT_GENERAL, "yo", "hola", idMensaje = "m1", timestamp = null)
            withTimeout(5_000L) {
                assertEquals("m1", intentos.receive())
                assertEquals("m1", intentos.receive())
            }
        } finally {
            pares.value = 0
        }
    }
}
