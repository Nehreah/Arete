package com.renea.arete_social.data.community

import android.graphics.Bitmap
import com.renea.arete_social.data.local.media.AlmacenMediaPerfil
import com.renea.arete_social.domain.model.PublicacionMuro
import com.renea.arete_social.data.local.mural.GestorMuroComunidades
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RetencionFotoMuralTest {
    @get:Rule val carpeta = TemporaryFolder()

    @Test
    fun alRetirarEntradasEliminaSoloFotosPropiasDelAlmacenMural() {
        val contexto = RuntimeEnvironment.getApplication()
        AlmacenMediaPerfil.inicializarConDirectorio(carpeta.root)
        GestorMuroComunidades.inicializar(contexto)
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val bytes = try {
            ByteArrayOutputStream().use { salida ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 80, salida))
                salida.toByteArray()
            }
        } finally { bitmap.recycle() }
        val gestionada = File(AlmacenMediaPerfil.guardarFotoMural(bytes))
        val historica = File(gestionada.parentFile, "portada_legada.jpg").apply { writeBytes(bytes) }
        val vigente = File(AlmacenMediaPerfil.guardarFotoMural(bytes))
        val seConserva = PublicacionMuro(id = "vigente", imagenUri = vigente.absolutePath)
        GestorMuroComunidades.guardarLista("com-retencion", listOf(
            PublicacionMuro(id = "propia", imagenUri = gestionada.absolutePath),
            PublicacionMuro(id = "legada", imagenUri = historica.absolutePath),
            seConserva
        ))
        GestorMuroComunidades.guardarLista("com-retencion", listOf(seConserva))
        assertFalse(gestionada.exists())
        assertTrue(historica.exists())
        assertTrue(vigente.exists())
    }
}
