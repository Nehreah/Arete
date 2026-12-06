package com.renea.arete_social.feature.ahorcado.core

enum class Fin { RESUELTO, SIN_INTENTOS, SIN_TIEMPO }

/** Estado inmutable de una partida. [objetivo] ya viene normalizado (usa [nuevo]). */
data class Estado(
    val objetivo: String,
    val acertadas: Set<Char> = emptySet(),
    val falladas: Set<Char> = emptySet(),
    val turnos: Int = 0,
    val errores: Int = 0,
    val fin: Fin? = null
) {
    companion object {
        fun nuevo(texto: String): Estado = Estado(objetivo = normalizarTexto(texto))
    }
}

/**
 * ¿Cuenta como jugada? Una letra repetida o inválida no gasta turno y no se envía por la red.
 * Tras el final de la partida ninguna jugada es válida.
 */
fun valida(e: Estado, j: Jugada): Boolean = e.fin == null && when (j) {
    is Jugada.Letra -> normalizar(j.c).let { it.esLetra() && it !in e.acertadas && it !in e.falladas }
    is Jugada.Completa -> soloLetras(normalizarTexto(j.texto)).isNotEmpty()
    Jugada.TiempoAgotado -> true
}

/** Aplica una jugada. Si no es válida devuelve el mismo estado. Resolver tiene prioridad sobre agotar errores. */
fun aplicar(e: Estado, r: Reglas, j: Jugada): Estado {
    if (!valida(e, j)) return e
    val s = when (j) {
        is Jugada.Letra -> {
            val c = normalizar(j.c)
            if (c in e.objetivo) e.copy(acertadas = e.acertadas + c, turnos = e.turnos + 1)
            else e.copy(falladas = e.falladas + c, errores = e.errores + 1, turnos = e.turnos + 1)
        }
        is Jugada.Completa ->
            // Solo letras: tildes, espacios y signos no cuentan
            if (soloLetras(normalizarTexto(j.texto)) == soloLetras(e.objetivo))
                e.copy(acertadas = soloLetras(e.objetivo).toSet(), turnos = e.turnos + 1)
            else e.copy(errores = e.errores + 1, turnos = e.turnos + 1)
        Jugada.TiempoAgotado -> e.copy(errores = e.errores + 1, turnos = e.turnos + 1)
    }
    val resuelto = soloLetras(s.objetivo).all { it in s.acertadas }
    return s.copy(
        fin = when {
            resuelto -> Fin.RESUELTO
            s.errores >= r.maxErrores -> Fin.SIN_INTENTOS
            else -> null
        }
    )
}

/** Individual y duelo: el reloj externo llama a esto cuando vence el tiempo total. No pisa un final anterior. */
fun terminarPorTiempo(e: Estado): Estado = if (e.fin == null) e.copy(fin = Fin.SIN_TIEMPO) else e
