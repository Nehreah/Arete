package com.renea.arete_social.feature.ahorcado.integration

import com.renea.arete_social.feature.ahorcado.content.Entrada
import com.renea.arete_social.feature.ahorcado.core.Estado
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.Reglas
import com.renea.arete_social.feature.ahorcado.core.Resultado
import com.renea.arete_social.feature.ahorcado.core.aplicar
import com.renea.arete_social.feature.ahorcado.core.estrellas as estrellasDelNucleo
import com.renea.arete_social.feature.ahorcado.core.verificar
import com.renea.arete_social.feature.tamagotchi.data.PetRepository
import com.renea.arete_social.feature.tamagotchi.model.AperturaSesionJuego
import com.renea.arete_social.feature.tamagotchi.model.CierreSesionJuego
import com.renea.arete_social.feature.tamagotchi.model.RecompensaJuego
import com.renea.arete_social.feature.tamagotchi.model.ResultadoCuidado
import com.renea.arete_social.feature.tamagotchi.model.TipoActividadJuego
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/** Lo que la partida informa al terminar o abandonar. */
sealed interface ResultadoAhorcado {
    /**
     * La partida llegó a su fin (resuelta, sin intentos o sin tiempo). [jugadas] y [resultado]
     * permiten verificarla re-simulando contra [entrada]. [estrellas] es 0 en modo libre; en campaña es
     * lo que la pantalla dice haber ganado, y el puente lo recorta a lo que los errores permiten.
     */
    class Terminada(
        val entrada: Entrada,
        val reglas: Reglas,
        val jugadas: List<Jugada>,
        val resultado: Resultado,
        val estrellas: Int = 0
    ) : ResultadoAhorcado

    /** El jugador salió a mitad de partida (o se perdió la pantalla). Nunca da recompensa. */
    data object Abandonada : ResultadoAhorcado
}

sealed interface AperturaAhorcado {
    data class Lista(val sesionId: String) : AperturaAhorcado

    /** Michi no puede jugar ahora: se explica y se puede volver o jugar SIN recompensa. */
    data class NoDisponible(val motivo: ResultadoCuidado) : AperturaAhorcado

    /** Fallo al abrir (disco, repositorio…). Se informa; jamás se ejecuta «Automático» en su lugar. */
    data class Error(val causa: Throwable) : AperturaAhorcado
}

sealed interface CierreAhorcado {
    /** Se aplicó UNA vez la actividad de jugar. [xpExtra] = experiencia extra concedida. */
    data class Recompensado(val xpExtra: Int) : CierreAhorcado

    /** La partida terminó sin resolverse (errores o tiempo agotados). */
    data object NoResuelta : CierreAhorcado

    /** Se resolvió con menos turnos de los necesarios para contar como jugar. */
    data class PartidaCorta(val minimoTurnos: Int) : CierreAhorcado

    data object Abandonada : CierreAhorcado

    /** Las jugadas no reproducen el resultado informado: no hay recompensa. */
    data object ResultadoInvalido : CierreAhorcado

    /** Al cerrar, Michi ya no podía jugar (se durmió, se agotó…): no se aplicó nada. */
    data class MichiNoPudo(val motivo: ResultadoCuidado) : CierreAhorcado

    data object YaContada : CierreAhorcado

    data object SesionDesconocida : CierreAhorcado

    /** Fallo al guardar. La sesión sigue abierta: se puede reintentar con seguridad (es idempotente). */
    data class Error(val causa: Throwable) : CierreAhorcado

    /** ¿Michi recibió realmente la actividad de jugar? */
    val recompensado: Boolean get() = this is Recompensado
}

/**
 * Puente de dominio entre el Ahorcado y Michi. Es la ÚNICA vía por la que una partida puede afectar
 * a la mascota: el Ahorcado nunca toca la entidad ni la simulación. Contrato:
 *  - [abrir] no consume nada; si Michi no puede jugar no hay sesión.
 *  - [cerrar] aplica como mucho UNA recompensa por sesión (la sesión se reclama una sola vez).
 *  - Abandonar o terminar «sin valor» cierra la sesión sin recompensa ni coste.
 *
 * Reutiliza las sesiones de juego del repositorio de Michi (las mismas que Miau Snake).
 */
interface AhorcadoPlayBridge {
    suspend fun abrir(): AperturaAhorcado
    suspend fun cerrar(sesionId: String, resultado: ResultadoAhorcado): CierreAhorcado
}

