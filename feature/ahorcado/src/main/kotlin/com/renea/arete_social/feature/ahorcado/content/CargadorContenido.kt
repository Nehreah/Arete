package com.renea.arete_social.feature.ahorcado.content

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * Lee y valida el contenido a partir de texto JSON. No depende de Android: la app le pasa
 * el texto de los assets (`ahorcado/palabras.json` y `ahorcado/frases.json`) y las pruebas
 * lo leen del classpath.
 *
 * Formato: `{"formato": 1, "entradas": [{"id","texto","bolsa","fuente","categoria"}, ...]}`.
 */
object CargadorContenido {
    const val FORMATO = 1
    const val ASSET_PALABRAS = "ahorcado/palabras.json"
    const val ASSET_FRASES = "ahorcado/frases.json"
    const val ASSET_CULTURA = "ahorcado/cultura.json"

    private val json = Json

    /** Parsea un archivo. Lanza [ContenidoInvalido] si la estructura o las reglas fallan. */
    fun parsear(texto: String): List<Entrada> {
        val raiz = try {
            json.parseToJsonElement(texto).jsonObject
        } catch (e: Exception) {
            throw ContenidoInvalido(listOf("JSON ilegible: ${e.message}"))
        }
        val formato = (raiz["formato"] as? JsonPrimitive)?.content?.toIntOrNull()
        if (formato != FORMATO) throw ContenidoInvalido(listOf("formato $formato no soportado (se esperaba $FORMATO)"))
        val arr = raiz["entradas"] as? JsonArray
            ?: throw ContenidoInvalido(listOf("falta la lista «entradas»"))
        val problemas = ArrayList<String>()
        val entradas = ArrayList<Entrada>(arr.size)
        arr.forEachIndexed { i, el ->
            val o = el as? JsonObject
            if (o == null) { problemas += "entrada #$i: no es un objeto"; return@forEachIndexed }
            fun campo(k: String): String? = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
            val bolsa = campo("bolsa")?.let { n -> Bolsa.entries.firstOrNull { it.name == n } }
            val id = campo("id"); val tx = campo("texto"); val fu = campo("fuente"); val ca = campo("categoria")
            if (bolsa == null || id == null || tx == null || fu == null || ca == null) {
                problemas += "entrada #$i: faltan campos o la bolsa es desconocida"
            } else {
                entradas += Entrada(id, tx, bolsa, fu, ca)
            }
        }
        if (problemas.isNotEmpty()) throw ContenidoInvalido(problemas)
        return entradas
    }

    /**
     * Une palabras, frases y cultura general, valida todo junto (ids únicos entre archivos) y lo devuelve
     * ordenado por id. Con [culturaJson] = null no hay entradas de cultura y la carga falla por cantidad
     * mínima, así que en la app siempre se pasa.
     */
    fun cargar(palabrasJson: String, frasesJson: String, culturaJson: String? = null): Contenido {
        val todas = parsear(palabrasJson) + parsear(frasesJson) + (culturaJson?.let { parsear(it) } ?: emptyList())
        val problemas = ValidadorContenido.problemas(todas) +
            ValidadorContenido.problemasDeCantidad(todas) { it.meta.coerceAtMost(MINIMO_EN_APP) }
        if (problemas.isNotEmpty()) throw ContenidoInvalido(problemas)
        return Contenido(todas)
    }

    /** Mínimo exigido al cargar en la app: nunca se acepta una bolsa casi vacía. */
    const val MINIMO_EN_APP = 10
}

/** Contenido ya validado, agrupado por bolsa y ordenado por id (el orden que usan los dos teléfonos). */
class Contenido(entradas: List<Entrada>) {
    private val porBolsa: Map<Bolsa, List<Entrada>> =
        Bolsa.entries.associateWith { b -> entradas.filter { it.bolsa == b }.sortedBy { it.id } }
    private val porId: Map<String, Entrada> = entradas.associateBy { it.id }

    fun bolsa(b: Bolsa): List<Entrada> = porBolsa.getValue(b)
    fun entrada(id: String): Entrada? = porId[id]
    val todas: List<Entrada> get() = porBolsa.values.flatten()

    /** Versión de la bolsa: se envía en la invitación del duelo y del cooperativo. */
    fun version(b: Bolsa): String = versionContenido(bolsa(b))
}
