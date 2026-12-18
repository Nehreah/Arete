package com.renea.arete_social.feature.ahorcado.content

import com.renea.arete_social.feature.ahorcado.core.indiceDesdeSemilla
import java.util.zip.CRC32

/**
 * Versión de una bolsa: CRC32 de los pares «id|texto» ordenados por id, en hexadecimal.
 * Solo depende del contenido, no del orden en que se cargó. Se envía en la invitación;
 * si no coincide con la del otro teléfono, la partida no empieza.
 */
fun versionContenido(bolsa: List<Entrada>): String {
    val crc = CRC32()
    bolsa.sortedBy { it.id }.forEach { crc.update("${it.id}|${it.texto}\n".toByteArray(Charsets.UTF_8)) }
    return crc.value.toString(16)
}

/**
 * Elige la entrada desde la semilla. La lista se ordena por id antes de elegir: si dos
 * teléfonos tienen el mismo contenido, eligen siempre la misma entrada.
 */
fun elegir(seed: Long, bolsa: List<Entrada>): Entrada {
    require(bolsa.isNotEmpty()) { "la bolsa está vacía" }
    val ordenada = bolsa.sortedBy { it.id }
    return ordenada[indiceDesdeSemilla(seed, ordenada.size)]
}
