package com.renea.arete_social.domain.crypto

interface FirmaIdentidadLocal {
    fun firmar(datos: String): String?
    fun verificarFirma(datos: String, firmaBase64: String, clavePublicaBase64: String): Boolean
}

interface IdentidadMeshActiva : FirmaIdentidadLocal {
    fun cambiarUsuario(usuarioId: String?)
    fun obtenerClavePublicaBase64(): String?
}

interface PinesDeRemitente {
    fun obtener(usuarioId: String): String?
    fun fijarRemitente(usuarioId: String, clavePublica: String, verificado: Boolean)
}
