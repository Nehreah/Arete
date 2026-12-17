package com.renea.arete_social.feature.ahorcado.release

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Vigilantes estáticos de la Fase 3 (individual e integración con Michi). */
class AhorcadoFase3GuardTest {
    private fun modulo(): File =
        listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }

    private fun raiz(): File = File(modulo(), "src/main/java/com/renea/arete_social/feature/ahorcado")

    private fun fuentes(sub: String? = null): List<File> =
        (if (sub == null) raiz() else File(raiz(), sub)).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun imports(f: File) = f.readLines().filter { it.trim().startsWith("import ") }

    @Test fun `el Ahorcado solo habla con Michi por el puente y el modelo de sesiones`() {
        val prohibidos = listOf("tamagotchi.logic", "tamagotchi.model.PetEntity", "PetSimulation")
        val infractores = fuentes().flatMap { f ->
            imports(f).filter { l -> prohibidos.any { l.contains(it) } }.map { "${f.name}: $it" }
        }
        assertTrue("El Ahorcado solo usa el repositorio y el modelo de sesiones: $infractores", infractores.isEmpty())
    }

    @Test fun `solo el puente toca el repositorio de Michi`() {
        val usan = fuentes().filter { f -> imports(f).any { it.contains("tamagotchi.data") } }.map { it.name }
        assertEquals(listOf("AhorcadoPlayBridge.kt"), usan)
    }

    @Test fun `la interfaz no importa nada de Michi`() {
        val infractores = fuentes("ui").filter { f -> imports(f).any { it.contains("feature.tamagotchi") } }.map { it.name }
        assertTrue("La UI del Ahorcado no debe conocer a Michi: $infractores", infractores.isEmpty())
    }

    @Test fun `el nucleo y el contenido no dependen de Android ni de Compose`() {
        val infractores = (fuentes("core") + fuentes("content")).filter { f ->
            imports(f).any { it.contains("android.") || it.contains("androidx.") }
        }.map { it.name }
        assertTrue("core/content deben poder probarse en JVM puro: $infractores", infractores.isEmpty())
    }

    @Test fun `el juego no pide permisos ni escribe partidas en el log`() {
        val log = Regex("""\b(Log\.[dviwe]|println)\(""")
        val culpables = fuentes().filter { "android.permission" in it.readText() || log.containsMatchIn(it.readText()) }.map { it.name }
        assertTrue("Permisos o logs en el juego: $culpables", culpables.isEmpty())
    }

    @Test fun `el texto de la interfaz no baja de 12 sp`() {
        val chicos = fuentes("ui").flatMap { f ->
            f.readLines().withIndex().filter { (_, l) ->
                Regex("""fontSize\s*=\s*(\d+)\.sp""").findAll(l).any { it.groupValues[1].toInt() < 12 }
            }.map { (i, _) -> "${f.name}:${i + 1}" }
        }
        assertEquals("Texto por debajo de 12 sp: $chicos", emptyList<String>(), chicos)
    }

    @Test fun `las teclas y los botones respetan los 48 dp`() {
        val widgets = File(raiz(), "ui/Widgets.kt").readText()
        assertTrue(widgets.contains("minHeight = 48.dp"))
        val teclado = File(raiz(), "ui/Teclado.kt").readText()
        assertTrue(teclado.contains("const val TECLA_MIN_DP = 48f"))
    }

    @Test fun `el selector de Analizar de Michi ofrece Desfragmentar y se desplaza`() {
        val dir = File(modulo(), "src/main/java/com/renea/arete_social/gui/tamagotchi")
        val dialogo = File(dir, "ModalidadAnalizarDialog.kt").readText()
        assertTrue(dialogo.contains("selector::elegirDesfragmentar"))
        assertTrue(dialogo.contains("verticalScroll"))
        val pet = File(dir, "PetScreen.kt").readText()
        assertTrue(pet.contains("desinfectar = vm::clean"))
        assertTrue(pet.contains("desfragmentar = { abrirJuego(JuegosMichiIds.Ahorcado) }"))
        assertTrue(pet.contains("val ahorcadoAbierto = activeGame == JuegosMichiIds.Ahorcado"))
        val catalogo = File(dir, "JuegosMichi.kt").readText()
        assertTrue(catalogo.contains("JuegosMichiIds.Ahorcado to ahorcado"))
        assertTrue(catalogo.contains("AhorcadoEnMichi("))
    }

    @Test fun `abandonar y cerrar pasan siempre por el puente`() {
        val host = File(raiz(), "ui/AhorcadoEnMichi.kt").readText()
        assertTrue(host.contains("coordinator.abandonar()"))
        assertTrue(!host.contains("repository."))
    }
}
