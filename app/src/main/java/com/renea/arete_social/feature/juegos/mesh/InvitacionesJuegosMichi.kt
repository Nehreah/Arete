package com.renea.arete_social.feature.juegos.mesh

import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import com.renea.arete_social.feature.juegos.JuegoMichiId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

internal const val DURACION_AVISO_JUEGO_MS = 60_000L
private const val RETENCION_INVITACION_MS = 2 * DURACION_AVISO_JUEGO_MS
private const val MAX_INVITACIONES_RECIENTES = 128

internal class ModoInvitacionMichi(
    val juego: JuegoMichiId,
    val titulo: String,
    val habilitado: () -> Boolean
)

/** Lee un sobre del protocolo del juego. El receptor valida el paquete antes de delegar. */
internal fun interface LectorInvitacionMichi {
    fun leer(paquete: PaqueteMesh, remitenteNormalizado: String, ahora: Long): AvisoInvitacionMichi?
}

internal data class ClaveInvitacionMichi(val canal: String, val par: String, val sesion: String)

internal sealed interface AvisoInvitacionMichi {
    val clave: ClaveInvitacionMichi

    data class Nueva(
        override val clave: ClaveInvitacionMichi,
        val modo: ModoInvitacionMichi,
        val nombre: String,
        val idApertura: String? = null
    ) : AvisoInvitacionMichi

    data class Retirada(override val clave: ClaveInvitacionMichi) : AvisoInvitacionMichi
}

internal data class InvitacionMichiVigente(val modo: ModoInvitacionMichi, val paquete: PaqueteMesh)

/** Escucha mientras la cuenta tiene mesh activo, sin depender de la pantalla de juego. */
internal class ReceptorInvitacionesMichi(
    private val router: MessageRouter,
    private val lectores: Map<String, LectorInvitacionMichi>,
    private val scope: CoroutineScope,
    private val bloqueado: suspend (String) -> Boolean,
    private val relojMonotono: () -> Long,
    private val avisar: (AvisoInvitacionMichi) -> Unit,
    private val retirarTodos: () -> Unit
) {
    private var job: Job? = null
    private var cuenta: String? = null
    private var generacion = 0
    private data class Pendiente(
        val clave: ClaveInvitacionMichi,
        val invitacion: InvitacionMichiVigente,
        val vence: Long
    )
    private val pendientes = LinkedHashMap<String, Pendiente>()

    @Synchronized
    fun consultar(idApertura: String, cuentaId: String): InvitacionMichiVigente? {
        if (cuentaId != cuenta) return null
        return pendientes[idApertura]
            ?.takeIf { relojMonotono() < it.vence && it.invitacion.modo.habilitado() }
            ?.invitacion
    }

    @Synchronized
    fun iniciar(cuentaId: String) {
        if (cuenta == cuentaId && job?.isActive == true) return
        detener()
        cuenta = cuentaId
        val vigente = generacion
        val recientes = LinkedHashMap<ClaveInvitacionMichi, Long>()
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            router.todosLosPaquetesEntrantes()
                .collect { paquete ->
                    val lector = lectores[paquete.chatId] ?: return@collect
                    val aviso = avisoDeJuego(lector, paquete, cuentaId, System.currentTimeMillis()) ?: return@collect
                    if (bloqueado(paquete.remitenteId)) return@collect
                    synchronized(this@ReceptorInvitacionesMichi) {
                        if (generacion != vigente) return@synchronized
                        val ahora = relojMonotono()
                        recientes.entries.removeAll { ahora - it.value >= RETENCION_INVITACION_MS }
                        pendientes.entries.removeAll { ahora >= it.value.vence }
                        if (aviso is AvisoInvitacionMichi.Nueva && aviso.clave in recientes) {
                            return@synchronized
                        }
                        if (aviso.clave !in recientes && recientes.size >= MAX_INVITACIONES_RECIENTES) {
                            recientes.remove(recientes.keys.first())
                        }
                        recientes[aviso.clave] = ahora
                        when (aviso) {
                            is AvisoInvitacionMichi.Nueva -> {
                                if (pendientes.size >= MAX_INVITACIONES_RECIENTES) {
                                    pendientes.remove(pendientes.keys.first())
                                }
                                val id = UUID.randomUUID().toString()
                                pendientes[id] = Pendiente(
                                    aviso.clave,
                                    InvitacionMichiVigente(aviso.modo, paquete),
                                    ahora + DURACION_AVISO_JUEGO_MS
                                )
                                avisar(aviso.copy(idApertura = id))
                            }
                            is AvisoInvitacionMichi.Retirada -> {
                                pendientes.entries.removeAll { it.value.clave == aviso.clave }
                                avisar(aviso)
                            }
                        }
                    }
                }
        }
    }

    @Synchronized
    fun detener() {
        generacion++
        job?.cancel()
        job = null
        cuenta = null
        pendientes.clear()
        retirarTodos()
    }
}

/** El router ya verificó la firma; aquí se comprueba que el sobre concuerde con el paquete. */
internal fun avisoDeJuego(
    lector: LectorInvitacionMichi,
    paquete: PaqueteMesh,
    cuentaId: String,
    ahora: Long
): AvisoInvitacionMichi? {
    val miId = normalizarIdJuego(cuentaId)
    val remitente = normalizarIdJuego(paquete.remitenteId)
    if (miId.isEmpty() || remitente.isEmpty() || remitente == miId ||
        normalizarIdJuego(paquete.destinatarioId) != miId ||
        paquete.firma.isNullOrBlank() || paquete.clavePublicaRemitente.isNullOrBlank()
    ) return null

    val aviso = lector.leer(paquete, remitente, ahora)
    if (aviso is AvisoInvitacionMichi.Nueva && !aviso.modo.habilitado()) return null
    return aviso
}
