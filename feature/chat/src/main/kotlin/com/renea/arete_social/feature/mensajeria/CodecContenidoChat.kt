package com.renea.arete_social.feature.mensajeria

import com.renea.arete_social.domain.mesh.PaqueteMesh
import java.text.BreakIterator
import java.util.TimeZone

/**
 * Representación estructurada del contenido visible de un mensaje de chat.
 */
sealed interface ContenidoChat {
    data class Texto(val texto: String) : ContenidoChat

    data class ReferenciaEvento(
        val eventoId: String,
        val titulo: String,
        val fechaMs: Long?,
        val descripcion: String,
        val zonaHoraria: String? = null,
        val esRemoto: Boolean = true,
        val esFormatoLegado: Boolean = false
    ) : ContenidoChat

    data class ReferenciaComunidad(
        val comunidadId: String,
        val nombre: String,
        val tipo: String,
        val descripcion: String,
        val esFormatoLegado: Boolean = false
    ) : ContenidoChat

    data class ReferenciaMultimedia(
        val attachmentId: String,
        val mime: String,
        val bytes: Long,
        val sha256Plain: String,
        val sha256Cipher: String? = null,
        val width: Int = 0,
        val height: Int = 0,
        val duracionMs: Long? = null,
        val cekBase64: String? = null,
        val esVideo: Boolean = false
    ) : ContenidoChat

    data class VozPtt(val payload: String) : ContenidoChat

    data class Desconocido(val raw: String, val tipo: String? = null) : ContenidoChat
}

/**
 * Codifica y decodifica tarjetas versionadas `[CARD_V2]` en JSON puro (sin depender de stubs Android
 * en tests JVM) manteniendo compatibilidad con tarjetas históricas (`[CARD_EVENTO:...]`, `[CARD_COMUNIDAD:...]`).
 */
object CodecContenidoChat {
    const val PREFIJO_CARD_V2 = "[CARD_V2]"
    const val VERSION_ACTUAL = 1
    const val TIPO_EVENTO = "event_ref"
    const val TIPO_COMUNIDAD = "community_ref"
    const val TIPO_MEDIA = "media_ref"

    private const val MAX_TITULO_CHARS = 120
    private const val MAX_DESC_CHARS = 320
    private const val MAX_TIPO_CHARS = 48

    fun codificarEvento(
        eventoId: String,
        titulo: String,
        fechaMs: Long?,
        descripcion: String,
        zonaHoraria: String? = TimeZone.getDefault().id
    ): String {
        val campos = linkedMapOf<String, Any>(
            "v" to VERSION_ACTUAL,
            "type" to TIPO_EVENTO,
            "entityId" to eventoId.trim(),
            "title" to truncarGrafemas(titulo.trim(), MAX_TITULO_CHARS)
        )
        if (fechaMs != null && fechaMs > 0L) campos["startsAtMs"] = fechaMs
        val descLimpia = truncarGrafemas(descripcion.trim(), MAX_DESC_CHARS)
        if (descLimpia.isNotEmpty()) campos["desc"] = descLimpia
        val tz = zonaHoraria?.trim().orEmpty()
        if (tz.isNotEmpty()) campos["tz"] = tz.take(64)

        val payload = PREFIJO_CARD_V2 + construirJsonPlano(campos)
        require(payload.length <= PaqueteMesh.MAX_CONTENIDO_MESH_CHARS) {
            "La referencia de evento excede el tamaño máximo permitido."
        }
        return payload
    }

    fun codificarComunidad(
        comunidadId: String,
        nombre: String,
        tipo: String,
        descripcion: String
    ): String {
        val campos = linkedMapOf<String, Any>(
            "v" to VERSION_ACTUAL,
            "type" to TIPO_COMUNIDAD,
            "entityId" to comunidadId.trim(),
            "name" to truncarGrafemas(nombre.trim(), MAX_TITULO_CHARS),
            "kind" to truncarGrafemas(tipo.trim().ifEmpty { "Pública" }, MAX_TIPO_CHARS)
        )
        val descLimpia = truncarGrafemas(descripcion.trim(), MAX_DESC_CHARS)
        if (descLimpia.isNotEmpty()) campos["desc"] = descLimpia

        val payload = PREFIJO_CARD_V2 + construirJsonPlano(campos)
        require(payload.length <= PaqueteMesh.MAX_CONTENIDO_MESH_CHARS) {
            "La referencia de comunidad excede el tamaño máximo permitido."
        }
        return payload
    }

