package com.renea.arete_social.data.local.room.entity

import androidx.room.ColumnInfo
import androidx.room.Entity

@Entity(tableName = "local_event_rsvp", primaryKeys = ["cuenta_local", "evento_id"])
data class EventRsvpEntity(
    @ColumnInfo(name = "cuenta_local") val cuentaLocal: String,
    @ColumnInfo(name = "evento_id") val eventoId: String,
    @ColumnInfo(name = "solicitud_id") val solicitudId: String,
    @ColumnInfo(name = "asistir") val asistir: Boolean,
    @ColumnInfo(name = "revision") val revision: Long,
    @ColumnInfo(name = "aceptada") val aceptada: Boolean? = null,
    @ColumnInfo(name = "version_confirmada") val versionConfirmada: Long? = null
)
