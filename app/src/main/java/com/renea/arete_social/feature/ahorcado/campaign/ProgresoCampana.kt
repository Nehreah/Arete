package com.renea.arete_social.feature.ahorcado.campaign

import com.renea.arete_social.feature.ahorcado.integration.AhorcadoBalance

/**
 * Lo que pasó al registrar el resultado de un nivel.
 *
 * @property progreso el progreso tras registrar (el mismo objeto si nada cambió).
 * @property estrellas mejor marca del nivel tras registrar.
 * @property primeraVez el nivel se superó por primera vez.
 * @property mejoro ya estaba superado y esta vez se igualó hacia arriba (más estrellas).
 * @property desbloqueo nivel que se abrió al superar este por primera vez (null si no abrió nada).
 */
data class RegistroCampana(
    val progreso: ProgresoCampana,
    val nivel: NivelSpec,
    val estrellas: Int,
    val primeraVez: Boolean,
    val mejoro: Boolean,
    val desbloqueo: NivelSpec?
) {
    /** ¿Cambió algo que haya que guardar? */
    val cambio: Boolean get() = primeraVez || mejoro

    /** Mensaje para la pantalla de resultado; null si no hay novedad. */
    fun mensaje(): String? {
        val d = desbloqueo
        return when {
            primeraVez && d == null -> "¡Completaste toda la campaña!"
            primeraVez && d != null && d.numero == 1 ->
                "¡Mundo ${d.mundo} desbloqueado: ${d.infoMundo.titulo}!"
            primeraVez && d != null ->
                "¡Nivel superado! Se desbloqueó " + if (d.esJefe) "el jefe del mundo." else "el nivel ${d.numero}."
            mejoro -> "¡Nuevo mejor resultado! ${textoEstrellas(estrellas)}"
            else -> null
        }
    }
}

/**
 * Progreso de la campaña: la mejor marca (1 a 3 estrellas) de cada nivel superado. Inmutable.
 *
 * Reglas:
 *  - Los niveles se desbloquean en orden: se necesita haber superado el anterior (tras el jefe de un
 *    mundo se abre el primer nivel del siguiente). No se pueden saltar niveles.
 *  - Superar un nivel es completar el texto (1 estrella). Una derrota no registra nada.
 *  - Se guarda la MEJOR marca: repetir un nivel nunca baja las estrellas.
 */
class ProgresoCampana private constructor(private val porNivel: Map<String, Int>) {

    fun estrellas(nivel: NivelSpec): Int = porNivel[nivel.id] ?: 0

    fun superado(nivel: NivelSpec): Boolean = estrellas(nivel) > 0

    /** ¿Se puede jugar? El primero siempre; el resto, si el anterior está superado. */
    fun desbloqueado(nivel: NivelSpec): Boolean {
        if (CatalogoCampana.nivel(nivel.id) != nivel) return false
        val anterior = CatalogoCampana.anterior(nivel) ?: return true
        return superado(anterior)
    }

    val totalEstrellas: Int get() = porNivel.values.sum()

    val nivelesSuperados: Int get() = porNivel.size

    fun estrellasDelMundo(mundo: Int): Int = CatalogoCampana.delMundo(mundo).sumOf { estrellas(it) }

    fun mundoSuperado(mundo: Int): Boolean = CatalogoCampana.delMundo(mundo).all { superado(it) }

    val completa: Boolean get() = CatalogoCampana.niveles.all { superado(it) }

    /** El primer nivel jugable que falta por superar («continuar campaña»); null si ya está completa. */
    fun proximoNivel(): NivelSpec? = CatalogoCampana.niveles.firstOrNull { !superado(it) && desbloqueado(it) }

    /**
     * Registra el resultado de [nivel]. Con 0 estrellas (no se completó), con un nivel que no es del
     * catálogo o con uno todavía bloqueado no cambia nada. Con más de [AhorcadoBalance.MAX_ESTRELLAS]
     * se recorta al tope.
     */
    fun registrar(nivel: NivelSpec, obtenidas: Int): RegistroCampana {
        val ganadas = obtenidas.coerceIn(0, AhorcadoBalance.MAX_ESTRELLAS)
        val antes = estrellas(nivel)
        val sinCambio = RegistroCampana(this, nivel, antes, primeraVez = false, mejoro = false, desbloqueo = null)
        if (ganadas == 0 || !desbloqueado(nivel) || ganadas <= antes) return sinCambio
        val primera = antes == 0
        return RegistroCampana(
            progreso = ProgresoCampana(porNivel + (nivel.id to ganadas)),
            nivel = nivel,
            estrellas = ganadas,
            primeraVez = primera,
            mejoro = !primera,
            desbloqueo = if (primera) CatalogoCampana.siguiente(nivel) else null
        )
    }

    /**
     * Formato de texto, una línea `id=estrellas` por nivel superado en el orden del catálogo, tras
     * `v=1`. Al leer se ignora lo que no se entiende (ids desconocidos, estrellas fuera de 1..3):
     * es mejor conservar el resto del progreso que borrarlo todo por una línea rota.
     */
    fun aTexto(): String = buildString {
        append("v=").append(VERSION).append('\n')
        for (n in CatalogoCampana.niveles) {
            val e = porNivel[n.id] ?: continue
            append(n.id).append('=').append(e).append('\n')
        }
    }

    override fun equals(other: Any?): Boolean = other is ProgresoCampana && other.porNivel == porNivel

    override fun hashCode(): Int = porNivel.hashCode()

    override fun toString(): String = "ProgresoCampana($porNivel)"

    companion object {
        const val VERSION = 1

        val VACIO = ProgresoCampana(emptyMap())

        fun deTexto(texto: String?): ProgresoCampana {
            if (texto.isNullOrBlank()) return VACIO
            val mapa = LinkedHashMap<String, Int>()
            var version: Int? = null
            for (linea in texto.lineSequence()) {
                val i = linea.indexOf('=')
                if (i <= 0) continue
                val clave = linea.substring(0, i).trim()
                val valor = linea.substring(i + 1).trim()
                if (clave == "v") {
                    version = valor.toIntOrNull()
                    continue
                }
                val nivel = CatalogoCampana.nivel(clave) ?: continue
                val e = valor.toIntOrNull()?.takeIf { it in 1..AhorcadoBalance.MAX_ESTRELLAS } ?: continue
                mapa[nivel.id] = maxOf(mapa[nivel.id] ?: 0, e)
            }
            return if (version == VERSION) ProgresoCampana(mapa) else VACIO
        }
    }
}
