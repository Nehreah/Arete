package com.renea.arete_social.feature.ahorcado.integration.mesh

import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.domain.proximity.DetectorProximidad
import com.renea.arete_social.feature.ahorcado.match.AhDecode
import com.renea.arete_social.feature.ahorcado.match.AhCodec
import com.renea.arete_social.feature.ahorcado.match.AhEnvelope
import com.renea.arete_social.feature.ahorcado.match.AhInbound
import com.renea.arete_social.feature.ahorcado.match.AhorcadoPeer
import com.renea.arete_social.feature.ahorcado.match.AhorcadoTransport
import com.renea.arete_social.feature.juegos.mesh.CanalLocalJuegoMichi
import com.renea.arete_social.feature.juegos.mesh.RetoLocalSeleccionado
import com.renea.arete_social.feature.juegos.mesh.RutaLocalJuego
import com.renea.arete_social.feature.juegos.mesh.paresDelDetectorHibrido
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull

/**
 * Adaptador de [AhorcadoTransport] sobre el [MessageRouter] de Aréte (BLE GATT y Wi‑Fi LAN). El Ahorcado NO
 * abre su propia pila de red ni su propia identidad: usa los paquetes firmados del router.
 *
 *  - Canal propio ([ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH]) que la mensajería ignora, como los pases.
 *  - Paquete dirigido (`destinatarioId`) con TTL 1: nunca se retransmite; solo llega a quien tiene enlace directo.
 *  - Usa el canal compartido con Miau Snake: firma una vez y prueba el envío dirigido antes
 *    del reenvío local. La verificación de firma sigue a cargo del router y del coordinador.
 *  - Cada envío usa un `id` de paquete NUEVO: el router descarta ids repetidos, y las balizas del protocolo
 *    necesitan que la repetición llegue.
 */
class AreteAhorcadoTransport(
    private val router: MessageRouter,
    private val miIdProveedor: () -> String?,
    invitacionInicial: PaqueteMesh? = null
) : AhorcadoTransport {

    private val canal = CanalLocalJuegoMichi(router, ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH, miIdProveedor)
    private val reto = invitacionInicial?.let { paquete ->
        (AhCodec.decode(paquete.contenido) as? AhDecode.Ok)?.envelope?.let {
            RetoLocalSeleccionado(paquete, it.sessionId)
        }
    }
    override val incoming: Flow<AhInbound> = canal.entrantes(invitacionInicial).mapNotNull(::aEntrante)

    override val linkedPeers: StateFlow<Int> get() = router.peersLocalesConectados

    override suspend fun send(peerId: String, envelope: AhEnvelope): Boolean {
        val miId = miIdProveedor() ?: return false
        if (router.peersLocalesConectados.value <= 0) return false // sin enlace local no se encola: una invitación vieja no sirve
        val texto = runCatching { AhCodec.encode(envelope) }.getOrNull() ?: return false
        return canal.enviar(miId, peerId, envelope.messageId, texto, RutaLocalJuego.AUTOMATICA)
    }

    private fun aEntrante(p: PaqueteMesh): AhInbound? {
        val env = (AhCodec.decode(p.contenido) as? AhDecode.Ok)?.envelope ?: return null
        if (reto?.coincide(env.sessionId, p.remitenteId) == false) return null
        return AhInbound(env, p.remitenteId, signed = p.firma != null && p.clavePublicaRemitente != null)
    }
}

/**
 * Teléfonos cercanos para retar. Solo los hallados por radio (BLE o Wi‑Fi local): el detector GPS rellena
 * `ubicacion` y esos NO tienen enlace directo, así que no sirven para un duelo. Se suscribe solo mientras
 * la pantalla del duelo está abierta (nada de escaneo continuo en segundo plano).
 */
class AreteAhorcadoCercanos(
    private val detector: DetectorProximidad,
    private val miIdProveedor: () -> String?
) {
    fun peers(): Flow<List<AhorcadoPeer>> = detector.descubrir().map { lista ->
        paresDelDetectorHibrido(lista, miIdProveedor())
            .map { AhorcadoPeer(it.usuarioId, it.dispositivo.nombre) }
            .toList()
    }
}
