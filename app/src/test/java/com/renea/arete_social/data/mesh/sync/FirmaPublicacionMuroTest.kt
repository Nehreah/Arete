package com.renea.arete_social.data.mesh.sync

import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.domain.model.FotoPublicacionLan
import com.renea.arete_social.domain.model.PublicacionMuro
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirmaPublicacionMuroTest {
    @Test
    fun `un tercero puede verificar la publicacion persistida sin la clave privada del autor`() {
        val autor = IdentityManager().apply {
            loadFromPhrase(listOf(
                "abandon", "ability", "able", "about", "above", "absent",
                "absorb", "abstract", "absurd", "abuse", "access", "accident"
            ))
        }
        val publicacion = FirmaPublicacionMuro(autor).firmar(
            "comunidad-1",
            PublicacionMuro(id = "publicacion-1", autor = "Ana", texto = "Taller del sábado"),
            "data:image/jpeg;base64,AA=="
        )
        val replicaLocal = publicacion.copy(imagenUri = "/datos/miniatura.jpg", likes = 3, likedPorMi = true)
        val replica = Json.decodeFromString<PublicacionMuro>(Json.encodeToString(PublicacionMuro.serializer(), replicaLocal))
        val tercero = FirmaPublicacionMuro(IdentityManager())

        assertTrue(tercero.verificar("comunidad-1", replica))
        assertFalse(tercero.verificar("comunidad-2", replica))
        assertFalse(tercero.verificar("comunidad-1", replica.copy(texto = "Otro texto")))
        assertFalse(tercero.verificar("comunidad-1", replica.copy(miniaturaFirmada = null)))
        assertFalse(tercero.verificar("comunidad-1", replica.copy(firmaAutor = null)))
        val jsonLegado = Json { encodeDefaults = true }.encodeToString(PublicacionMuro.serializer(), replica)
        assertFalse(jsonLegado.contains("\"oficial\""))
        assertFalse(tercero.verificar("comunidad-1", replica.copy(oficial = true)))

        val oficial = FirmaPublicacionMuro(autor).firmar("comunidad-1", publicacion.copy(oficial = true), null)
        assertTrue(tercero.verificar("comunidad-1", oficial))
        assertFalse(tercero.verificar("comunidad-1", oficial.copy(oficial = false)))
        val editada = FirmaPublicacionMuro(autor).firmar(
            "comunidad-1", oficial.copy(
                texto = "Taller del domingo", revision = 1L, fotoLan = FotoPublicacionLan("a".repeat(64), 1_024)
            ), null
        )
        assertTrue(tercero.verificar("comunidad-1", editada))
        assertFalse(tercero.verificar("comunidad-1", editada.copy(revision = 0L)))
        assertFalse(tercero.verificar("comunidad-1", editada.copy(fotoLan = FotoPublicacionLan("b".repeat(64), 1_024))))
        assertFalse(tercero.verificar("comunidad-1", editada.copy(fotoLan = FotoPublicacionLan("a".repeat(64), 1_025))))
        val retirada = FirmaPublicacionMuro(autor).firmar(
            "comunidad-1", editada.copy(texto = "", revision = 2L, retirada = true, fotoLan = null), null
        )
        assertTrue(tercero.verificar("comunidad-1", retirada))
        assertFalse(tercero.verificar("comunidad-1", retirada.copy(retirada = false)))
    }
}
