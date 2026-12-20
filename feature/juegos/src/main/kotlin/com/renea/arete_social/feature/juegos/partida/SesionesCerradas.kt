package com.renea.arete_social.feature.juegos.partida

private const val MAX_SESIONES_RECIENTES = 20

/** Historial breve de un coordinador. Su dueño lo consulta y actualiza bajo el candado de partida. */
internal class SesionesCerradas {
    private val ids = LinkedHashSet<String>()

    operator fun contains(id: String): Boolean = id in ids

    fun registrar(id: String) {
        if (ids.add(id) && ids.size > MAX_SESIONES_RECIENTES) ids.remove(ids.first())
    }
}
