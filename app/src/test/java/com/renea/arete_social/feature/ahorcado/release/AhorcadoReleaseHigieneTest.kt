package com.renea.arete_social.feature.ahorcado.release

import com.renea.arete_social.domain.model.FeatureFlags
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.feature.ahorcado.content.ContenidoTestSupport.contenidoReal
import com.renea.arete_social.feature.ahorcado.content.ValidadorContenido
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Fase 6 y 7: vigilantes de higiene de release del Ahorcado de Michi.
 * Comprueban canal P2P, flags, pureza de dominio, privacidad, accesibilidad, contenido con fuente y
 * ausencia de textos o logs de depuración.
 */
class AhorcadoReleaseHigieneTest {
    private fun modulo(): File =
        listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }

    private fun raiz(): File = File(modulo(), "src/main/java/com/renea/arete_social/feature/ahorcado")

    private fun fuentes(sub: String? = null): List<File> =
        (if (sub == null) raiz() else File(raiz(), sub))
            .walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun imports(f: File) = f.readLines().filter { it.trim().startsWith("import ") }

    @Test fun `duelo y cooperativo estan habilitados sobre el canal P2P privado`() {
        assertTrue("AHORCADO_DUELO debe estar activo para el lanzamiento", FeatureFlags.AHORCADO_DUELO)
        assertTrue("AHORCADO_COOP debe estar activo para el lanzamiento", FeatureFlags.AHORCADO_COOP)
        assertTrue(ProtocoloCanalesMesh.esCanalP2P(ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH))
        assertTrue(ProtocoloCanalesMesh.esCanalP2P(ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH))
    }

    @Test fun `el juego no declara permisos propios ni escribe logs o depuracion`() {
        val log = Regex("""\b(Log\.[dviwe]|println)\(""")
        val debugMarcas = Regex("""\b(TODO|FIXME)\b|(?i:Lorem ipsum|debugText)""")
        val permisos = fuentes().filter { "android.permission" in it.readText() }.map { it.name }
        val logs = fuentes().filter { log.containsMatchIn(it.readText()) }.map { it.name }
        val marcas = fuentes().filter { debugMarcas.containsMatchIn(it.readText()) }.map { it.name }
        assertEquals("Permisos en el juego", emptyList<String>(), permisos)
        assertEquals("Logs en el juego", emptyList<String>(), logs)
        assertEquals("Marcas de depuración en el juego", emptyList<String>(), marcas)
    }

    @Test fun `todo el texto visible de la UI mide al menos 12 sp`() {
        val chicos = fuentes("ui").flatMap { f ->
            f.readLines().withIndex().filter { (_, l) ->
                Regex("""fontSize\s*=\s*(\d+)\.sp""").findAll(l).any { it.groupValues[1].toInt() < 12 }
            }.map { (i, _) -> "${f.name}:${i + 1}" }
        }
        assertEquals("Texto por debajo de 12 sp", emptyList<String>(), chicos)
    }

    @Test fun `los controles tactiles cumplen los 48 dp y tienen semantica de accesibilidad`() {
        val coopHub = File(raiz(), "ui/CoopHub.kt").readText()
        assertTrue(coopHub.contains("liveRegion"))
        assertTrue(coopHub.contains("heading()"))
        assertTrue(coopHub.contains("contentDescription"))
        assertTrue(coopHub.contains("eliminado"))
        val pantalla = File(raiz(), "ui/PantallaJuego.kt").readText()
        assertTrue(pantalla.contains("minHeight = 48.dp"))
    }

    @Test fun `el cooperativo nunca da recompensa a Michi ni arranca su coordinador fuera de CoopHub`() {
        val coopArchivos = listOf(
            File(raiz(), "match/CoopMachine.kt"),
            File(raiz(), "match/CoopCoordinator.kt"),
            File(raiz(), "ui/CoopHub.kt")
        )
        val culpables = coopArchivos.filter { f ->
            Regex("""AhorcadoPlayBridge|AhorcadoRewardPolicy|RecompensaJuego|abrirSesionJuego|cerrarSesionJuego|repository\.""")
                .containsMatchIn(f.readText())
        }.map { it.name }
        assertEquals(emptyList<String>(), culpables)
        assertTrue(coopArchivos.last().readText().contains("coordinator.start()"))
        assertTrue(coopArchivos.last().readText().contains("coordinator.stop()"))
        val host = File(raiz(), "ui/AhorcadoEnMichi.kt").readText()
        assertFalse("el host no debe arrancar CoopCoordinator por su cuenta", host.contains("coop.first.start()"))
        assertTrue(host.contains("FeatureFlags.AHORCADO_COOP"))
    }

    @Test fun `solo el adaptador de transporte toca la malla y match sigue siendo Kotlin puro`() {
        val usanMesh = fuentes().filter { f -> imports(f).any { it.contains("domain.mesh") } }.map { it.name }
        assertEquals(listOf("AreteAhorcadoTransport.kt"), usanMesh)
        val impuros = fuentes("match").flatMap { f ->
            imports(f).filter {
                it.contains("android.") || it.contains("androidx.") || it.contains(".ui.") ||
                    it.contains("feature.tamagotchi") || it.contains("domain.mesh") || it.contains("integration")
            }.map { "${f.name}: $it" }
        }
        assertEquals(emptyList<String>(), impuros)
    }

    @Test fun `todo el contenido empaquetado tiene fuente, categoria y pasa validacion`() {
        val c = contenidoReal()
        val todas = c.todas
        assertEquals(emptyList<String>(), ValidadorContenido.problemas(todas))
        assertTrue(todas.all { it.fuente.isNotBlank() && it.categoria.isNotBlank() })
    }
}
