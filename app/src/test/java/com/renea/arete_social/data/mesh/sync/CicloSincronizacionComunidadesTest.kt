package com.renea.arete_social.data.mesh.sync

import com.renea.arete_social.data.community.CommunityRepositoryLocal
import com.renea.arete_social.data.local.room.entity.CommunityEntity
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.mesh.PaqueteMesh
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CicloSincronizacionComunidadesTest {
    @Test
    fun consumeSoloElCanalComunitarioYReconciliaInventarioMiembrosYPublicacionesAlConectar() = runTest {
        val fixture = Fixture(backgroundScope)
        val id = "ab".repeat(32)
        val paquetes = fixture.paquetes
        val otro = PaqueteMesh("otro", "chat", "par", contenido = "hola")
        val comunitario = otro.copy(id = "comunidad", chatId = "${CommunityMeshSyncManager.CHAT_PREFIX}$id")
        coEvery { fixture.sync.procesarPaqueteMesh(comunitario) } returns true
        coEvery { fixture.repositorio.getAllCommunities() } returns listOf(CommunityEntity(id, "Comunidad", "", "dueño"))

        fixture.ciclo.iniciarObservacion()
        runCurrent()
        paquetes.emit(otro)
        paquetes.emit(comunitario)
        fixture.pares.value = 1
        runCurrent()

        coVerify(exactly = 1) { fixture.sync.procesarPaqueteMesh(comunitario) }
        coVerify(exactly = 0) { fixture.sync.procesarPaqueteMesh(otro) }
        coVerifyOrder {
            fixture.sync.reintentarEntregasPrivadas()
            fixture.repositorio.getAllCommunities()
            fixture.sync.emitirResumenInventario(match { it.contentEquals(ByteArray(32) { 0xab.toByte() }) })
            fixture.sync.reanunciarMembresiaPropia(match { it.communityIdHex == id })
            fixture.sync.emitirTodosLosMiembros(id)
            fixture.sync.emitirTodasLasPublicaciones(id)
        }
    }

    @Test
    fun reintentaPeriodicamenteSoloConParesYDelegaLaCargaYLimpiezaDeClaves() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.ciclo.iniciarObservacion()
        fixture.ciclo.cargarClavesDeSesion()
        runCurrent()
        fixture.ciclo.limpiarClavesDeSesion()
        coVerifyOrder {
            fixture.repositorio.rehydrateAllEpochKeys()
            fixture.repositorio.clearSessionCache()
        }

        advanceTimeBy(30_000)
        runCurrent()
        coVerify(exactly = 0) { fixture.sync.reintentarEntregasPrivadas() }

        fixture.pares.value = 1
        runCurrent()
        coVerify(exactly = 1) { fixture.sync.reintentarEntregasPrivadas() }

        advanceTimeBy(14_999)
        runCurrent()
        coVerify(exactly = 1) { fixture.sync.reintentarEntregasPrivadas() }
        advanceTimeBy(1)
        runCurrent()
        coVerify(exactly = 2) { fixture.sync.reintentarEntregasPrivadas() }
        advanceTimeBy(15_000)
        runCurrent()
        coVerify(exactly = 3) { fixture.sync.reintentarEntregasPrivadas() }

        fixture.pares.value = 0
        runCurrent()
        advanceTimeBy(45_000)
        runCurrent()
        coVerify(exactly = 3) { fixture.sync.reintentarEntregasPrivadas() }
    }

    private class Fixture(scope: CoroutineScope) {
        val paquetes = MutableSharedFlow<PaqueteMesh>()
        val pares = MutableStateFlow(0)
        private val router = mockk<MessageRouter> {
            every { todosLosPaquetesEntrantes() } returns paquetes
            every { peersConectados } returns pares
        }
        val sync = mockk<CommunityMeshSyncManager>(relaxUnitFun = true)
        val repositorio = mockk<CommunityRepositoryLocal>(relaxUnitFun = true)
        val ciclo = CicloSincronizacionComunidades(scope, router, { sync }, repositorio)
    }
}
