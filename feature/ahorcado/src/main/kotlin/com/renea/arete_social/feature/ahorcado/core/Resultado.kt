package com.renea.arete_social.feature.ahorcado.core

data class Resultado(val resuelto: Boolean, val turnos: Int, val errores: Int)

enum class Veredicto { GANO, EMPATE, PERDIO }

fun Estado.resultado(): Resultado = Resultado(fin == Fin.RESUELTO, turnos, errores)

/** Quien resuelve gana; luego menos turnos; luego menos errores; si todo empata, empate. Si ninguno resuelve, empate. */
fun comparar(yo: Resultado, rival: Resultado): Veredicto = when {
    yo.resuelto && !rival.resuelto -> Veredicto.GANO
    !yo.resuelto && rival.resuelto -> Veredicto.PERDIO
    !yo.resuelto -> Veredicto.EMPATE
    yo.turnos != rival.turnos -> if (yo.turnos < rival.turnos) Veredicto.GANO else Veredicto.PERDIO
    yo.errores != rival.errores -> if (yo.errores < rival.errores) Veredicto.GANO else Veredicto.PERDIO
    else -> Veredicto.EMPATE
}

/**
 * El rival envía sus jugadas y aquí se re-simulan contra el mismo texto.
 * Cualquier jugada inválida (repetida, posterior al final, TiempoAgotado) invalida el mensaje.
 */
fun verificar(texto: String, r: Reglas, jugadas: List<Jugada>, dicho: Resultado): Boolean {
    var e = Estado.nuevo(texto)
    for (j in jugadas) {
        if (j is Jugada.TiempoAgotado || !valida(e, j)) return false
        e = aplicar(e, r, j)
    }
    return e.resultado() == dicho
}
