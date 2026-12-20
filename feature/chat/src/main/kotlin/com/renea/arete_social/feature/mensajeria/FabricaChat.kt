package com.renea.arete_social.feature.mensajeria

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.renea.arete_social.domain.crypto.CifradorE2ee
import com.renea.arete_social.domain.mesh.MessageRouter
import com.renea.arete_social.domain.repository.RepositorioMensajes
import com.renea.arete_social.domain.repository.RepositorioModeracion
import com.renea.arete_social.domain.repository.RepositorioUsuarios
import com.renea.arete_social.domain.repository.ResolverIdentidad
import com.renea.arete_social.domain.repository.ResolverPerfiles

class FabricaChat(
    private val mensajes: RepositorioMensajes,
    private val usuarios: RepositorioUsuarios,
    private val cifrador: CifradorE2ee,
    private val router: MessageRouter,
    private val perfiles: ResolverPerfiles,
    private val identidad: ResolverIdentidad,
    private val moderacion: RepositorioModeracion
) {
    fun para(
        chatId: String,
        usuarioId: String,
        usarAliasIdentidad: Boolean = false,
        habilitarModeracion: Boolean = false
    ): ViewModelProvider.Factory = viewModelFactory {
        initializer {
            ChatViewModel(
                repositorioMensajes = mensajes,
                repositorioUsuarios = usuarios,
                cifradorE2ee = cifrador,
                chatId = chatId,
                usuarioId = usuarioId,
                messageRouter = router,
                repositorioModeracion = moderacion.takeIf { habilitarModeracion },
                resolverPerfiles = perfiles,
                resolverIdentidad = identidad.takeIf { usarAliasIdentidad }
            )
        }
    }
}
