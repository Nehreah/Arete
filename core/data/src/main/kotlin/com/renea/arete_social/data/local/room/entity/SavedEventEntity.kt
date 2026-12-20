package com.renea.arete_social.data.local.room.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "saved_event",
    primaryKeys = ["usuario_id", "evento_id"],
    indices = [Index(value = ["usuario_id", "guardado_en"])]
)
data class SavedEventEntity(
    @ColumnInfo(name = "usuario_id") val usuarioId: String,
    @ColumnInfo(name = "evento_id") val eventoId: String,
    @ColumnInfo(name = "origen_chat_id") val origenChatId: String? = null,
    @ColumnInfo(name = "guardado_en") val guardadoEnMs: Long = System.currentTimeMillis()
)
