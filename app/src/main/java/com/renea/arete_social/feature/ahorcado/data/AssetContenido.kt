package com.renea.arete_social.feature.ahorcado.data

import android.content.Context
import com.renea.arete_social.feature.ahorcado.content.CargadorContenido
import com.renea.arete_social.feature.ahorcado.content.Contenido

/**
 * Lee `ahorcado/palabras.json`, `frases.json` y `cultura.json` del APK y los valida con [CargadorContenido].
 * Si el contenido no cumple las reglas devuelve el error (nunca contenido a medias): la pantalla
 * lo informa y no empieza la partida.
 */
object AssetContenido {
    fun cargar(context: Context): Result<Contenido> = runCatching {
        val assets = context.applicationContext.assets
        fun leer(ruta: String): String =
            assets.open(ruta).bufferedReader(Charsets.UTF_8).use { it.readText() }
        CargadorContenido.cargar(
            leer(CargadorContenido.ASSET_PALABRAS),
            leer(CargadorContenido.ASSET_FRASES),
            leer(CargadorContenido.ASSET_CULTURA)
        )
    }
}
