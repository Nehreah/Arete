package com.renea.arete_social.feature.ahorcado.core

/** Reloj monótono inyectable. En Android será SystemClock.elapsedRealtime; en las pruebas, uno falso. */
fun interface Reloj {
    fun ahoraMs(): Long
}

/**
 * Cronómetro con pausa (pasar a segundo plano) y restauración (partida guardada).
 * No avisa a nadie: quien aloja la partida lo consulta en cada tick con [vencido].
 */
class Cronometro(private val reloj: Reloj, val limiteMs: Long) {
    private var acumuladoMs = 0L
    private var inicioMs: Long? = null

    init {
        require(limiteMs > 0) { "limiteMs debe ser positivo" }
    }

    val corriendo: Boolean get() = inicioMs != null

    fun iniciar() {
        if (inicioMs == null) inicioMs = reloj.ahoraMs()
    }

    fun pausar() {
        val inicio = inicioMs ?: return
        acumuladoMs += (reloj.ahoraMs() - inicio).coerceAtLeast(0L)
        inicioMs = null
    }

    /** Vuelve a cero y se detiene (por ejemplo, al empezar cada turno del cooperativo). */
    fun reiniciar() {
        acumuladoMs = 0L
        inicioMs = null
    }

    /** Retoma una partida guardada: queda pausado con ese tiempo ya consumido. */
    fun restaurar(transcurridoMs: Long) {
        acumuladoMs = transcurridoMs.coerceAtLeast(0L)
        inicioMs = null
    }

    fun transcurridoMs(): Long =
        acumuladoMs + (inicioMs?.let { (reloj.ahoraMs() - it).coerceAtLeast(0L) } ?: 0L)

    fun restanteMs(): Long = (limiteMs - transcurridoMs()).coerceAtLeast(0L)

    fun vencido(): Boolean = transcurridoMs() >= limiteMs
}

/** Individual y duelo: si venció el tiempo total, la partida termina como no resuelta. */
fun aplicarVencimiento(e: Estado, total: Cronometro): Estado =
    if (total.vencido()) terminarPorTiempo(e) else e

/**
 * Cooperativo: si venció el turno propio, devuelve la jugada que hay que aplicar y enviar.
 * El otro teléfono nunca la genera por su cuenta, para que los dos estados no diverjan.
 */
fun jugadaPorVencimiento(turno: Cronometro): Jugada? =
    if (turno.vencido()) Jugada.TiempoAgotado else null
