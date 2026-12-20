package com.renea.arete_social.feature.miausnake.integration

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Gates estáticos de la Fase 3. */
class SnakeNoTocaLaMascotaTest {
    private fun src(ruta: String): File =
        listOf(File("src/main/java/com/renea/arete_social/$ruta"), File("app/src/main/java/com/renea/arete_social/$ruta"))
            .firstOrNull { it.exists() } ?: error("no se encontró $ruta")

    @Test fun `Snake no importa la simulacion ni la entidad de la mascota`() {
        val prohibidos = listOf("tamagotchi.logic", "tamagotchi.model.PetEntity", "PetSimulation")
        val infractores = src("feature/miausnake").walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().filter { it.trim().startsWith("import ") }
                .filter { l -> prohibidos.any { l.contains(it) } }.map { "${f.name}: $it" }
        }.toList()
        assertTrue("Snake solo habla con Michi por el puente: $infractores", infractores.isEmpty())
    }

    @Test fun `Jugar sigue siendo vm play y Snake esta en Comer sin tocar el repositorio`() {
        val t = src("gui/tamagotchi/PetScreen.kt").readText()
        assertTrue(t.contains("onClick = vm::play"))
        assertTrue(t.contains("onSelectSnake = { dialogoComida = false; abrirJuego(JuegosMichiIds.Snake) }"))
        assertTrue(t.contains("val snakeAbierto = activeGame == JuegosMichiIds.Snake"))
        assertTrue(t.contains("onTunnelEnter = { abrirJuego(JuegosMichiIds.Snake, desdeTunel = true) }"))
        assertTrue(!t.contains("repository.play("))
        assertTrue(!t.contains("repository.feed("))
        val catalogo = src("gui/tamagotchi/JuegosMichi.kt").readText()
        assertTrue(catalogo.contains("JuegosMichiIds.Snake to snake"))
        assertTrue(catalogo.contains("MiauSnakeEnMichi("))
        assertTrue(catalogo.contains("iniciarDirecto = entrada.desdeTunel"))
    }

    @Test fun `la Activity de debug de la Fase 2 ya no existe`() {
        val raiz = listOf(File("src"), File("app/src")).first { it.isDirectory }
        assertTrue(!File(raiz, "debug").exists())
    }
}
