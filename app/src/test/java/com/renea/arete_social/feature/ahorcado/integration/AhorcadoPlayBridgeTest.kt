package com.renea.arete_social.feature.ahorcado.integration

import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Resultado
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoTestGames.gato
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoTestGames.letras
import com.renea.arete_social.feature.miausnake.integration.Fixtures.HORA
import com.renea.arete_social.feature.miausnake.integration.Fixtures.adulta
import com.renea.arete_social.feature.miausnake.integration.Fixtures.t0
import com.renea.arete_social.feature.miausnake.integration.RepoSesionesFake
import com.renea.arete_social.feature.tamagotchi.logic.banar
import com.renea.arete_social.feature.tamagotchi.logic.ganarXp
import com.renea.arete_social.feature.tamagotchi.model.EstadoSesionJuego
import com.renea.arete_social.feature.tamagotchi.model.PetBalance
import com.renea.arete_social.feature.tamagotchi.model.ResultadoCuidado
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AhorcadoPlayBridgeTest {
    private fun repo() = RepoSesionesFake(adulta(), t0)
    private fun puente(r: RepoSesionesFake) = AhorcadoPlayBridgeLocal(r, "u")
    private suspend fun AhorcadoPlayBridgeLocal.lista(): String = (abrir() as AperturaAhorcado.Lista).sesionId

    @Test fun `abrir no consume nada`() = runTest {
        val r = repo(); val antes = r.pet
        puente(r).lista()
        assertEquals(antes, r.pet)
        assertEquals(1, r.libro.sesiones.count { it.estado == EstadoSesionJuego.ABIERTA })
    }

    @Test fun `si Michi no puede jugar no hay sesion y se explica`() = runTest {
        val r = RepoSesionesFake(adulta { copy(isSleeping = true) }, t0)
        assertEquals(AperturaAhorcado.NoDisponible(ResultadoCuidado.DORMIDA), puente(r).abrir())
        assertTrue(r.libro.sesiones.isEmpty())
    }

    @Test fun `resolver da exactamente la actividad de Analizar sin XP extra en modo libre`() = runTest {
        val r = repo(); val b = puente(r); val id = b.lista()
        assertEquals(CierreAhorcado.Recompensado(0), b.cerrar(id, AhorcadoTestGames.victoria()))
        assertEquals(adulta().banar(t0).pet, r.pet)
        assertEquals(0, r.playLlamadas) // no pasa por el camino Automatico
    }

    @Test fun `las estrellas de campana suman XP extra`() = runTest {
        val r = repo(); val b = puente(r); val id = b.lista()
        assertEquals(CierreAhorcado.Recompensado(2), b.cerrar(id, AhorcadoTestGames.victoria(estrellas = 2)))
        assertEquals(adulta().banar(t0).pet.ganarXp(2, t0), r.pet)
    }

    @Test fun `una palabra con pocas letras distintas igual puede recompensarse`() = runTest {
        val r = repo(); val b = puente(r); val id = b.lista()
        val papa = AhorcadoTestGames.terminada(AhorcadoTestGames.papa, letras("PA"))
        assertEquals(CierreAhorcado.Recompensado(0), b.cerrar(id, papa))
    }

    @Test fun `resolver demasiado rapido no cuenta ni inicia espera`() = runTest {
        val r = repo(); val b = puente(r); val id = b.lista(); val antes = r.pet
        assertEquals(CierreAhorcado.PartidaCorta(AhorcadoBalance.MIN_TURNOS_RECOMPENSA), b.cerrar(id, AhorcadoTestGames.corta()))
        assertEquals(antes, r.pet)
        assertTrue(b.abrir() is AperturaAhorcado.Lista) // sin espera: se puede volver a jugar
    }

    @Test fun `sin intentos o sin tiempo no da recompensa`() = runTest {
        for (res in listOf(AhorcadoTestGames.perdida(), AhorcadoTestGames.sinTiempo())) {
            val r = repo(); val b = puente(r); val id = b.lista(); val antes = r.pet
            assertEquals(CierreAhorcado.NoResuelta, b.cerrar(id, res))
            assertEquals(antes, r.pet)
            assertEquals(EstadoSesionJuego.DESCARTADA, r.libro.buscar(id)?.estado)
        }
    }

    @Test fun `abandonar no da recompensa ni coste`() = runTest {
        val r = repo(); val b = puente(r); val id = b.lista(); val antes = r.pet
        assertEquals(CierreAhorcado.Abandonada, b.cerrar(id, ResultadoAhorcado.Abandonada))
        assertEquals(antes, r.pet)
        assertEquals(EstadoSesionJuego.DESCARTADA, r.libro.buscar(id)?.estado)
    }

    @Test fun `un resultado que no cuadra con las jugadas no da recompensa`() = runTest {
        val v = AhorcadoTestGames.victoria()
        val falsos = listOf(
            // dice haber resuelto sin jugar nada
            ResultadoAhorcado.Terminada(gato, v.reglas, emptyList(), Resultado(true, 4, 0)),
            // turnos inflados
            ResultadoAhorcado.Terminada(gato, v.reglas, v.jugadas, Resultado(true, 5, 0)),
            // letra repetida
            ResultadoAhorcado.Terminada(gato, v.reglas, letras("GGATO"), Resultado(true, 4, 0)),
            // TiempoAgotado no existe fuera del cooperativo
            ResultadoAhorcado.Terminada(gato, v.reglas, letras("G") + Jugada.TiempoAgotado, Resultado(false, 2, 1)),
            // jugadas de otra palabra
            ResultadoAhorcado.Terminada(AhorcadoTestGames.pato, v.reglas, v.jugadas, v.resultado)
        )
        for (f in falsos) {
            val r = repo(); val b = puente(r); val id = b.lista(); val antes = r.pet
            assertEquals(CierreAhorcado.ResultadoInvalido, b.cerrar(id, f))
            assertEquals(antes, r.pet)
        }
    }

    @Test fun `doble toque secuencial devuelve lo mismo y aplica una vez`() = runTest {
        val r = repo(); val b = puente(r); val id = b.lista(); val v = AhorcadoTestGames.victoria()
        val a = b.cerrar(id, v); val c = b.cerrar(id, v)
        assertEquals(a, c)
        assertEquals(1, r.pet.vecesLimpiadoHoy)
        assertEquals(1, r.cerrarLlamadas)
    }

    @Test fun `doble toque concurrente aplica una sola vez`() = runTest {
        val r = repo(); val b = puente(r); val id = b.lista(); val v = AhorcadoTestGames.victoria()
        val res = coroutineScope { List(10) { async { b.cerrar(id, v) } }.awaitAll() }
        assertEquals(1, res.toSet().size)
        assertEquals(1, r.pet.vecesLimpiadoHoy)
    }

    @Test fun `dos puentes cerrando la misma sesion a la vez - solo uno cobra`() = runTest {
        val r = repo(); val id = puente(r).lista(); val v = AhorcadoTestGames.victoria()
        val res = coroutineScope { List(2) { async { puente(r).cerrar(id, v) } }.awaitAll() }
        assertEquals(1, res.count { it is CierreAhorcado.Recompensado })
        assertEquals(1, res.count { it == CierreAhorcado.YaContada })
        assertEquals(1, r.pet.vecesLimpiadoHoy)
    }

    @Test fun `una sesion desconocida no aplica nada`() = runTest {
        val r = repo(); val antes = r.pet
        assertEquals(CierreAhorcado.SesionDesconocida, puente(r).cerrar("no-existe", AhorcadoTestGames.victoria()))
        assertEquals(antes, r.pet)
    }

    @Test fun `tras la recompensa rige la espera de Analizar`() = runTest {
        val r = RepoSesionesFake(adulta { copy(hygiene = 40) }, t0)
        val b = puente(r); b.cerrar(b.lista(), AhorcadoTestGames.victoria())
        r.ahora = t0 + 2 * HORA
        assertEquals(AperturaAhorcado.NoDisponible(ResultadoCuidado.EN_ESPERA), b.abrir())
        r.ahora = t0 + PetBalance.COOLDOWN_CLEAN_MILLIS + 1
        assertTrue(b.abrir() is AperturaAhorcado.Lista)
    }

    @Test fun `si Michi se duerme mientras se juega no se aplica nada`() = runTest {
        val r = repo(); val b = puente(r); val id = b.lista()
        r.forzar(r.pet.copy(isSleeping = true)); val antes = r.pet
        assertEquals(CierreAhorcado.MichiNoPudo(ResultadoCuidado.DORMIDA), b.cerrar(id, AhorcadoTestGames.victoria()))
        assertEquals(antes, r.pet)
    }

    @Test fun `error de carga se informa y Automatico nunca se ejecuta`() = runTest {
        val r = repo(); r.fallarAbrir = java.io.IOException("disco")
        assertTrue(puente(r).abrir() is AperturaAhorcado.Error)
        assertEquals(0, r.playLlamadas)
        assertEquals(adulta(), r.pet)
    }

    @Test fun `un fallo al guardar se puede reintentar sin duplicar`() = runTest {
        val r = repo(); val b = puente(r); val id = b.lista(); val v = AhorcadoTestGames.victoria()
        r.fallosCierrePendientes = 1
        assertTrue(b.cerrar(id, v) is CierreAhorcado.Error)
        assertEquals(EstadoSesionJuego.ABIERTA, r.libro.buscar(id)?.estado)
        assertTrue(b.cerrar(id, v) is CierreAhorcado.Recompensado)
        assertEquals(1, r.pet.vecesLimpiadoHoy)
    }

    @Test fun `un repositorio sin soporte da error y no aplica nada`() = runTest {
        val r = repo(); r.soportaSesiones = false
        assertTrue(puente(r).abrir() is AperturaAhorcado.Error)
        assertEquals(adulta(), r.pet)
    }

    @Test fun `los mensajes de cierre no quedan vacios`() {
        val todos = listOf(
            CierreAhorcado.Recompensado(0), CierreAhorcado.Recompensado(2), CierreAhorcado.NoResuelta,
            CierreAhorcado.PartidaCorta(3), CierreAhorcado.Abandonada, CierreAhorcado.ResultadoInvalido,
            CierreAhorcado.MichiNoPudo(ResultadoCuidado.DORMIDA), CierreAhorcado.YaContada,
            CierreAhorcado.SesionDesconocida, CierreAhorcado.Error(RuntimeException("x"))
        )
        assertTrue(todos.all { it.texto("Michi").isNotBlank() })
    }
}
