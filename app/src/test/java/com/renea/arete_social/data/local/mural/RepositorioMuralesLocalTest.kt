package com.renea.arete_social.data.local.mural

import android.content.Context
import com.renea.arete_social.domain.repository.RepositorioComunidades
import com.renea.arete_social.domain.model.PublicacionMuro
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class RepositorioMuralesLocalTest {
    @Test
    fun elMuralComunitarioPublicaPorElRepositorioComunYConservaLaFecha() = runTest {
        val comunidades = mockk<RepositorioComunidades>()
        val mural = RepositorioMuralesLocal(mockk<Context>(), comunidades)
        val fecha = Instant.parse("2026-12-17T10:00:00Z")
        val publicada = PublicacionMuro(id = "nueva", autorId = "ana", texto = "Hola", tiempo = fecha.toString())
        val antigua = PublicacionMuro(id = "antigua", tiempo = "Ahora")
        val oficial = PublicacionMuro(id = "comunicado", oficial = true)
        val foto = byteArrayOf(1, 2, 3)
        coEvery { comunidades.crearPublicacionMuro("comunidad", "ana", "Ana", "Hola") } returns publicada
        coEvery { comunidades.crearPublicacionMuro("comunidad", "ana", "Ana", "Pie", foto) } returns publicada
        coEvery { comunidades.listarPublicacionesMuro("comunidad") } returns listOf(oficial, publicada, antigua)
        every { comunidades.observarPublicacionesMuro("comunidad") } returns flowOf(listOf(oficial, publicada), listOf(oficial))

        mural.publicarTexto("ana", "Ana", " Hola ", "comunidad")
        mural.publicarFoto("ana", "Ana", foto, "comunidad", " Pie ")
        val lista = mural.listar("comunidad")

        coVerify(exactly = 1) { comunidades.crearPublicacionMuro("comunidad", "ana", "Ana", "Hola") }
        coVerify(exactly = 1) { comunidades.crearPublicacionMuro("comunidad", "ana", "Ana", "Pie", foto) }
        assertEquals(listOf(fecha.toEpochMilli(), null), lista.map { it.creadaEn })
        assertEquals(listOf(listOf("nueva"), emptyList()), mural.observar("comunidad").toList().map { posts ->
            posts.map { it.id }
        })
    }
}