class AhorcadoPlayBridgeLocal(
    private val repository: PetRepository,
    private val ownerId: String,
    private val actividad: TipoActividadJuego = TipoActividadJuego.BANAR,
    private val newId: () -> String = { UUID.randomUUID().toString() }
) : AhorcadoPlayBridge {

    private val mutex = Mutex()

    /** Cierres DEFINITIVOS ya resueltos: un segundo cierre (doble toque, recomposición) devuelve lo mismo. */
    private val cierres = HashMap<String, CierreAhorcado>()

    override suspend fun abrir(): AperturaAhorcado = mutex.withLock {
        val id = newId()
        try {
            when (val r = repository.abrirSesionJuego(ownerId, id, actividad)) {
                AperturaSesionJuego.Abierta -> AperturaAhorcado.Lista(id)
                is AperturaSesionJuego.Rechazada -> AperturaAhorcado.NoDisponible(r.motivo)
                AperturaSesionJuego.IdRepetido -> AperturaAhorcado.Error(IllegalStateException("id de sesión repetido"))
                AperturaSesionJuego.NoSoportado -> AperturaAhorcado.Error(IllegalStateException("el repositorio no admite sesiones de juego"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AperturaAhorcado.Error(e)
        }
    }

    override suspend fun cerrar(sesionId: String, resultado: ResultadoAhorcado): CierreAhorcado = mutex.withLock {
        cierres[sesionId]?.let { return@withLock it }
        val cierre = try {
            calcular(sesionId, resultado)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withLock CierreAhorcado.Error(e) // no se memoriza: reintentar es seguro
        }
        cierres[sesionId] = cierre
        cierre
    }

    private suspend fun calcular(sesionId: String, resultado: ResultadoAhorcado): CierreAhorcado {
        // 1) ¿Qué pide la política? Si no hay recompensa, igualmente se cierra la sesión (descartada).
        val sinRecompensa: CierreAhorcado?
        val recompensa: RecompensaJuego
        when (resultado) {
            ResultadoAhorcado.Abandonada -> {
                sinRecompensa = CierreAhorcado.Abandonada
                recompensa = RecompensaJuego.Ninguna
            }
            is ResultadoAhorcado.Terminada -> {
                // El puente no se fía de la UI: re-simula las jugadas y exige que coincidan con el resultado.
                val valida = verificar(resultado.entrada.texto, resultado.reglas, resultado.jugadas, resultado.resultado)
                if (!valida) {
                    sinRecompensa = CierreAhorcado.ResultadoInvalido
                    recompensa = RecompensaJuego.Ninguna
                } else {
                    val minimo = AhorcadoBalance.minimoTurnos(resultado.entrada.texto)
                    recompensa = AhorcadoRewardPolicy.decidir(
                        resuelto = resultado.resultado.resuelto,
                        turnos = resultado.resultado.turnos,
                        estrellas = estrellasPermitidas(resultado),
                        minimoTurnos = minimo
                    )
                    sinRecompensa = when {
                        recompensa.aplicarJugar -> null
                        !resultado.resultado.resuelto -> CierreAhorcado.NoResuelta
                        else -> CierreAhorcado.PartidaCorta(minimo)
                    }
                }
            }
        }

        // 2) Cierre transaccional en el repositorio de Michi.
        return when (val r = repository.cerrarSesionJuego(ownerId, sesionId, recompensa)) {
            is CierreSesionJuego.Aplicado -> CierreAhorcado.Recompensado(r.xpExtra)
            is CierreSesionJuego.Rechazado -> CierreAhorcado.MichiNoPudo(r.motivo)
            CierreSesionJuego.Descartado -> sinRecompensa ?: CierreAhorcado.SesionDesconocida // caducó sin cerrarse
            CierreSesionJuego.YaCerrada -> CierreAhorcado.YaContada
            CierreSesionJuego.SesionDesconocida -> CierreAhorcado.SesionDesconocida
            CierreSesionJuego.NoSoportado -> throw IllegalStateException("el repositorio no admite sesiones de juego")
        }
    }
}

/**
 * El tiempo sobrante no se puede verificar re-simulando, pero los errores sí: las estrellas que pide la
 * pantalla no pueden pasar del techo que esos errores permiten (con todo el tiempo sobrante). Así una
 * pantalla manipulada no regala XP más allá de lo que la partida jugada admite.
 */
private fun estrellasPermitidas(r: ResultadoAhorcado.Terminada): Int {
    var e = Estado.nuevo(r.entrada.texto)
    for (j in r.jugadas) e = aplicar(e, r.reglas, j)
    val techo = estrellasDelNucleo(e, r.reglas.maxErrores, restanteMs = r.reglas.tiempoTotalMs, totalMs = r.reglas.tiempoTotalMs)
    return r.estrellas.coerceIn(0, techo)
}

/** Mensaje corto para la pantalla de resultado. No usa nada de Android. */
fun CierreAhorcado.texto(nombre: String): String = when (this) {
    is CierreAhorcado.Recompensado ->
        if (xpExtra > 0) "$nombre se desfragmentó y quedó reluciente. ¡Extra de +$xpExtra XP!"
        else "$nombre se desfragmentó y quedó reluciente."
    CierreAhorcado.NoResuelta -> "Solo cuenta para analizar si completas la palabra."
    is CierreAhorcado.PartidaCorta -> "Resuelta demasiado rápido: con menos de $minimoTurnos turnos no cuenta para analizar."
    CierreAhorcado.Abandonada -> "Partida abandonada: no cuenta para analizar."
    CierreAhorcado.ResultadoInvalido -> "No se pudo validar la partida, así que $nombre no recibe recompensa."
    is CierreAhorcado.MichiNoPudo -> motivo.texto(nombre) + " Esta partida no cuenta para analizar."
    CierreAhorcado.YaContada -> "Esta partida ya se había contado."
    CierreAhorcado.SesionDesconocida -> "No se encontró la sesión de esta partida: no cuenta para analizar."
    is CierreAhorcado.Error -> "No se pudo guardar el resultado. Inténtalo de nuevo."
}
