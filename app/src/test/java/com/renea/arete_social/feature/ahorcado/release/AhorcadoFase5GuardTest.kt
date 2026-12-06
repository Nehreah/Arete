package com.renea.arete_social.feature.ahorcado.release

import com.renea.arete_social.domain.model.FeatureFlags
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
import com.renea.arete_social.feature.ahorcado.match.AhLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Vigilantes estáticos de la Fase 5 (duelo local). */
class AhorcadoFase5GuardTest {
    private fun modulo(): File =
        listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }

    private fun raiz(): File = File(modulo(), "src/main/java/com/renea/arete_social/feature/ahorcado")

    private fun fuentes(sub: String): List<File> =
        File(raiz(), sub).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private fun imports(f: File) = f.readLines().filter { it.trim().startsWith("import ") }

    @Test fun `el canal del duelo esta registrado como P2P y no es un chat`() {
        assertTrue(ProtocoloCanalesMesh.esCanalP2P(ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH))
        assertTrue(ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH in ProtocoloCanalesMesh.CANALES_CONTROL_P2P)
        assertNotEquals(ProtocoloCanalesMesh.CANAL_AHORCADO_MATCH, ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH)
        // Snake sigue registrado: añadir el canal nuevo no debe quitar el anterior.
        assertTrue(ProtocoloCanalesMesh.esCanalP2P(ProtocoloCanalesMesh.CANAL_MIAUSNAKE_MATCH))
    }

    @Test fun `el duelo esta habilitado sobre el canal P2P privado`() {
        assertTrue("AHORCADO_DUELO debe estar activo tras el cierre de lanzamiento", FeatureFlags.AHORCADO_DUELO)
    }

    @Test fun `el protocolo y las maquinas son Kotlin puro sin Android ni interfaz ni Michi ni la malla`() {
        val infractores = fuentes("match").flatMap { f ->
            imports(f).filter {
                it.contains("android.") || it.contains("androidx.") || it.contains(".ui.") ||
                    it.contains("feature.tamagotchi") || it.contains("domain.mesh") || it.contains("integration")
            }.map { "${f.name}: $it" }
        }
        assertEquals(emptyList<String>(), infractores)
    }

    @Test fun `solo el adaptador de transporte toca la malla de Arete`() {
        val usan = fuentes(".").filter { f -> imports(f).any { it.contains("domain.mesh") } }.map { it.name }
        assertEquals(listOf("AreteAhorcadoTransport.kt"), usan)
    }

    @Test fun `el duelo no puede dar recompensa a Michi`() {
        val duelo = fuentes("match") + File(raiz(), "ui/DueloHub.kt") + File(raiz(), "integration/mesh/AreteAhorcadoTransport.kt")
        val culpables = duelo.filter { f ->
            val t = f.readText()
            Regex("""AhorcadoPlayBridge|AhorcadoRewardPolicy|RecompensaJuego|abrirSesionJuego|cerrarSesionJuego|repository\.""").containsMatchIn(t)
        }.map { it.name }
        assertEquals(emptyList<String>(), culpables)
        // Y la partida del duelo nunca lleva sesión de Michi.
        assertTrue(File(raiz(), "ui/DueloHub.kt").readText().contains("sesionId = null"))
    }

    @Test fun `el host solo arma el duelo con el flag encendido`() {
        val t = File(raiz(), "ui/AhorcadoEnMichi.kt").readText()
        assertTrue(t.contains("FeatureFlags.AHORCADO_DUELO"))
        assertTrue(t.contains("onDuelo = duelo?.let"))
        assertTrue(t.contains("enDuelo && duelo != null"))
    }

    @Test fun `el coordinador solo escucha mientras la pantalla esta abierta`() {
        val hub = File(raiz(), "ui/DueloHub.kt").readText()
        assertTrue(hub.contains("coordinator.start()"))
        assertTrue(hub.contains("coordinator.stop()"))
        val host = File(raiz(), "ui/AhorcadoEnMichi.kt").readText()
        assertFalse("el host no debe arrancar el coordinador por su cuenta", host.contains("duelo.first.start()"))
    }

    @Test fun `el coordinador descarta lo no firmado y lo que no coincide con el remitente autenticado`() {
        val t = File(raiz(), "match/DueloCoordinator.kt").readText()
        assertTrue(t.contains("!m.signed"))
        assertTrue(t.contains("e.senderPeerId != m.authenticatedPeerId"))
        assertTrue(t.contains("contenido.version(config.bolsa) != config.version"))
    }

    @Test fun `la maquina nunca se fia del resultado del rival`() {
        val t = File(raiz(), "match/DueloMachine.kt").readText()
        assertTrue(t.contains("verificar(entrada.texto, reglas, wire.jugadas, wire.resultado)"))
        assertTrue(t.contains("ResultadoCodec.idDe(sessionId, wire.resultado, wire.jugadas) == wire.id"))
    }

    @Test fun `los mensajes tienen un tope propio muy por debajo del de la malla`() {
        assertTrue(AhLimits.MAX_ENVELOPE_CHARS in 500..14_000)
        assertTrue(AhLimits.MAX_RESULT_PAYLOAD < AhLimits.MAX_ENVELOPE_CHARS)
    }

    @Test fun `el codec del duelo no reutiliza el de Miau Snake`() {
        val infractores = (fuentes("match") + fuentes("integration/mesh")).filter { f ->
            imports(f).any { it.contains("feature.miausnake") }
        }.map { it.name }
        assertEquals(emptyList<String>(), infractores)
    }
}
