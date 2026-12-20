package com.renea.arete_social.domain.repository

import com.renea.arete_social.domain.model.PerfilIntereses
import kotlinx.coroutines.flow.StateFlow

interface InteresesDePerfil {
    val intereses: StateFlow<PerfilIntereses>
    fun alternarCategoria(categoriaId: String)
    fun alternarSubcategoria(subcategoriaId: String)
    fun agregarGustoPersonalizado(gusto: String)
    fun eliminarGustoPersonalizado(gusto: String)
}
