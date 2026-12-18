package com.renea.arete_social.feature.auth

import com.renea.arete_social.domain.model.PublicacionPerfil
import com.renea.arete_social.domain.model.TipoPublicacionPerfil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SincronizacionPerfilBitacoraTest {
    @Test
    fun reintentaAlAbrirLaCuentaYCancelaLaObservacionAlCambiarOCerrarSesion() = runTest {
        val publicaciones = MutableStateFlow(emptyList<PublicacionPerfil>())
        val escrituras = mutableListOf<String>()
        var cuenta = "A"
        var almacenDisponible = false
        var escrituraConfirmada = true
        var anuncios = 0
        val sincronizacion = SincronizacionPerfilBitacora(
            scope = backgroundScope,
            cuentaActual = { cuenta },
            publicacionesVigentes = publicaciones,
            leerPublicaciones = { id ->
                publicaciones.value.filter { it.usuarioId == id }.takeIf { almacenDisponible && cuenta == id }
            },
            depurarVencidas = { true },
            actualizarCopia = { id, notas ->
                escrituras += "$id:${notas.joinToString { it.id }}"
                escrituraConfirmada
            },
            anunciarPerfil = { anuncios++ }
        )

        sincronizacion.iniciar("A")
        runCurrent()
        assertEquals(emptyList<String>(), escrituras)
        almacenDisponible = true
        sincronizacion.iniciar("A")
        runCurrent()
        sincronizacion.iniciar("A")
        assertEquals(listOf("A:", "A:"), escrituras)
        assertEquals(1, anuncios)

        cuenta = "B"
        publicaciones.value = listOf(nota("b", cuenta))
        runCurrent()
        assertEquals(listOf("A:", "A:"), escrituras)
        escrituraConfirmada = false
        sincronizacion.iniciar("B")
        runCurrent()
        assertEquals(listOf("A:", "A:", "B:b", "B:b"), escrituras)
        assertEquals(1, anuncios)

        sincronizacion.detener()
        escrituraConfirmada = true
        publicaciones.value = listOf(nota("b2", cuenta))
        runCurrent()
        assertEquals(listOf("A:", "A:", "B:b", "B:b"), escrituras)
        assertEquals(1, anuncios)
    }

    private fun nota(id: String, cuenta: String) = PublicacionPerfil(
        id = id, usuarioId = cuenta, tipo = TipoPublicacionPerfil.TEXTO_RETRO, contenido = id
    )
}