    fun codificarMedia(
        attachmentId: String,
        mime: String,
        bytes: Long,
        sha256Plain: String,
        sha256Cipher: String? = null,
        width: Int = 0,
        height: Int = 0,
        duracionMs: Long? = null,
        cekBase64: String? = null,
        esVideo: Boolean = false
    ): String {
        val campos = linkedMapOf<String, Any>(
            "v" to VERSION_ACTUAL,
            "type" to TIPO_MEDIA,
            "attachmentId" to attachmentId.trim(),
            "mime" to mime.trim(),
            "bytes" to bytes,
            "sha256" to sha256Plain.trim()
        )
        if (!sha256Cipher.isNullOrBlank()) campos["sha256Cipher"] = sha256Cipher.trim()
        if (width > 0) campos["width"] = width
        if (height > 0) campos["height"] = height
        if (duracionMs != null && duracionMs > 0L) campos["durationMs"] = duracionMs
        if (!cekBase64.isNullOrBlank()) campos["cek"] = cekBase64.trim()
        if (esVideo) campos["video"] = true

        val payload = PREFIJO_CARD_V2 + construirJsonPlano(campos)
        require(payload.length <= PaqueteMesh.MAX_CONTENIDO_MESH_CHARS) {
            "La referencia multimedia excede el tamaño máximo permitido."
        }
        return payload
    }

    fun decodificar(raw: String): ContenidoChat {
        return when {
            raw.startsWith(PREFIJO_CARD_V2) -> decodificarV2(raw)
            raw.startsWith("[CARD_COMUNIDAD:") -> decodificarComunidadLegada(raw)
            raw.startsWith("[CARD_EVENTO:") -> decodificarEventoLegado(raw)
            raw.startsWith("[VOZ_PTT:") -> ContenidoChat.VozPtt(raw)
            else -> ContenidoChat.Texto(raw)
        }
    }

    private fun decodificarV2(raw: String): ContenidoChat {
        val mapa = parsearJsonPlano(raw.removePrefix(PREFIJO_CARD_V2))
            ?: return ContenidoChat.Desconocido(raw)
        val version = (mapa["v"] as? Number)?.toInt() ?: -1
        val tipo = (mapa["type"] as? String)?.takeIf { it.isNotBlank() }
        if (version != VERSION_ACTUAL || tipo == null) {
            return ContenidoChat.Desconocido(raw, tipo)
        }
        val entityId = ((mapa["entityId"] as? String) ?: (mapa["attachmentId"] as? String))?.trim().orEmpty()
        if (entityId.isEmpty()) return ContenidoChat.Desconocido(raw, tipo)

        return when (tipo) {
            TIPO_EVENTO -> ContenidoChat.ReferenciaEvento(
                eventoId = entityId,
                titulo = (mapa["title"] as? String)?.ifBlank { null } ?: "Evento",
                fechaMs = (mapa["startsAtMs"] as? Number)?.toLong()?.takeIf { it > 0L },
                descripcion = (mapa["desc"] as? String).orEmpty(),
                zonaHoraria = (mapa["tz"] as? String)?.takeIf { it.isNotBlank() },
                esRemoto = true,
                esFormatoLegado = false
            )

            TIPO_COMUNIDAD -> ContenidoChat.ReferenciaComunidad(
                comunidadId = entityId,
                nombre = (mapa["name"] as? String)?.ifBlank { null } ?: "Comunidad",
                tipo = (mapa["kind"] as? String)?.ifBlank { null } ?: "Pública",
                descripcion = (mapa["desc"] as? String).orEmpty(),
                esFormatoLegado = false
            )

            TIPO_MEDIA -> {
                val mime = (mapa["mime"] as? String)?.trim().orEmpty()
                val bytes = (mapa["bytes"] as? Number)?.toLong() ?: 0L
                val sha = (mapa["sha256"] as? String)?.trim().orEmpty()
                if (mime.isEmpty() || bytes <= 0L || sha.isEmpty()) {
                    ContenidoChat.Desconocido(raw, tipo)
                } else {
                    ContenidoChat.ReferenciaMultimedia(
                        attachmentId = entityId,
                        mime = mime,
                        bytes = bytes,
                        sha256Plain = sha,
                        sha256Cipher = (mapa["sha256Cipher"] as? String)?.trim()?.takeIf { it.isNotBlank() },
                        width = (mapa["width"] as? Number)?.toInt() ?: 0,
                        height = (mapa["height"] as? Number)?.toInt() ?: 0,
                        duracionMs = (mapa["durationMs"] as? Number)?.toLong()?.takeIf { it > 0L },
                        cekBase64 = (mapa["cek"] as? String)?.trim()?.takeIf { it.isNotBlank() },
                        esVideo = (mapa["video"] as? Boolean) == true || mime.startsWith("video/")
                    )
                }
            }

            else -> ContenidoChat.Desconocido(raw, tipo)
        }
    }

