package com.renea.arete_social.data.network.wifi

import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

internal class AutenticacionWifiLan(
    private val miId: String,
    private val clavePublica: () -> String,
    private val firmar: (ByteArray) -> String,
    private val verificar: (ByteArray, String, String) -> Boolean,
    private val validarPin: (String, String) -> Boolean?
) {
    data class Par(val id: String, val puerto: Int, val clave: String)

    fun conectar(
        input: DataInputStream,
        output: DataOutputStream,
        destino: String,
        miPuerto: Int,
        claveEsperada: String? = null
    ): String {
        val retoCliente = nuevoReto()
        output.writeUTF(SALUDO)
        output.writeUTF(miId)
        output.writeInt(miPuerto)
        output.writeUTF(retoCliente)
        output.flush()

        val idServidor = input.readUTF()
        check(idServidor == destino) { "La identidad del servidor LAN no coincide" }
        val retoServidor = leerReto(input)
        val datos = datos(miId, idServidor, miPuerto, retoCliente, retoServidor)
        val clave = verificarPar(input, idServidor, "servidor", datos)
        check(claveEsperada == null || clave == claveEsperada) { "Cambió la clave del par LAN" }
        escribirPrueba(output, "cliente", datos)
        check(input.readBoolean()) { "El servidor LAN no autenticó al cliente" }
        return clave
    }

    fun aceptar(input: DataInputStream, output: DataOutputStream): Par {
        val idCliente = input.readUTF()
        check(idCliente.isNotBlank() && idCliente != miId && idCliente.length <= 132)
        val puerto = input.readInt()
        check(puerto in 0..65_535)
        val retoCliente = leerReto(input)
        val retoServidor = nuevoReto()
        val datos = datos(idCliente, miId, puerto, retoCliente, retoServidor)
        output.writeUTF(miId)
        output.writeUTF(retoServidor)
        escribirPrueba(output, "servidor", datos)
        val clave = verificarPar(input, idCliente, "cliente", datos)
        output.writeBoolean(true)
        output.flush()
        return Par(idCliente, puerto, clave)
    }

    private fun escribirPrueba(output: DataOutputStream, lado: String, datos: String) {
        val clave = clavePublica()
        val firma = firmar(bytes(lado, datos))
        check(clave.isNotBlank() && firma.isNotBlank()) { "No se pudo firmar el saludo LAN" }
        output.writeUTF(clave)
        output.writeUTF(firma)
        output.flush()
    }

    private fun verificarPar(input: DataInputStream, id: String, lado: String, datos: String): String {
        val clave = input.readUTF()
        val firma = input.readUTF()
        check(clave.length in 1..1024 && firma.length in 1..512 &&
            validarPin(id, clave) != false && verificar(bytes(lado, datos), firma, clave)
        ) { "Firma o pin LAN no válido" }
        return clave
    }

    private fun datos(cliente: String, servidor: String, puerto: Int, retoCliente: String, retoServidor: String): String =
        "${cliente.length}:$cliente${servidor.length}:$servidor|$puerto|$retoCliente|$retoServidor"

    private fun bytes(lado: String, datos: String): ByteArray =
        "ARETE-LAN-v2|$lado|$datos".toByteArray(Charsets.UTF_8)

    private fun nuevoReto(): String = UUID.randomUUID().toString()

    private fun leerReto(input: DataInputStream): String =
        input.readUTF().also { check(it.length == 36 && UUID.fromString(it).toString() == it) { "Reto LAN no válido" } }

    companion object {
        const val SALUDO = "__ARETE_LAN_AUTH_V2__"
    }
}
