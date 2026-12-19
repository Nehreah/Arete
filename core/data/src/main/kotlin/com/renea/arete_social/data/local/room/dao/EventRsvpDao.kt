package com.renea.arete_social.data.local.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.renea.arete_social.data.local.room.entity.EventEntity
import com.renea.arete_social.data.local.room.entity.EventRsvpEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EventRsvpDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun guardar(solicitud: EventRsvpEntity)

    @Query("SELECT * FROM local_event_rsvp WHERE cuenta_local = :cuenta AND evento_id = :eventoId")
    suspend fun obtener(cuenta: String, eventoId: String): EventRsvpEntity?

    @Query("SELECT * FROM local_event_rsvp WHERE cuenta_local = :cuenta AND evento_id = :eventoId")
    fun observar(cuenta: String, eventoId: String): Flow<EventRsvpEntity?>

    @Query("""
        SELECT r.* FROM local_event_rsvp r JOIN local_event e ON e.id = r.evento_id
        WHERE r.cuenta_local = :cuenta AND r.aceptada IS NULL AND e.is_cancelled = 0
        ORDER BY r.revision
    """)
    suspend fun pendientes(cuenta: String): List<EventRsvpEntity>

    @Query("""
        SELECT e.* FROM local_event e JOIN local_event_rsvp r ON r.evento_id = e.id
        WHERE r.cuenta_local = :cuenta AND r.asistir = 1 AND e.is_cancelled = 0
          AND (r.aceptada IS NULL OR (r.aceptada = 1 AND r.version_confirmada > e.version))
    """)
    suspend fun eventosConAlta(cuenta: String): List<EventEntity>

    @Query("""
        SELECT e.* FROM local_event e JOIN local_event_rsvp r ON r.evento_id = e.id
        WHERE r.cuenta_local = :cuenta AND e.is_cancelled = 0
          AND r.aceptada = 1 AND r.version_confirmada > e.version
    """)
    suspend fun eventosPorActualizar(cuenta: String): List<EventEntity>

    @Query("SELECT DISTINCT cuenta_local FROM local_event_rsvp")
    suspend fun cuentasLocales(): List<String>

    @Query("DELETE FROM local_event_rsvp WHERE cuenta_local = :cuenta")
    suspend fun eliminarDeCuenta(cuenta: String)

    @Query("""
        UPDATE local_event_rsvp SET aceptada = :aceptada, version_confirmada = :versionEvento
        WHERE cuenta_local = :cuenta AND evento_id = :eventoId AND solicitud_id = :solicitudId
          AND aceptada IS NULL
    """)
    suspend fun confirmar(
        cuenta: String,
        eventoId: String,
        solicitudId: String,
        aceptada: Boolean,
        versionEvento: Long?
    ): Int
}