    private fun decodificarComunidadLegada(raw: String): ContenidoChat {
        val cuerpo = raw.removePrefix("[CARD_COMUNIDAD:").removeSuffix("]")
        val partes = cuerpo.split(":")
        val id = partes.getOrNull(0)?.trim().orEmpty()
        if (id.isEmpty()) return ContenidoChat.Desconocido(raw, "legacy_community")
        val nombre = partes.getOrNull(1)?.ifBlank { null } ?: "Comunidad"
        val tipo = partes.getOrNull(2)?.ifBlank { null } ?: "Pública"
        val desc = if (partes.size > 3) partes.drop(3).joinToString(":") else ""
        return ContenidoChat.ReferenciaComunidad(
            comunidadId = id,
            nombre = nombre,
            tipo = tipo,
            descripcion = desc,
            esFormatoLegado = true
        )
    }

    private fun decodificarEventoLegado(raw: String): ContenidoChat {
        val cuerpo = raw.removePrefix("[CARD_EVENTO:").removeSuffix("]")
        val partes = cuerpo.split(":")
        val id = partes.getOrNull(0)?.trim().orEmpty()
        if (id.isEmpty()) return ContenidoChat.Desconocido(raw, "legacy_event")
        val nombre = partes.getOrNull(1)?.ifBlank { null } ?: "Evento"
        val fechaMs = partes.getOrNull(2)?.toLongOrNull()?.takeIf { it > 0L }
        val desc = if (partes.size > 3) partes.drop(3).joinToString(":") else ""
        return ContenidoChat.ReferenciaEvento(
            eventoId = id,
            titulo = nombre,
            fechaMs = fechaMs,
            descripcion = desc,
            esRemoto = false,
            esFormatoLegado = true
        )
    }

    /**
     * Trunca texto respetando límites de grafemas Unicode (pares sustitutos UTF-16 y secuencias ZWJ).
     */
    fun truncarGrafemas(texto: String, maxChars: Int): String {
        if (maxChars <= 0) return ""
        if (texto.length <= maxChars) return texto
        val it = BreakIterator.getCharacterInstance()
        it.setText(texto)
        var ultimoCorte = 0
        var limite = it.next()
        while (limite != BreakIterator.DONE && limite <= maxChars) {
            ultimoCorte = limite
            limite = it.next()
        }
        return texto.substring(0, ultimoCorte)
    }

    private fun construirJsonPlano(campos: Map<String, Any>): String = buildString {
        append('{')
        var primero = true
        for ((k, v) in campos) {
            if (!primero) append(',')
            primero = false
            appendEscapado(k)
            append(':')
            when (v) {
                is Number, is Boolean -> append(v.toString())
                else -> appendEscapado(v.toString())
            }
        }
        append('}')
    }

    private fun StringBuilder.appendEscapado(s: String) {
        append('"')
        for (ch in s) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> if (ch.code < 0x20) {
                    append("\\u%04x".format(ch.code))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }

    private fun parsearJsonPlano(json: String): Map<String, Any?>? {
        val s = json.trim()
        if (!s.startsWith('{') || !s.endsWith('}')) return null
        val resultado = linkedMapOf<String, Any?>()
        var i = 1
        val n = s.length - 1

        fun saltarEspacios() {
            while (i < n && s[i].isWhitespace()) i++
        }

        fun leerCadena(): String? {
            if (i >= n || s[i] != '"') return null
            i++
            val sb = StringBuilder()
            while (i < n) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= n) return null
                        when (val esc = s[i++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (i + 4 > n) return null
                                val code = s.substring(i, i + 4).toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                i += 4
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return null
        }

        saltarEspacios()
        if (i == n) return resultado
        while (i < n) {
            saltarEspacios()
            val clave = leerCadena() ?: return null
            saltarEspacios()
            if (i >= n || s[i] != ':') return null
            i++
            saltarEspacios()
            if (i >= n) return null
            val valor: Any? = when (s[i]) {
                '"' -> leerCadena() ?: return null
                '{' -> {
                    // Saltar objeto anidado si aparece en versiones futuras
                    var prof = 0
                    while (i < n) {
                        val c = s[i++]
                        if (c == '"') {
                            i--
                            leerCadena() ?: return null
                        } else if (c == '{') prof++
                        else if (c == '}' && --prof == 0) break
                    }
                    null
                }
                else -> {
                    val ini = i
                    while (i < n && s[i] != ',' && !s[i].isWhitespace()) i++
                    val token = s.substring(ini, i)
                    when (token) {
                        "true" -> true
                        "false" -> false
                        "null" -> null
                        else -> token.toLongOrNull() ?: token.toDoubleOrNull() ?: return null
                    }
                }
            }
            resultado[clave] = valor
            saltarEspacios()
            if (i == n) break
            if (s[i] != ',') return null
            i++
        }
        return resultado
    }
}
