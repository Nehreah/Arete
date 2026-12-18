package com.renea.arete_social.feature.miausnake.ui

import com.renea.arete_social.feature.miausnake.FuentesMiauSnake

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Gate actualizado: permite exclusivamente el arte pixel aprobado de Miau Snake.
 * Se vigilan los recursos y assets propios del juego (nombre con «miau» o «snake») y que el paquete
 * del feature solo contenga código. Los recursos del resto de Aréte (íconos, etc.) no se tocan.
 */
class SinAssetsDeArteTest {
    private val extensiones = setOf(
        "png", "webp", "jpg", "jpeg", "gif", "svg",
        "ogg", "mp3", "wav", "m4a", "flac", "mid", "midi", "aac",
        "ttf", "otf", "woff", "woff2"
    )

    private fun modulo(): File =
        listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }

    @Test fun `solo hay arte aprobado de Miau Snake en res y assets`() {
        val app = modulo().canonicalFile
        val src = File(app, "src")
        val arteAprobado = File(app.parentFile, "scripts/miausnake/arte_aprobado.txt").readLines().toSet()
        val infractores = src.walkTopDown()
            .filter { it.isFile }
            .filter { f ->
                val path = f.relativeTo(src).invariantSeparatorsPath
                (path.contains("/res/") || path.contains("/assets/")) &&
                    f.name.lowercase().let { n -> n.contains("miau") || n.contains("snake") } &&
                    f.extension.lowercase() in extensiones &&
                    path !in arteAprobado
            }
            .map { it.path }
            .toList()
        assertTrue("Assets de Miau Snake no aprobados: $infractores", infractores.isEmpty())
    }

    @Test fun `el paquete del feature solo contiene codigo Kotlin`() {
        val noCodigo = FuentesMiauSnake.raices.flatMap { raiz ->
            assertTrue("no se encontró $raiz", raiz.isDirectory)
            raiz.walkTopDown().filter { it.isFile && it.extension != "kt" }.map { it.path }.toList()
        }
        assertTrue("Archivos que no son código en el feature: $noCodigo", noCodigo.isEmpty())
    }
}
