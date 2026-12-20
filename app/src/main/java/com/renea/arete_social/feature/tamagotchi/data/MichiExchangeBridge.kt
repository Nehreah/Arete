package com.renea.arete_social.feature.tamagotchi.data

import com.renea.arete_social.domain.mesh.CanalMichiPrivado
import com.renea.arete_social.domain.mesh.ConexionMichiPrivada
import com.renea.arete_social.feature.tamagotchi.brain.*
import java.util.concurrent.atomic.AtomicReference
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.renea.arete_social.feature.auth.GestorSesionLocal
import com.renea.arete_social.domain.model.Visibilidad
import com.renea.arete_social.feature.tamagotchi.model.PetStage
import com.renea.arete_social.feature.tamagotchi.model.PetType

/** Explicit foreground entry point for a future UI. No listener is installed by default.
 * Caller must validate selected pet identities, current accepted friendship, block state and
 * foreground authorization. Never derive these from a received packet or a cached public profile. */
internal class MichiExchangeBridge private constructor(
    private val connection: ConexionMichiPrivada,
    private val coordinator: MichiExchangeCoordinator
) : AutoCloseable {
    fun status(): MichiExchangeState = coordinator.status().also { if (it == MichiExchangeState.CLOSED || it == MichiExchangeState.CONFIRMED) connection.close() }
    fun pending(): List<MichiPendingRequest> = coordinator.pending().also { status() }
    private fun terminal(s: MichiExchangeState) = s in setOf(MichiExchangeState.CLOSED, MichiExchangeState.SAVED_LOCAL, MichiExchangeState.CONFIRMED)
    private suspend fun send(frame: String?): Boolean {
        if (frame == null) { if (terminal(coordinator.status())) close(); return false }
        var sent = false
        try { sent = connection.transmit(frame); return sent }
        finally { if (!sent || terminal(coordinator.status())) close() }
    }
    suspend fun beginExplicitly(): Boolean = send(coordinator.begin())
    suspend fun proposeExplicitly(kind: MichiMessageKind): Boolean = send(coordinator.propose(kind))
    /** True means the receipt frame was transmitted, not that the other device persisted it. */
    suspend fun acceptExplicitly(id: String): Boolean = try { send(coordinator.acceptExplicitly(id)) }
    catch (e: kotlinx.coroutines.CancellationException) { close(); throw e }
    catch (_: Exception) { close(); false }
    fun rejectExplicitly(id: String): Boolean = coordinator.rejectExplicitly(id).also { if (it) close() }
    private suspend fun receive(raw: String) {
        try { coordinator.receive(raw)?.let { send(it) }; status() }
        catch (e: kotlinx.coroutines.CancellationException) { close(); throw e }
        catch (_: Exception) { close() }
    }
    override fun close() { coordinator.close(); connection.close() }
    companion object {
        fun open(router: CanalMichiPrivado, repository: PetRepositoryLocal, local: MichiPeer,
            remote: MichiPeer, initiator: Boolean, permitted: () -> Boolean): MichiExchangeBridge? {
            if (!local.valid() || !remote.valid() || local.owner == remote.owner) return null
            fun gate(): Boolean = runCatching {
                if (GestorSesionLocal.obtenerUltimoUsuario() != local.owner ||
                    GestorSesionLocal.obtenerUltimaVisibilidad() == Visibilidad.INVISIBLE ||
                    !ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || !permitted()) return false
                val pet = repository.obtenerMascotaActual(local.owner) ?: return false
                pet.ownerId == local.owner && pet.personajeId == local.character && pet.birthMillis == local.birth &&
                    pet.petType == PetType.GATO && pet.stage != PetStage.HUEVO
            }.getOrDefault(false)
            if (!gate()) return null
            val ref = AtomicReference<MichiExchangeBridge?>(null)
            val connection = router.abrirMichiPrivado(local.owner, remote.owner, ::gate) { raw -> ref.get()?.receive(raw) } ?: return null
            val coordinator = MichiExchangeCoordinator(local, remote, connection.localKey, connection.remoteKey, initiator,
                System::currentTimeMillis, connection::live, connection::sign,
                { receipt, authorize -> repository.commitMichiEncounter(local, receipt, authorize) },
                { receipt, authorize -> repository.commitMichiOutgoing(local, remote, receipt, connection.localKey, connection.remoteKey, authorize) })
            return MichiExchangeBridge(connection, coordinator).also { ref.set(it) }
        }
    }
}
