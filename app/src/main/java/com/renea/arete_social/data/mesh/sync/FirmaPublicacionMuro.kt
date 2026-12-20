package com.renea.arete_social.data.mesh.sync

import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.domain.util.hexToByteArray
import com.renea.arete_social.domain.util.toHex
import com.renea.arete_social.domain.model.PublicacionMuro
import kotlinx.serialization.json.Json

internal class FirmaPublicacionMuro(private val identidad: IdentityManager) {
    fun firmar(comunidadId: String, publicacion: PublicacionMuro, miniatura: String?): PublicacionMuro {
        val preparada = publicacion.copy(
            autorId = identidad.ikPublicBytes.toHex(),
            miniaturaFirmada = miniatura
        )
        return preparada.copy(firmaAutor = identidad.signWithIk(datos(comunidadId, preparada)).toHex())
    }

    fun verificar(comunidadId: String, publicacion: PublicacionMuro): Boolean {
        val firma = publicacion.firmaAutor ?: return false
        if (!IK.matches(publicacion.autorId) || !FIRMA.matches(firma)) return false
        return identidad.verifyWithPublicKey(
            publicacion.autorId.hexToByteArray(), datos(comunidadId, publicacion), firma.hexToByteArray()
        )
    }

    private fun datos(comunidadId: String, publicacion: PublicacionMuro): ByteArray {
        val canonica = publicacion.copy(
            imagenUri = null, likes = 0, likedPorMi = false, comentarios = 0, pendiente = false,
            firmaAutor = null, replicada = false, fotoLanLocal = false
        )
        return ("ARETE-MURO-V1|$comunidadId|" + json.encodeToString(PublicacionMuro.serializer(), canonica))
            .toByteArray(Charsets.UTF_8)
    }

    companion object {
        private val IK = Regex("04[0-9a-f]{128}")
        private val FIRMA = Regex("(?:[0-9a-f]{2}){8,72}")
        private val json = Json { encodeDefaults = true }
    }
}
