package com.renea.arete_social.feature.ahorcado.content

/** Ayudas compartidas por las pruebas de contenido. */
object ContenidoTestSupport {
    fun leerAsset(ruta: String): String =
        checkNotNull(ContenidoTestSupport::class.java.classLoader?.getResource(ruta)) { "falta el asset $ruta" }
            .readText(Charsets.UTF_8)

    fun contenidoReal(): Contenido =
        CargadorContenido.cargar(
            leerAsset(CargadorContenido.ASSET_PALABRAS),
            leerAsset(CargadorContenido.ASSET_FRASES),
            leerAsset(CargadorContenido.ASSET_CULTURA)
        )

    fun entrada(
        id: String = "p1_001",
        texto: String = "gato",
        bolsa: Bolsa = Bolsa.P1,
        fuente: String = "Léxico común",
        categoria: String = "Animal"
    ) = Entrada(id, texto, bolsa, fuente, categoria)

    /** Bolsa sintética de [n] entradas p1_001..p1_00n con textos distintos (solo letras). */
    fun bolsaSintetica(n: Int): List<Entrada> = List(n) { i ->
        val t = "ab" + ('a' + i / 26) + ('a' + i % 26)
        entrada(id = "p1_%03d".format(i + 1), texto = t)
    }

    fun json(vararg entradas: String, formato: Int = 1): String =
        """{"formato": $formato, "entradas": [${entradas.joinToString(",")}]}"""

    fun jsonEntrada(id: String, texto: String, bolsa: String, fuente: String = "f", categoria: String = "c"): String =
        """{"id":"$id","texto":"$texto","bolsa":"$bolsa","fuente":"$fuente","categoria":"$categoria"}"""
}
