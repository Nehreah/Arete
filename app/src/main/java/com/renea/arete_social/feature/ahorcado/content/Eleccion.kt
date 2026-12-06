package com.renea.arete_social.feature.ahorcado.content

/**
 * Como [elegir], pero evita repetir [evitarId] (la palabra recién jugada) al «jugar otra vez».
 * Devuelve la semilla efectiva junto con la entrada: guardar esa semilla reproduce la misma elección.
 * Solo se usa en partidas locales; el duelo y el cooperativo usan [elegir] con la semilla compartida.
 */
fun elegirSinRepetir(semilla: Long, bolsa: List<Entrada>, evitarId: String?): Pair<Long, Entrada> {
    var s = semilla
    var e = elegir(s, bolsa)
    var intentos = 0
    while (evitarId != null && e.id == evitarId && bolsa.size > 1 && intentos < MAX_INTENTOS_SIN_REPETIR) {
        s += 1
        e = elegir(s, bolsa)
        intentos++
    }
    return s to e
}

private const val MAX_INTENTOS_SIN_REPETIR = 32
