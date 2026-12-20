package com.renea.arete_social.data.mesh.sync

import com.renea.arete_social.data.community.CommunityRepositoryLocal
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.util.hexToByteArray
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Tareas de comunidades de nivel aplicación y gestión de la caché de claves de la sesión. */
internal class CicloSincronizacionComunidades(
    private val scope: CoroutineScope,
    private val router: MessageRouter,
    private val sincronizador: () -> CommunityMeshSyncManager,
    private val repositorio: CommunityRepositoryLocal
) {
    fun iniciarObservacion() {
        scope.launch {
            router.todosLosPaquetesEntrantes()
                .filter { it.chatId.startsWith(CommunityMeshSyncManager.CHAT_PREFIX) }
                .catch { /* El error del flujo queda aislado de las otras tareas de comunidades. */ }
                .collect { paquete -> sincronizador().procesarPaqueteMesh(paquete) }
        }
        scope.launch {
            router.peersConectados
                .filter { it > 0 }
                .catch { /* El error del flujo queda aislado de las otras tareas de comunidades. */ }
                .collect {
                    runCatching {
                        val sync = sincronizador()
                        sync.reintentarEntregasPrivadas()
                        for (comunidad in repositorio.getAllCommunities()) {
                            val id = comunidad.communityIdHex
                            sync.emitirResumenInventario(id.hexToByteArray())
                            sync.reanunciarMembresiaPropia(comunidad)
                            sync.emitirTodosLosMiembros(id)
                            sync.emitirTodasLasPublicaciones(id)
                        }
                    }
                }
        }
        scope.launch {
            // Sin pares conectados no hay nada que reenviar: dormimos hasta que vuelva la conexión.
            router.peersConectados
                .map { it > 0 }
                .distinctUntilChanged()
                .catch { /* El error del flujo queda aislado de las otras tareas de comunidades. */ }
                .collectLatest { hayPares ->
                    if (!hayPares) return@collectLatest
                    while (isActive) {
                        delay(15_000L)
                        runCatching { sincronizador().reintentarEntregasPrivadas() }
                    }
                }
        }
    }

    fun cargarClavesDeSesion() {
        scope.launch { runCatching { repositorio.rehydrateAllEpochKeys() } }
    }

    fun limpiarClavesDeSesion() = repositorio.clearSessionCache()
}
