package com.renea.arete_social.feature.ahorcado.integration

import com.renea.arete_social.feature.ahorcado.integration.AhorcadoTestGames.gato
import com.renea.arete_social.feature.ahorcado.integration.AhorcadoTestGames.letras
import com.renea.arete_social.feature.miausnake.integration.Fixtures.adulta
import com.renea.arete_social.feature.miausnake.integration.Fixtures.t0
import com.renea.arete_social.feature.miausnake.integration.RepoSesionesFake
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Las estrellas que pide la pantalla no pueden pasar de lo que permiten los errores de la partida. */
class AhorcadoPlayBridgeCampanaTest {
    private suspend fun cerrar(res: ResultadoAhorcado.Terminada): CierreAhorcado {
        val b = AhorcadoPlayBridgeLocal(RepoSesionesFake(adulta(), t0), "u")
        val id = (b.abrir() as AperturaAhorcado.Lista).sesionId
        return b.cerrar(id, res)
    }

    @Test fun `una victoria limpia conserva las 3 estrellas`() = runTest {
        assertEquals(CierreAhorcado.Recompensado(3), cerrar(AhorcadoTestGames.victoria(estrellas = 3)))
    }

    @Test fun `con 3 errores de 6 la pantalla no puede cobrar mas de 2`() = runTest {
        assertEquals(CierreAhorcado.Recompensado(2), cerrar(AhorcadoTestGames.terminada(gato, letras("BCDGATO"), estrellas = 3)))
    }

    @Test fun `con 4 errores de 6 solo vale 1`() = runTest {
        assertEquals(CierreAhorcado.Recompensado(1), cerrar(AhorcadoTestGames.terminada(gato, letras("BCDEGATO"), estrellas = 3)))
    }

    @Test fun `estrellas negativas se tratan como cero`() = runTest {
        assertEquals(CierreAhorcado.Recompensado(0), cerrar(AhorcadoTestGames.victoria(estrellas = -2)))
    }

    @Test fun `pedir menos de lo permitido se respeta`() = runTest {
        assertEquals(CierreAhorcado.Recompensado(1), cerrar(AhorcadoTestGames.victoria(estrellas = 1)))
    }
}
