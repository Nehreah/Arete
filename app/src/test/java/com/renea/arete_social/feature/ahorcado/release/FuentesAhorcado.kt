package com.renea.arete_social.feature.ahorcado.release

import java.io.File

internal class FuentesAhorcado(moduloApp: File) {
    private val paquete = "com/renea/arete_social/feature/ahorcado"
    private val app = File(moduloApp, "src/main/java/$paquete")
    private val biblioteca = File(moduloApp.canonicalFile.parentFile, "feature/ahorcado/src/main/kotlin/$paquete")

    fun listar(sub: String = "."): List<File> =
        listOf(app, biblioteca).flatMap { raiz ->
            File(raiz, sub).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        }

    fun archivo(ruta: String): File = listOf(File(app, ruta), File(biblioteca, ruta)).single(File::isFile)
}
