package com.renea.arete_social.feature.juegos.mesh

import com.renea.arete_social.domain.model.Dispositivo
import com.renea.arete_social.domain.model.Ubicacion
import org.junit.Assert.assertEquals
import org.junit.Test

class DescubrimientoJuegosMichiTest {
    @Test
    fun `fusiona observaciones BLE y LAN sin confundir deteccion con enlace`() {
        val bluetooth = dispositivo("ble:par", usuario = "AA-BB", nombre = "Compañera", rssi = -56)
        val wifi = dispositivo("wifi:par", usuario = "aabb", nombre = "Nodo provisional", rssi = -10)
        val otro = dispositivo("wifi:otro", usuario = "otro")

        val pares = fusionarParesDeRadio(
            listOf(bluetooth),
            listOf(wifi, otro),
            miId = "yo",
            resolverNombre = { null },
            canalesDePeer = { if (it == "aabb") setOf("wifi", "internet") else emptySet() }
        )

        assertEquals(listOf("AA-BB", "otro"), pares.map { it.usuarioId })
        with(pares.first()) {
            assertEquals("Compañera", nombre)
            assertEquals(setOf(RutaLocalJuego.BLUETOOTH, RutaLocalJuego.WIFI), detectadoPor)
            assertEquals(setOf(RutaLocalJuego.WIFI), enlaces)
            assertEquals(-56, rssiBluetooth)
        }
        assertEquals(setOf(RutaLocalJuego.WIFI), pares.last().detectadoPor)
        assertEquals(emptySet<RutaLocalJuego>(), pares.last().enlaces)
    }

    @Test
    fun `omite la cuenta propia y las observaciones de radio sin identidad util`() {
        val dispositivos = listOf(
            dispositivo("wifi:propio", usuario = "YO-LOCAL"),
            dispositivo("ble:anonimo", usuario = null),
            dispositivo("ble:vacio", usuario = "  "),
            dispositivo("ble:sin-clave", usuario = "---"),
            dispositivo("ble:par", usuario = "par")
        )
        val pares = fusionarParesDeRadio(
            dispositivos,
            emptyList(),
            miId = "yolocal",
            resolverNombre = { "Nombre resuelto" },
            canalesDePeer = { emptySet() }
        )

        assertEquals("par", pares.single().usuarioId)
        assertEquals("Nombre resuelto", pares.single().nombre)
    }

    @Test
    fun `el detector hibrido omite el GPS puro pero conserva pares con radio y ubicacion`() {
        val ubicacion = Ubicacion(1.0, 2.0)
        val gps = dispositivo("gps:puro", usuario = "gps", ubicacion = ubicacion)
        val bluetooth = dispositivo("ble:par", usuario = "Pa-R", rssi = -50, ubicacion = ubicacion)
        val wifi = dispositivo("wifi:par", usuario = "par", ubicacion = ubicacion)
        val wifiSolo = dispositivo("wifi:otro", usuario = "solo-wifi", ubicacion = ubicacion)
        val cuentaPropia = dispositivo("wifi:yo", usuario = "Y-O", ubicacion = ubicacion)

        val pares = paresDelDetectorHibrido(
            listOf(gps, bluetooth, wifi, wifiSolo, cuentaPropia),
            miId = "yo"
        ).toList()

        assertEquals(listOf("Pa-R", "solo-wifi"), pares.map { it.usuarioId })
        assertEquals(bluetooth, pares.first().dispositivo)
    }

    private fun dispositivo(
        id: String,
        usuario: String?,
        nombre: String = id,
        rssi: Int? = null,
        ubicacion: Ubicacion? = null
    ) = Dispositivo(
        id = id,
        nombre = nombre,
        señal = rssi,
        ultimaConexion = 0,
        usuarioId = usuario,
        distanciaMetros = null,
        ubicacion = ubicacion
    )
}
