package com.renea.arete_social.feature.juegos.mesh

import com.renea.arete_social.domain.model.Dispositivo

internal data class ParDetectadoJuego(
    val dispositivo: Dispositivo,
    val usuarioId: String,
    val clave: String
)

internal data class ParLocalJuego(
    val usuarioId: String,
    val clave: String,
    val nombre: String,
    val detectadoPor: Set<RutaLocalJuego>,
    val enlaces: Set<RutaLocalJuego>,
    val rssiBluetooth: Int?
)

/** Proyección del detector híbrido: un par conocido solo por GPS no es un rival local. */
internal fun paresDelDetectorHibrido(
    dispositivos: List<Dispositivo>,
    miId: String?
): Sequence<ParDetectadoJuego> = identificarPares(
    dispositivos.asSequence().filter {
        it.ubicacion == null || it.señal != null ||
            !it.macAddress.isNullOrBlank() || it.id.startsWith("wifi:")
    },
    miId
).distinctBy { it.clave }

/** Fusiona las observaciones separadas de radio y conserva los enlaces como evidencia aparte. */
internal fun fusionarParesDeRadio(
    bluetooth: List<Dispositivo>,
    wifi: List<Dispositivo>,
    miId: String?,
    resolverNombre: (String) -> String?,
    canalesDePeer: (String) -> Set<String>
): List<ParLocalJuego> {
    val fuentes = listOf(RutaLocalJuego.BLUETOOTH to bluetooth, RutaLocalJuego.WIFI to wifi)
    val rutas = fuentes.map { it.first }
    val pares = linkedMapOf<String, ParLocalJuego>()
    for ((ruta, dispositivos) in fuentes) {
        for (observacion in identificarPares(dispositivos.asSequence(), miId)) {
            val (dispositivo, usuarioId, clave) = observacion
            if (clave.isEmpty()) continue
            val nombre = resolverNombre(usuarioId)?.takeIf { it.isNotBlank() } ?: dispositivo.nombre
            val canales = canalesDePeer(usuarioId)
            val enlaces = rutas.filterTo(mutableSetOf()) { canales.containsAll(it.canales) }
            val rssi = dispositivo.señal.takeIf { ruta == RutaLocalJuego.BLUETOOTH }
            val anterior = pares[clave]
            pares[clave] = if (anterior == null) {
                ParLocalJuego(usuarioId, clave, nombre, setOf(ruta), enlaces, rssi)
            } else {
                anterior.copy(
                    nombre = nombre.takeIf(::nombreDeJugador) ?: anterior.nombre,
                    detectadoPor = anterior.detectadoPor + ruta,
                    enlaces = anterior.enlaces + enlaces,
                    rssiBluetooth = rssi ?: anterior.rssiBluetooth
                )
            }
        }
    }
    return pares.values.toList()
}

private fun identificarPares(dispositivos: Sequence<Dispositivo>, miId: String?): Sequence<ParDetectadoJuego> {
    val yo = normalizarIdJuego(miId)
    return dispositivos.mapNotNull { dispositivo ->
        val usuarioId = dispositivo.usuarioId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val clave = normalizarIdJuego(usuarioId)
        ParDetectadoJuego(dispositivo, usuarioId, clave).takeUnless { clave == yo }
    }
}

private fun nombreDeJugador(nombre: String): Boolean =
    nombre.isNotBlank() && !nombre.startsWith("Aréte (") && !nombre.startsWith("Nodo ")
