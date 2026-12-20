package com.renea.arete_social.domain.repository

import com.renea.arete_social.domain.model.EstadoAudioChat
import kotlinx.coroutines.flow.StateFlow

interface AudioDelChat {
    val audioChatEstado: StateFlow<EstadoAudioChat>

    fun mostrarConversacion(chatId: String, interlocutorId: String?)
}
