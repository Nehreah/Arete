package com.renea.arete_social.data.local.ajustes

import android.content.Context
import com.renea.arete_social.domain.repository.AjustesDelPerfil

class AjustesDelPerfilLocal(context: Context) : AjustesDelPerfil {
    private val app = context.applicationContext

    override var compartirPorCercania: Boolean
        get() = AjustesPases.compartirActivado(app)
        set(value) = AjustesPases.definirCompartir(app, value)

    override var minutosInactividad: Int
        get() = AjustesInactividadUbicacion.minutosInactividad(app)
        set(value) = AjustesInactividadUbicacion.definirMinutosInactividad(app, value)

    override var soloTextoEnDatosMoviles: Boolean
        get() = AjustesRed.soloTextoEnDatosMoviles(app)
        set(value) = AjustesRed.definirSoloTextoEnDatosMoviles(app, value)

    override var relayActivo: Boolean
        get() = AjustesRed.relayActivo(app)
        set(value) = AjustesRed.definirRelayActivo(app, value)
}
