package com.renea.arete_social.feature.ahorcado.content

/** Contenido que viola las reglas. Un error de contenido nunca debe llegar a la app. */
class ContenidoInvalido(val problemas: List<String>) :
    IllegalArgumentException("Contenido inválido (${problemas.size}): " + problemas.joinToString("; "))
