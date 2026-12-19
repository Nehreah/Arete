package com.renea.arete_social.feature.tamagotchi.data

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.renea.arete_social.domain.mesh.CanalMichiPrivado
import com.renea.arete_social.domain.mesh.ConexionMichiPrivada
import com.renea.arete_social.domain.model.Visibilidad
import com.renea.arete_social.feature.auth.GestorSesionLocal
import com.renea.arete_social.feature.tamagotchi.brain.*
import com.renea.arete_social.feature.tamagotchi.model.PetStage
import com.renea.arete_social.feature.tamagotchi.model.PetType
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Experimental integration point. Caller must continuously validate accepted friendship, blocks,
 * explicit consent and foreground UI lifetime. Never use a public profile as authenticated identity.
 * No automatic registration; the phase 21C foreground UI activates this only in debug builds. */
internal class MichiIdentifiedExchange private constructor(
    private val connection: ConexionMichiPrivada,
    private val identity: MichiIdentitySession,
    private val local: MichiPeer,
    private val repository: PetRepositoryLocal,
    private val initiator: Boolean
) : AutoCloseable {
    private val lock = Mutex()
    private val lifecycleLock = Any()
    @Volatile private var closed = false
    @Volatile private var exchange: MichiExchangeCoordinator? = null
    fun remote(): MichiPeer? = if (!closed && connection.live()) identity.remote() else null
    fun status(): MichiExchangeState? = exchange?.status()
    fun live(): Boolean = !closed && connection.live()
    fun pending(): List<MichiPendingRequest> = if (closed) emptyList() else exchange?.pending().orEmpty()
    private fun attach() = synchronized(lifecycleLock) {
        if (closed || exchange != null) return@synchronized
        val remote = identity.remote() ?: return@synchronized
        exchange = MichiExchangeCoordinator(local, remote, connection.localKey, connection.remoteKey, initiator,
            System::currentTimeMillis, { !closed && connection.live() }, connection::sign,
            { receipt, authorize -> repository.commitMichiEncounter(local, receipt, authorize) },
            { receipt, authorize -> repository.commitMichiOutgoing(local, remote, receipt, connection.localKey, connection.remoteKey, authorize) })
    }
    private suspend fun send(frame: String?): Boolean {
        if (frame == null || closed || !connection.live()) return false
        var sent = false
        try { sent = connection.transmit(frame); return sent }
        finally { if (!sent) close() }
    }
    suspend fun beginIdentification(): Boolean = lock.withLock { send(identity.begin()) }
    suspend fun beginExchange(): Boolean = lock.withLock { send(exchange?.begin()) }
    suspend fun propose(kind: MichiMessageKind): Boolean = lock.withLock { send(exchange?.propose(kind)) }
    suspend fun accept(id: String): Boolean = lock.withLock {
        try { send(exchange?.acceptExplicitly(id)) } finally { if (exchange?.status() == MichiExchangeState.SAVED_LOCAL) close() }
    }
    fun reject(id: String): Boolean = (exchange?.rejectExplicitly(id) == true).also { if (it) close() }
    private suspend fun receive(raw: String): Unit = lock.withLock {
        if (closed || !connection.live()) return@withLock
        try {
            val current = exchange
            if (current == null) {
                val reply = identity.receive(raw)
                attach() // attach before delivering the final identity reply
                if (reply != null) send(reply)
            } else {
                current.receive(raw)?.let { send(it) }
                if (current.status() in setOf(MichiExchangeState.CLOSED, MichiExchangeState.CONFIRMED)) close()
            }
        } catch (e: kotlinx.coroutines.CancellationException) { close(); throw e }
        catch (_: Exception) { close() }
    }
    override fun close() = synchronized(lifecycleLock) {
        closed = true; identity.close(); exchange?.close(); connection.close()
    }
    companion object {
        fun open(router: CanalMichiPrivado, repository: PetRepositoryLocal, local: MichiPeer,
            remoteOwner: String, initiator: Boolean, permitted: () -> Boolean): MichiIdentifiedExchange? {
            fun gate(): Boolean = runCatching {
                if (GestorSesionLocal.obtenerUltimoUsuario() != local.owner ||
                    GestorSesionLocal.obtenerUltimaVisibilidad() == Visibilidad.INVISIBLE ||
                    !ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || !permitted()) return false
                val pet = repository.obtenerMascotaActual(local.owner) ?: return false
                pet.ownerId == local.owner && pet.personajeId == local.character && pet.birthMillis == local.birth &&
                    pet.petType == PetType.GATO && pet.stage != PetStage.HUEVO
            }.getOrDefault(false)
            if (!local.valid() || local.owner == remoteOwner || !gate()) return null
            val ref = AtomicReference<MichiIdentifiedExchange?>(null)
            val connection = router.abrirMichiPrivado(local.owner, remoteOwner, ::gate) { raw -> ref.get()?.receive(raw) } ?: return null
            val identity = MichiIdentitySession(local, remoteOwner, connection.localKey, connection.remoteKey, initiator,
                System::currentTimeMillis, connection::live, connection::sign)
            return MichiIdentifiedExchange(connection, identity, local, repository, initiator).also { ref.set(it) }
        }
    }
}
