package com.renea.arete_social.feature.ahorcado.core

/** El cooperativo cuenta los errores por jugador, así que el núcleo base nunca corta por errores. */
val SIN_TOPE = Reglas(maxErrores = Int.MAX_VALUE)

/**
 * Estado del cooperativo. [errores] tiene exactamente dos claves (anfitrión e invitado)
 * y [turnoDe] es una de ellas.
 */
data class EstadoCoop(
    val base: Estado,
    val errores: Map<String, Int>,
    val turnoDe: String,
    val fin: Fin? = null
) {
    companion object {
        fun nuevo(texto: String, anfitrion: String, invitado: String, empiezaAnfitrion: Boolean): EstadoCoop {
            require(anfitrion != invitado) { "los dos jugadores deben ser distintos" }
            return EstadoCoop(
                base = Estado.nuevo(texto),
                errores = mapOf(anfitrion to 0, invitado to 0),
                turnoDe = if (empiezaAnfitrion) anfitrion else invitado
            )
        }
    }
}

/**
 * Aplica la jugada del jugador con el turno. Una jugada inválida o posterior al final
 * devuelve el mismo estado: no suma errores y NO pasa el turno (quien recibe algo inválido
 * cierra la partida; eso lo decide la máquina de la Fase 6, no el núcleo).
 */
fun aplicarCoop(c: EstadoCoop, r: ReglasCoop, j: Jugada): EstadoCoop {
    if (c.fin != null || !valida(c.base, j)) return c
    val b = aplicar(c.base, SIN_TOPE, j)
    val nuevos = b.errores - c.base.errores
    val err = c.errores + (c.turnoDe to (c.errores.getValue(c.turnoDe) + nuevos))
    val vivos = err.filterValues { it < r.erroresPorJugador }.keys
    val fin = when {
        b.fin == Fin.RESUELTO -> Fin.RESUELTO
        vivos.isEmpty() -> Fin.SIN_INTENTOS
        else -> null
    }
    val otro = err.keys.first { it != c.turnoDe }
    val siguiente = if (otro in vivos) otro else c.turnoDe // el eliminado pierde sus turnos
    val base = if (fin != null && b.fin == null) b.copy(fin = fin) else b
    return c.copy(base = base, errores = err, turnoDe = siguiente, fin = fin)
}

/** Tiempo total agotado (lo decide el anfitrión). No pisa un final anterior. */
fun terminarPorTiempoCoop(c: EstadoCoop): EstadoCoop =
    if (c.fin == null) c.copy(base = terminarPorTiempo(c.base), fin = Fin.SIN_TIEMPO) else c
