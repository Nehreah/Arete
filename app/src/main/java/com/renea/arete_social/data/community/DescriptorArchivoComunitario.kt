package com.renea.arete_social.data.community

import com.renea.arete_social.data.identity.IdentityManager
import com.renea.arete_social.domain.util.hexToByteArray
import com.renea.arete_social.domain.util.toHex
import com.renea.arete_social.feature.comunidades.ArchivoComunidad
import com.renea.arete_social.feature.comunidades.FirmaArchivoComunidad
import kotlinx.serialization.json.Json
import java.security.MessageDigest

internal class DescriptorArchivoComunitario(private val identidad: IdentityManager) {
    fun firmar(archivo: ArchivoComunidad, bytes: ByteArray): ArchivoComunidad {
        if (!identidad.isLoaded) identidad.generateAndLoad()
        require(archivo.tamanoBytes == bytes.size.toLong())
        val descriptor = FirmaArchivoComunidad(
            autorIk = identidad.ikPublicBytes.toHex(),
            sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).toHex(),
            revision = 1
        )
        val preparado = archivo.copy(descriptor = descriptor)
        require(esValido(preparado)) { "Los datos del archivo no son válidos." }
        return preparado.copy(descriptor = descriptor.copy(firma = identidad.signWithIk(datos(preparado)).toHex()))
    }

    fun verificar(archivo: ArchivoComunidad): Boolean {
        val descriptor = archivo.descriptor ?: return false
        if (!esValido(archivo) || !FIRMA.matches(descriptor.firma)) return false
        return runCatching {
            identidad.verifyWithPublicKey(descriptor.autorIk.hexToByteArray(), datos(archivo), descriptor.firma.hexToByteArray())
        }.getOrDefault(false)
    }

    private fun datos(archivo: ArchivoComunidad): ByteArray {
        val canonico = archivo.copy(url = "", descriptor = archivo.descriptor?.copy(firma = ""))
        return ("ARETE-ARCHIVO-COMUNIDAD-V1|" + json.encodeToString(ArchivoComunidad.serializer(), canonico))
            .toByteArray(Charsets.UTF_8)
    }

    private fun esValido(archivo: ArchivoComunidad): Boolean {
        val descriptor = archivo.descriptor ?: return false
        return ID.matches(archivo.id) && ID.matches(archivo.comunidadId) &&
            archivo.tamanoBytes in 1L..ArchivoComunidad.MAX_BYTES.toLong() &&
            archivo.nombre.isNotBlank() && archivo.nombre.length <= 240 && archivo.nombre.none(Char::isISOControl) &&
            archivo.autorNombre.length <= 120 && archivo.autorNombre.none(Char::isISOControl) &&
            archivo.tipoMime.length <= 120 && archivo.tipoMime.none(Char::isISOControl) &&
            IK.matches(descriptor.autorIk) && HASH.matches(descriptor.sha256) && descriptor.revision >= 1
    }

    companion object {
        private val ID = Regex("[A-Za-z0-9_-]{1,64}")
        private val IK = Regex("04[0-9a-f]{128}")
        private val HASH = Regex("[0-9a-f]{64}")
        private val FIRMA = Regex("(?:[0-9a-f]{2}){8,72}")
        private val json = Json { encodeDefaults = true }
    }
}
