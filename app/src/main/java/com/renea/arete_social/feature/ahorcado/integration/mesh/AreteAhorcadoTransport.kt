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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull

/**
 * Adaptador de [AhorcadoTransport] sobre el [MessageRouter] de Aréte (BLE GATT y Wi‑Fi LAN). El Ahorcado NO
 * abre su propia pila de red ni su propia identidad: usa los paquetes firmados del router.
 *
 *  - Canal propio ([ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH]) que la mensajería ignora, como los pases.
 *  - Paquete dirigido (`destinatarioId`) con TTL 1: nunca se retransmite; solo llega a quien tiene enlace directo.
 *  - Se firma UNA vez con `firmarPaquete` y se usa el mismo orden de envío que el duelo de Miau Snake
 *    (`enviarADestino`, si no `reenviar`, y `enrutar` lo marca como visto). El router rechaza paquetes ajenos
 *    sin firma válida, así que `remitenteId` llega autenticado.
 *  - Cada envío usa un `id` de paquete NUEVO: el router descarta ids repetidos, y las balizas del protocolo
 *    necesitan que la repetición llegue.
 */
class AreteAhorcadoTransport(
    private val router: MessageRouter,
    private val miIdProveedor: () -> String?
) : AhorcadoTransport {

    override val incoming: Flow<AhInbound> = router.todosLosPaquetesEntrantes()
        .filter { it.chatId == ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH }
        .mapNotNull { aEntrante(it) }

    override val linkedPeers: StateFlow<Int> get() = router.peersLocalesConectados

    override suspend fun send(peerId: String, envelope: AhEnvelope): Boolean {
        val miId = miIdProveedor() ?: return false
        if (router.peersLocalesConectados.value <= 0) return false // sin enlace local no se encola: una invitación vieja no sirve
        val texto = runCatching { AhCodec.encode(envelope) }.getOrNull() ?: return false
        val crudo = PaqueteMesh(
            id = envelope.messageId,
            chatId = ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH,
            remitenteId = miId,
            destinatarioId = peerId,
            contenido = texto,
            ttl = 1,
            timestamp = System.currentTimeMillis()
        )
        return runCatching {
            val firmado = router.firmarPaquete(crudo)
            // Primero envío dirigido por radio local (Wi-Fi/BLE); si no ubica al par, difusión estrictamente local TTL 1.
            val enviado = router.enviarPorTransporte(peerId, firmado, setOf("wifi", "ble"))
            if (enviado) true else router.reenviarLocal(firmado, setOf("wifi", "ble"))
        }.getOrDefault(false)
    }

    private fun aEntrante(p: PaqueteMesh): AhInbound? {
        val miId = miIdProveedor() ?: return null
        if (mismoId(p.remitenteId, miId) || !mismoId(p.destinatarioId, miId)) return null
        val env = (AhCodec.decode(p.contenido) as? AhDecode.Ok)?.envelope ?: return null
        return AhInbound(env, p.remitenteId, signed = p.firma != null && p.clavePublicaRemitente != null)
    }

    private fun mismoId(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        fun n(s: String) = s.trim().lowercase().replace("-", "")
        return n(a) == n(b)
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
    private fun normalizarId(raw: String?): String =
        raw?.trim()?.lowercase()?.replace("-", "").orEmpty()

    fun peers(): Flow<List<AhorcadoPeer>> = detector.descubrir().map { lista ->
        val yoNorm = normalizarId(miIdProveedor())
        lista.asSequence()
            .filter { it.ubicacion == null || it.señal != null || !it.macAddress.isNullOrBlank() || it.id.startsWith("wifi:") }
            .mapNotNull { d ->
                val uid = d.usuarioId?.takeIf { it.isNotBlank() && normalizarId(it) != yoNorm } ?: return@mapNotNull null
                AhorcadoPeer(uid, d.nombre)
            }
            .distinctBy { normalizarId(it.userId) }
            .toList()
    }
}
