package com.renea.arete_social.feature.llamadas

import com.renea.arete_social.data.crypto.EstadoVerificacionIdentidad
import com.renea.arete_social.data.crypto.GestorIdentidadEcdsa
import com.renea.arete_social.data.crypto.PinesIdentidad
import com.renea.arete_social.data.mesh.MessageRouterMesh
import com.renea.arete_social.domain.model.EstadoPublicoMichi
import com.renea.arete_social.testutils.FakeSharedPreferences
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class EstadoMichiUdpTest {
    @Test
    fun `solo acepta estados firmados sin cambios por el autor fijado`() = runBlocking {
        val autor = "contacto-emisor"
        val pines = PinesIdentidad(prefsOverride = FakeSharedPreferences())
        val identidad = GestorIdentidadEcdsa(prefsOverride = FakeSharedPreferences())
        val emisor = GestorLlamadasYAudio(usuarioIdActualProveedor = { autor })
        val receptor = GestorLlamadasYAudio(usuarioIdActualProveedor = { "contacto-receptor" })
        try {
            val publica = requireNotNull(identidad.obtenerClavePublicaBase64())
            pines.fijar(autor, publica, EstadoVerificacionIdentidad.VERIFICADO)
            val router = MessageRouterMesh(usuarioIdProveedor = { "contacto-receptor" }, pinesIdentidad = pines)
            emisor.conectarConMesh(router, gestorIdentidad = identidad)
            receptor.conectarConMesh(router, gestorIdentidad = identidad, pinesIdentidad = pines)

            val estados = mutableListOf<String?>()
            receptor.onEstadoMascotaRecibido = { id, estado, _ ->
                assertEquals(autor, id)
                estados.add(estado)
            }
            val ahora = System.currentTimeMillis()
            val original = JSONObject()
                .put("type", "ESTADO_MICHI").put("remitenteId", autor)
                .put("estado", "En camino").put("vence", ahora + 60_000)
                .put("revision", ahora).put("ts", ahora).put("nonce", "estado-1")
            receptor.procesarPaqueteJsonWifi(original.toString())

            val firmado = requireNotNull(emisor.intentarFirmarJsonUdp(original))
            receptor.procesarPaqueteJsonWifi(JSONObject(firmado).put("estado", "Otro estado").toString())
            receptor.procesarPaqueteJsonWifi(JSONObject(firmado).put("vence", ahora + 120_000).toString())
            receptor.procesarPaqueteJsonWifi(JSONObject(firmado).put("revision", ahora + 1).toString())
            receptor.procesarPaqueteJsonWifi(JSONObject(firmado).put("remitenteId", "otro-contacto").toString())
            assertEquals(emptyList<String?>(), estados)

            receptor.procesarPaqueteJsonWifi(firmado)
            receptor.procesarPaqueteJsonWifi(firmado)
            assertEquals(listOf("En camino"), estados)
        } finally {
            emisor.cerrar()
            receptor.cerrar()
        }
    }

    @Test
    fun `la baja impide restaurar el estado anterior al recrear el receptor`() {
        val app = RuntimeEnvironment.getApplication()
        val autor = "contacto-emisor"
        val revision = System.currentTimeMillis()
        val anterior = EstadoPublicoMichi(revision, "En camino", revision + 60_000)
        val baja = EstadoPublicoMichi(revision + 1, "", 0L)
        val primero = GestorLlamadasYAudio(context = app, usuarioIdActualProveedor = { "contacto-receptor" })
        primero.recibirEstadoMascotaAutenticado(autor, anterior)
        primero.recibirEstadoMascotaAutenticado(autor, baja)
        primero.cerrar()

        val reabierto = GestorLlamadasYAudio(context = app, usuarioIdActualProveedor = { "contacto-receptor" })
        try {
            val recibidos = mutableListOf<String?>()
            reabierto.onEstadoMascotaRecibido = { _, texto, _ -> recibidos.add(texto) }
            reabierto.recibirEstadoMascotaAutenticado(autor, anterior)
            reabierto.recibirEstadoMascotaAutenticado(autor, anterior.copy(revision = revision + 2))
            assertEquals(listOf("En camino"), recibidos)
        } finally {
            reabierto.cerrar()
        }
    }
}
