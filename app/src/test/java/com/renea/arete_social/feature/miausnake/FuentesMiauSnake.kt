package com.renea.arete_social.feature.miausnake

import java.io.File

internal object FuentesMiauSnake {
    private val paquete = "com/renea/arete_social/feature/miausnake"
    private val app = listOf(File("."), File("app")).first { File(it, "src/main/java/$paquete").isDirectory }
        .canonicalFile
    val biblioteca = File(app.parentFile, "feature/miausnake/src/main/kotlin/$paquete")
    val raices = listOf(File(app, "src/main/java/$paquete"), biblioteca)
}
