package com.renea.arete_social.feature.ahorcado.data

import com.renea.arete_social.feature.ahorcado.campaign.NivelSpec
import com.renea.arete_social.feature.ahorcado.content.Dificultad
import com.renea.arete_social.feature.ahorcado.core.Jugada
import com.renea.arete_social.feature.ahorcado.core.esLetra
import com.renea.arete_social.feature.ahorcado.core.normalizar
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras

/**
 * Una partida individual a medias. NO guarda el [com.renea.arete_social.feature.ahorcado.core.Estado]:
 * guarda lo mínimo para reconstruirlo con `aplicar()` (semilla, id de entrada y jugadas) más el
 * tiempo ya consumido. Así un estado corrupto no puede colarse: lo que no se reproduce, se descarta.
 *
 * @param sesionId sesión de Michi que sigue abierta, o null si era práctica.
 * @param nivelId nivel de campaña (`m2n3`), o null si era una partida libre. En campaña [dificultad]
 *   no se usa (se guarda FACIL) y [maxErrores]/[tiempoTotalMs] son los del nivel.
 */
data class PartidaGuardada(
    val semilla: Long,
    val entradaId: String,
    val dificultad: Dificultad,
    val maxErrores: Int,
    val tiempoTotalMs: Long,
    val sesionId: String?,
    val transcurridoMs: Long,
    val jugadas: List<Jugada>,
    val nivelId: String? = null
)

/**
 * Formato de texto `clave=valor`, una por línea. Estricto en lo que se lee: cualquier campo roto
 * o fuera de rango hace que [decode] devuelva null (y la app descarta la partida guardada).
 *
 * jugadas: separadas por coma. `LE` = letra E, `WGATO` = palabra completa (solo letras, Ñ incluida),
 * `T` = tiempo agotado (solo cooperativo; el modo libre nunca lo escribe y al retomar se rechaza).
 */
object PartidaGuardadaCodec {
    const val VERSION = 1
    const val MAX_JUGADAS = 100
    const val MAX_ERRORES = 20
    const val MAX_TIEMPO_MS = 3_600_000L
    private const val MAX_LARGO_COMPLETA = 80

    private val ID_ENTRADA = Regex("[a-z][a-z0-9]{0,2}_[0-9]{3}")
    private val ID_SESION = Regex("[A-Za-z0-9_-]{1,64}")

    fun encode(p: PartidaGuardada): String = buildList {
        add("v=$VERSION")
        add("semilla=${p.semilla}")
        add("entrada=${p.entradaId}")
        add("dif=${p.dificultad.name}")
        p.nivelId?.let { add("nivel=$it") }
        add("errores=${p.maxErrores}")
        add("tiempo=${p.tiempoTotalMs}")
        p.sesionId?.let { add("sesion=$it") }
        add("transcurrido=${p.transcurridoMs}")
        add("jugadas=" + p.jugadas.joinToString(",") { codificar(it) })
    }.joinToString("\n")

    fun decode(text: String?): PartidaGuardada? {
        if (text.isNullOrBlank()) return null
        val kv = HashMap<String, String>()
        for (line in text.lineSequence()) {
            val i = line.indexOf('=')
            if (i > 0) kv[line.substring(0, i).trim()] = line.substring(i + 1).trim()
        }
        if (kv["v"]?.toIntOrNull() != VERSION) return null
        val semilla = kv["semilla"]?.toLongOrNull() ?: return null
        val entradaId = kv["entrada"]?.takeIf { ID_ENTRADA.matches(it) } ?: return null
        val dificultad = Dificultad.desdeNombre(kv["dif"]) ?: return null
        val maxErrores = kv["errores"]?.toIntOrNull()?.takeIf { it in 1..MAX_ERRORES } ?: return null
        val total = kv["tiempo"]?.toLongOrNull()?.takeIf { it in 1_000L..MAX_TIEMPO_MS } ?: return null
        val sesionCruda = kv["sesion"]
        if (sesionCruda != null && !ID_SESION.matches(sesionCruda)) return null
        // Un nivel de campaña de otra versión o dañado: se descarta toda la partida guardada.
        val nivelCrudo = kv["nivel"]
        if (nivelCrudo != null && !NivelSpec.ID_VALIDO.matches(nivelCrudo)) return null
        // Un transcurrido algo mayor que el total es normal (el tick llega un poco tarde): se recorta.
        val transcurrido = kv["transcurrido"]?.toLongOrNull()?.takeIf { it in 0L..MAX_TIEMPO_MS }
            ?.coerceAtMost(total) ?: return null

        val crudas = kv["jugadas"].orEmpty()
        val jugadas = ArrayList<Jugada>()
        if (crudas.isNotEmpty()) {
            val trozos = crudas.split(',')
            if (trozos.size > MAX_JUGADAS) return null
            for (t in trozos) jugadas += decodificar(t) ?: return null
        }
        return PartidaGuardada(semilla, entradaId, dificultad, maxErrores, total, sesionCruda, transcurrido, jugadas, nivelCrudo)
    }

    private fun codificar(j: Jugada): String = when (j) {
        is Jugada.Letra -> {
            val c = normalizar(j.c)
            require(c.esLetra()) { "letra no jugable" }
            "L$c"
        }
        is Jugada.Completa -> {
            val letras = soloLetras(normalizarTexto(j.texto))
            require(letras.isNotEmpty()) { "palabra completa sin letras" }
            "W$letras"
        }
        Jugada.TiempoAgotado -> "T"
    }

    private fun decodificar(t: String): Jugada? = when {
        t == "T" -> Jugada.TiempoAgotado
        t.length == 2 && t[0] == 'L' && t[1].esLetra() -> Jugada.Letra(t[1])
        t.length in 2..(MAX_LARGO_COMPLETA + 1) && t[0] == 'W' && t.substring(1).all { it.esLetra() } ->
            Jugada.Completa(t.substring(1))
        else -> null
    }
}
