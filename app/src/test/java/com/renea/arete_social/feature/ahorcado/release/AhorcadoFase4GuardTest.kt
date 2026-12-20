package com.renea.arete_social.feature.ahorcado.release

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Vigilantes estáticos de la Fase 4 (campaña). */
class AhorcadoFase4GuardTest {
    private fun modulo(): File =
        listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }

    private fun raiz(): File = File(modulo(), "src/main/java/com/renea/arete_social/feature/ahorcado")

    private fun fuentes(sub: String): List<File> =
        File(raiz(), sub).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun imports(f: File) = f.readLines().filter { it.trim().startsWith("import ") }

    @Test fun `la campana es Kotlin puro sin Android ni interfaz ni Michi`() {
        val infractores = fuentes("campaign").flatMap { f ->
            imports(f).filter { it.contains("android.") || it.contains("androidx.") || it.contains(".ui.") || it.contains("feature.tamagotchi.data") }
                .map { "${f.name}: $it" }
        }
        assertEquals(emptyList<String>(), infractores)
    }

    @Test fun `el catalogo tiene exactamente un archivo por pieza y cuatro mundos`() {
        val nombres = fuentes("campaign").map { it.name }.sorted()
        assertEquals(listOf("CatalogoCampana.kt", "NivelSpec.kt", "ProgresoCampana.kt", "TextoCampana.kt"), nombres)
    }

    @Test fun `la pantalla de juego pide las estrellas al controlador y no las fija a cero`() {
        val t = File(raiz(), "ui/PantallaJuego.kt").readText()
        assertTrue(t.contains("controlador.estrellasGanadas()"))
        assertTrue(!t.contains("estrellas = 0"))
    }

    @Test fun `el host guarda el progreso al terminar y solo una vez por partida`() {
        val t = File(raiz(), "ui/AhorcadoEnMichi.kt").readText()
        assertTrue(t.contains("registrarCampana(c)"))
        assertTrue(t.contains("store.guardarProgreso"))
        assertTrue(t.contains("registradaEnPartida != numPartida"))
        assertTrue(t.contains("coordinator.abandonar()"))
        assertTrue(!t.contains("repository."))
    }

    @Test fun `el progreso persiste en SharedPreferences con su propia clave`() {
        val t = File(raiz(), "data/AhorcadoStore.kt").readText()
        assertTrue(t.contains("KEY_PROGRESO = \"progreso_v1\""))
        assertTrue(t.contains("override fun cargarProgreso(): ProgresoCampana"))
        assertTrue(t.contains("override fun guardarProgreso"))
    }

    @Test fun `las casillas de nivel respetan los 48 dp`() {
        val t = File(raiz(), "ui/Campana.kt").readText()
        val dp = Regex("""CASILLA_MIN_DP = (\d+)""").find(t)!!.groupValues[1].toInt()
        assertTrue(dp >= 48)
        assertTrue(t.contains("minHeight = CASILLA_MIN_DP.dp"))
    }

    @Test fun `el mapa no depende solo del color`() {
        val t = File(raiz(), "ui/Campana.kt").readText()
        assertTrue(t.contains("textoEstrellas("))
        assertTrue(t.contains("Bloqueado"))
        assertTrue(t.contains("🔒"))
    }

    @Test fun `la interfaz de campana no baja de 12 sp`() {
        val chicos = listOf("ui/Campana.kt", "ui/AhorcadoEnMichi.kt").flatMap { ruta ->
            File(raiz(), ruta).readLines().withIndex().filter { (_, l) ->
                Regex("""fontSize\s*=\s*(\d+)\.sp""").findAll(l).any { it.groupValues[1].toInt() < 12 }
            }.map { "$ruta:${it.index + 1}" }
        }
        assertEquals(emptyList<String>(), chicos)
    }
}
