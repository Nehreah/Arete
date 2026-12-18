package com.renea.arete_social.domain.repository

interface AlmacenFotosBitacora {
    fun guardarFotoBitacora(cuenta: String, fuente: String): String?
    fun limpiarFotosBitacora(cuenta: String, rutasVigentes: List<String>)
}
