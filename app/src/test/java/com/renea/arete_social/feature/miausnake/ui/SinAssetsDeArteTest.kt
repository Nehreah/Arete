package com.renea.arete_social.feature.miausnake.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Gate actualizado: permite exclusivamente el arte pixel aprobado de Miau Snake.
 * Se vigilan los recursos y assets propios del juego (nombre con «miau» o «snake») y que el paquete
 * del feature solo contenga código. Los recursos del resto de Aréte (íconos, etc.) no se tocan.
 */
class SinAssetsDeArteTest {
    // Fase pixel art: únicamente los PNG aprobados en v216.
    private val arteAprobado = setOf(
            "miau_pixel_body_ew.png",
            "miau_pixel_body_ne.png",
            "miau_pixel_body_ns.png",
            "miau_pixel_body_nw.png",
            "miau_pixel_body_se.png",
            "miau_pixel_body_ws.png",
            "miau_pixel_bug_ant.png",
            "miau_pixel_bug_ant_glitch.png",
            "miau_pixel_bug_beetle.png",
            "miau_pixel_bug_beetle_glitch.png",
            "miau_pixel_bug_dragonfly.png",
            "miau_pixel_bug_dragonfly_glitch.png",
            "miau_pixel_bug_fly.png",
            "miau_pixel_bug_fly_glitch.png",
            "miau_pixel_bug_ladybug.png",
            "miau_pixel_bug_ladybug_glitch.png",
            "miau_pixel_bug_moth.png",
            "miau_pixel_bug_moth_glitch.png",
            "miau_pixel_floor.png",
            "miau_pixel_fx_0.png",
            "miau_pixel_fx_1.png",
            "miau_pixel_fx_2.png",
            "miau_pixel_fx_3.png",
            "miau_pixel_head_e.png",
            "miau_pixel_head_n.png",
            "miau_pixel_head_s.png",
            "miau_pixel_head_w.png",
            "miau_pixel_tail_e.png",
            "miau_pixel_tail_n.png",
            "miau_pixel_tail_s.png",
            "miau_pixel_tail_w.png"
    )
    private val extensiones = setOf(
        "png", "webp", "jpg", "jpeg", "gif", "svg", "xml.png", "9.png",
        "ogg", "mp3", "wav", "m4a", "flac", "mid", "midi", "aac",
        "ttf", "otf", "woff", "woff2"
    )

    private fun modulo(): File =
        listOf(File("."), File("app")).first { File(it, "src/main").isDirectory }

    @Test fun `solo hay arte aprobado de Miau Snake en res y assets`() {
        val src = File(modulo(), "src")
        val infractores = src.walkTopDown()
            .filter { it.isFile }
            .filter { f ->
                val path = f.path.replace('\\', '/')
                (path.contains("/res/") || path.contains("/assets/")) &&
                    f.name.lowercase().let { n -> n.contains("miau") || n.contains("snake") } &&
                    f.extension.lowercase() in extensiones &&
                    !(path.contains("/src/main/res/drawable-nodpi/") && f.name in arteAprobado)
            }
            .map { it.path }
            .toList()
        assertTrue("Assets de Miau Snake no aprobados: $infractores", infractores.isEmpty())
    }

    @Test fun `el paquete del feature solo contiene codigo Kotlin`() {
        val ruta = "src/main/java/com/renea/arete_social/feature/miausnake"
        val raiz = File(modulo(), ruta)
        assertTrue("no se encontró $ruta", raiz.isDirectory)
        val noCodigo = raiz.walkTopDown().filter { it.isFile && it.extension != "kt" }.map { it.path }.toList()
        assertTrue("Archivos que no son código en el feature: $noCodigo", noCodigo.isEmpty())
    }
}
