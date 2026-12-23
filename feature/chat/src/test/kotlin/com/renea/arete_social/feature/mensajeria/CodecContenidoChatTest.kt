package com.renea.arete_social.feature.mensajeria

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecContenidoChatTest {

    @Test
    fun `codificar y decodificar evento v2 preserva dos puntos, saltos de linea, URLs y emojis`() {
        val payload = CodecContenidoChat.codificarEvento(
            eventoId = "ev-123",
            titulo = "Café: 18:30 ☕🇨🇴",
            fechaMs = 1_800_000_000_000L,
            descripcion = "Link: https://ejemplo.org/a:b\nTraer buena energía 👨🏽‍💻",
            zonaHoraria = "America/Bogota"
        )

        val decodificado = CodecContenidoChat.decodificar(payload)
        assertTrue(decodificado is ContenidoChat.ReferenciaEvento)
        val ev = decodificado as ContenidoChat.ReferenciaEvento
        assertEquals("ev-123", ev.eventoId)
        assertEquals("Café: 18:30 ☕🇨🇴", ev.titulo)
        assertEquals(1_800_000_000_000L, ev.fechaMs)
        assertTrue(ev.descripcion.contains("https://ejemplo.org/a:b\nTraer buena energía 👨🏽‍💻"))
        assertEquals("America/Bogota", ev.zonaHoraria)
        assertFalse(ev.esFormatoLegado)
    }

    @Test
    fun `decodificar tarjetas historicas mantiene compatibilidad`() {
        val com = CodecContenidoChat.decodificar("[CARD_COMUNIDAD:c1:Lectura:Pública:Nos vemos 19:00]")
        assertTrue(com is ContenidoChat.ReferenciaComunidad)
        com as ContenidoChat.ReferenciaComunidad
        assertEquals("c1", com.comunidadId)
        assertEquals("Lectura", com.nombre)
        assertEquals("Pública", com.tipo)
        assertEquals("Nos vemos 19:00", com.descripcion)
        assertTrue(com.esFormatoLegado)

        val ev = CodecContenidoChat.decodificar("[CARD_EVENTO:e1:Encuentro:1700000000000:Descripción]")
        assertTrue(ev is ContenidoChat.ReferenciaEvento)
        ev as ContenidoChat.ReferenciaEvento
        assertEquals("e1", ev.eventoId)
        assertEquals("Encuentro", ev.titulo)
        assertEquals(1700000000000L, ev.fechaMs)
        assertTrue(ev.esFormatoLegado)
    }

    @Test
    fun `version desconocida y json corrupto devuelven Desconocido sin lanzar excepcion`() {
        val futuro = "${CodecContenidoChat.PREFIJO_CARD_V2}{\"v\":99,\"type\":\"future\",\"entityId\":\"x\"}"
        val corrupto = "${CodecContenidoChat.PREFIJO_CARD_V2}{no-es-json"

        val d1 = CodecContenidoChat.decodificar(futuro)
        val d2 = CodecContenidoChat.decodificar(corrupto)

        assertTrue(d1 is ContenidoChat.Desconocido)
        assertTrue(d2 is ContenidoChat.Desconocido)
        assertEquals("🧩 Contenido compartido", TextoMensaje.vistaPrevia(futuro))
    }

    @Test
    fun `truncarGrafemas no rompe secuencias ZWJ ni pares sustitutos`() {
        val texto = "Hola 👨🏽‍💻🇨🇴 mundo"
        // Cortar justo en medio del emoji compuesto no debe dejar surrogates sueltos
        val truncado = CodecContenidoChat.truncarGrafemas(texto, 7)
        assertFalse(Character.isHighSurrogate(truncado.last()))
        assertEquals("Hola ", truncado)
    }

    @Test
    fun `vistaPrevia muestra titulo amigable para tarjeta v2`() {
        val payload = CodecContenidoChat.codificarComunidad("c9", "Club Python", "Abierta", "Charlas semanales")
        assertEquals("🏛️ Comunidad: Club Python", TextoMensaje.vistaPrevia(payload))
    }

    @Test
    fun `codificar y decodificar media_ref preserva metadatos y cek sin exponer rutas`() {
        val payload = CodecContenidoChat.codificarMedia(
            attachmentId = "att-foto-1",
            mime = "image/jpeg",
            bytes = 250_000L,
            sha256Plain = "a".repeat(64),
            sha256Cipher = "b".repeat(64),
            width = 1280,
            height = 720,
            cekBase64 = "Y2VrLXNlY3JldGE="
        )
        val dec = CodecContenidoChat.decodificar(payload) as ContenidoChat.ReferenciaMultimedia
        assertEquals("att-foto-1", dec.attachmentId)
        assertEquals("image/jpeg", dec.mime)
        assertEquals(250_000L, dec.bytes)
        assertEquals(1280, dec.width)
        assertEquals(720, dec.height)
        assertEquals("Y2VrLXNlY3JldGE=", dec.cekBase64)
        assertFalse(dec.esVideo)
        assertEquals("📷 Foto", TextoMensaje.vistaPrevia(payload))
        assertEquals(payload, TextoMensaje.textoBurbuja(payload, esPropio = true))
    }
}
