package com.renea.arete_social.feature.juegos.mesh

import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.onSubscription

internal enum class RutaLocalJuego(val canales: Set<String>) {
    AUTOMATICA(setOf("wifi", "ble")),
    BLUETOOTH(setOf("ble")),
    WIFI(setOf("wifi"))
}

internal fun normalizarIdJuego(id: String?): String =
    id?.trim()?.lowercase()?.replace("-", "").orEmpty()

/** Una pantalla abierta desde un aviso representa un solo reto, no el vestíbulo general. */
internal class RetoLocalSeleccionado(paquete: PaqueteMesh, private val sesion: String) {
    private val remitente = normalizarIdJuego(paquete.remitenteId)

    fun coincide(sesionEntrante: String, remitenteEntrante: String): Boolean =
        sesion == sesionEntrante && remitente == normalizarIdJuego(remitenteEntrante)
}

/** Canal dirigido y efímero. El juego conserva su codec y decide cuándo preparar el enlace. */
internal class CanalLocalJuegoMichi(
    private val router: MessageRouter,
    private val canal: String,
    private val miIdProveedor: () -> String?
) {
    fun entrantes(invitacionInicial: PaqueteMesh? = null) =
        conInvitacionInicial(invitacionInicial).filter { paquete ->
            if (paquete.chatId != canal) return@filter false
            val miId = normalizarIdJuego(miIdProveedor() ?: return@filter false)
            val destino = paquete.destinatarioId ?: return@filter false
            normalizarIdJuego(destino) == miId && normalizarIdJuego(paquete.remitenteId) != miId
        }

    private fun conInvitacionInicial(invitacion: PaqueteMesh?) =
        router.todosLosPaquetesEntrantes().let { entrantes ->
            when {
                invitacion == null -> entrantes
                // Suscribirse antes de restaurar: el remitente puede cancelar mientras se monta el reto.
                entrantes is SharedFlow<PaqueteMesh> -> entrantes.onSubscription { emit(invitacion) }
                else -> entrantes.onStart { emit(invitacion) }
            }
        }

    suspend fun enviar(
        miId: String,
        peerId: String,
        idPaquete: String,
        contenido: String,
        ruta: RutaLocalJuego,
        alFaltarRuta: () -> Unit = {}
    ): Boolean {
        val paquete = PaqueteMesh(
            id = idPaquete,
            chatId = canal,
            remitenteId = miId,
            destinatarioId = peerId,
            contenido = contenido,
            ttl = 1,
            timestamp = System.currentTimeMillis()
        )
        return runCatching {
            val firmado = router.firmarPaquete(paquete)
            if (router.enviarPorTransporte(peerId, firmado, ruta.canales)) return@runCatching true
            val reenviado = ruta == RutaLocalJuego.AUTOMATICA &&
                router.reenviarLocal(firmado, ruta.canales)
            if (!reenviado) alFaltarRuta()
            reenviado
        }.getOrDefault(false)
    }
}
