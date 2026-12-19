package com.renea.arete_social.domain.repository

interface SilencioDeComunidad {
    fun estaSilenciada(comunidadId: String): Boolean
    fun alternar(comunidadId: String): Boolean
}
