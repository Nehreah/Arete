package com.renea.arete_social.feature.ahorcado.content

import com.renea.arete_social.feature.ahorcado.core.esLetra
import com.renea.arete_social.feature.ahorcado.core.normalizar
import com.renea.arete_social.feature.ahorcado.core.normalizarTexto
import com.renea.arete_social.feature.ahorcado.core.soloLetras
import java.text.Normalizer

/**
 * Reglas de contenido (Fase 2):
 * - ids y textos sin duplicados (los textos se comparan normalizados, sin tildes ni signos);
 * - solo letras, espacios y signos de puntuación; sin dígitos;
 * - largo dentro del rango de la bolsa;
 * - toda letra debe poder jugarse (A-Z o Ñ tras normalizar), si no la partida sería imposible;
 * - fuente y categoría presentes;
 * - el id lleva el prefijo de su bolsa (p1_001, f3_017...) para que no se mezclen.
 */
object ValidadorContenido {
    /** Signos permitidos además de letras y espacios. */
    const val SIGNOS_PERMITIDOS = ".,;:¿?¡!-—…\"'«»()"

    private val ID_VALIDO = Regex("^[a-z][a-z0-9]{0,2}_[0-9]{3}$")

    /** Devuelve la lista de problemas; vacía si todo está bien. */
    fun problemas(entradas: List<Entrada>): List<String> {
        val out = ArrayList<String>()
        val ids = HashSet<String>()
        val textos = HashMap<String, String>()
        for (e in entradas) {
            val ref = "${e.bolsa}/${e.id}"
            if (!ID_VALIDO.matches(e.id)) out += "$ref: id con formato inválido"
            if (!e.id.startsWith(e.bolsa.name.lowercase() + "_")) out += "$ref: el id no corresponde a la bolsa"
            if (!ids.add(e.id)) out += "$ref: id duplicado"

            val t = e.texto
            if (t.isBlank()) { out += "$ref: texto vacío"; continue }
            if (t != t.trim()) out += "$ref: espacios al inicio o al final"
            if (t.contains("  ")) out += "$ref: espacios dobles"
            if (t.length !in e.bolsa.largoMin..e.bolsa.largoMax) {
                out += "$ref: largo ${t.length} fuera de ${e.bolsa.largoMin}..${e.bolsa.largoMax}"
            }
            val raros = t.filter { !caracterPermitido(it) }.toSet()
            if (raros.isNotEmpty()) out += "$ref: caracteres no permitidos $raros"
            if (!Normalizer.isNormalized(t, Normalizer.Form.NFC)) out += "$ref: el texto debe estar en forma NFC"
            val injugables = t.filter { it.isLetter() && !normalizar(it).esLetra() }.toSet()
            if (injugables.isNotEmpty()) out += "$ref: letras que el teclado no puede jugar $injugables"
            if (e.bolsa.esPalabra && !t.all { it.isLetter() }) out += "$ref: una palabra suelta solo lleva letras"
            if (soloLetras(normalizarTexto(t)).isEmpty()) out += "$ref: sin letras jugables"

            val clave = soloLetras(normalizarTexto(t))
            textos[clave]?.let { out += "$ref: texto duplicado de $it" } ?: run { textos[clave] = ref }

            if (e.fuente.isBlank()) out += "$ref: falta la fuente"
            if (e.categoria.isBlank()) out += "$ref: falta la categoría"
        }
        return out
    }

    /** Problemas de cantidad: cada bolsa debe tener al menos [minimo] entradas. */
    fun problemasDeCantidad(entradas: List<Entrada>, minimo: (Bolsa) -> Int): List<String> =
        Bolsa.entries.mapNotNull { b ->
            val n = entradas.count { it.bolsa == b }
            val min = minimo(b)
            if (n < min) "bolsa $b: $n entradas, se necesitan al menos $min" else null
        }

    fun validar(entradas: List<Entrada>) {
        val p = problemas(entradas)
        if (p.isNotEmpty()) throw ContenidoInvalido(p)
    }

    private fun caracterPermitido(c: Char): Boolean =
        c.isLetter() || c == ' ' || c in SIGNOS_PERMITIDOS
}
