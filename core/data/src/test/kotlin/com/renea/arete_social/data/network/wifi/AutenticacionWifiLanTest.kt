package com.renea.arete_social.data.network.wifi

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutenticacionWifiLanTest {
    private class Identidad(val id: String) {
        private val par = KeyPairGenerator.getInstance("EC")
            .apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val publica: String = Base64.getEncoder().encodeToString(par.public.encoded)

        fun autenticacion(pin: (String, String) -> Boolean?) = AutenticacionWifiLan(
            id, { publica },
            { datos ->
                val firma = Signature.getInstance("SHA256withECDSA").apply {
                    initSign(par.private)
                    update(datos)
                }
                Base64.getEncoder().encodeToString(firma.sign())
            },
            { datos, firma, publica ->
                val clave = KeyFactory.getInstance("EC")
                    .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publica)))
                Signature.getInstance("SHA256withECDSA").apply {
                    initVerify(clave)
                    update(datos)
                }.verify(Base64.getDecoder().decode(firma))
            },
            pin
        )
    }

    @Test
    fun ambasIdentidadesSeVerificanYElPuertoQuedaLigadoAlSaludo() {
        val (cliente, servidor) = intercambiar(rechazarServidor = false)
        assertTrue(cliente.getOrThrow().isNotBlank())
        assertEquals("ana", servidor.getOrThrow().id)
        assertEquals(4711, servidor.getOrThrow().puerto)
        assertTrue(servidor.getOrThrow().clave.isNotBlank())
    }

    @Test
    fun unPinDeServidorDistintoNoEstableceElEnlace() {
        val (cliente, servidor) = intercambiar(rechazarServidor = true)
        assertTrue(cliente.isFailure)
        assertTrue(servidor.isFailure)
    }

    @Test
    fun rechazaSiCambiaLaClaveEsperadaDelParLan() {
        val (cliente, servidor) = intercambiar(rechazarServidor = false, claveEsperada = "otra-clave")
        assertTrue(cliente.isFailure)
        assertTrue(servidor.isFailure)
    }

    private fun intercambiar(
        rechazarServidor: Boolean,
        claveEsperada: String? = null
    ): Pair<Result<String>, Result<AutenticacionWifiLan.Par>> =
        runBlocking(Dispatchers.IO) {
            val ana = Identidad("ana")
            val leo = Identidad("leo")
            val loopback = InetAddress.getLoopbackAddress()
            ServerSocket(0, 1, loopback).use { escucha ->
                escucha.soTimeout = 5_000
                val servidor = async {
                    runCatching {
                        escucha.accept().use { socket ->
                            socket.soTimeout = 5_000
                            val entrada = DataInputStream(socket.getInputStream())
                            assertEquals(AutenticacionWifiLan.SALUDO, entrada.readUTF())
                            leo.autenticacion { id, clave -> id == "ana" && clave == ana.publica }
                                .aceptar(entrada, DataOutputStream(socket.getOutputStream()))
                        }
                    }
                }
                val cliente = runCatching {
                    Socket(loopback, escucha.localPort).use { socket ->
                        socket.soTimeout = 5_000
                        ana.autenticacion { id, clave -> !rechazarServidor && id == "leo" && clave == leo.publica }
                            .conectar(
                                DataInputStream(socket.getInputStream()),
                                DataOutputStream(socket.getOutputStream()),
                                "leo",
                                4711,
                                claveEsperada = claveEsperada
                            )
                    }
                }
                cliente to servidor.await()
            }
        }
}
