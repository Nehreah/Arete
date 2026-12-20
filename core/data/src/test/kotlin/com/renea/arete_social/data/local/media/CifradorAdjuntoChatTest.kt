package com.renea.arete_social.data.local.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.security.GeneralSecurityException

class CifradorAdjuntoChatTest {

    @Test
    fun `cifrar y descifrar adjunto con mismo contexto funciona y oculta plaintext`() {
        val plain = "JPEG_DATA_SECRET_12345".toByteArray()
        val cek = CifradorAdjuntoChat.generarClaveContenido()
        val aad = CifradorAdjuntoChat.construirAad("att-1", "chat-dm-1", "user-a")

        val cipher = CifradorAdjuntoChat.cifrar(plain, cek, aad)
        assertFalse(cipher.decodeToString().contains("JPEG_DATA_SECRET"))
        assertNotEquals(CifradorAdjuntoChat.sha256Hex(plain), CifradorAdjuntoChat.sha256Hex(cipher))

        val recuperado = CifradorAdjuntoChat.descifrar(cipher, cek, aad)
        assertArrayEquals(plain, recuperado)
    }

    @Test(expected = GeneralSecurityException::class)
    fun `aad de otra conversacion rechaza descifrado`() {
        val plain = "contenido-privado".toByteArray()
        val cek = CifradorAdjuntoChat.generarClaveContenido()
        val aadOrigen = CifradorAdjuntoChat.construirAad("att-1", "chat-dm-1", "user-a")
        val cipher = CifradorAdjuntoChat.cifrar(plain, cek, aadOrigen)

        val aadOtraConv = CifradorAdjuntoChat.construirAad("att-1", "chat-dm-2", "user-a")
        CifradorAdjuntoChat.descifrar(cipher, cek, aadOtraConv)
    }

    @Test(expected = GeneralSecurityException::class)
    fun `archivo manipulado en transito es rechazado por GCM`() {
        val plain = "contenido-privado".toByteArray()
        val cek = CifradorAdjuntoChat.generarClaveContenido()
        val aad = CifradorAdjuntoChat.construirAad("att-1", "chat-dm-1", "user-a")
        val cipher = CifradorAdjuntoChat.cifrar(plain, cek, aad)

        cipher[cipher.lastIndex] = (cipher.last().toInt() xor 0xFF).toByte()
        CifradorAdjuntoChat.descifrar(cipher, cek, aad)
    }
}
