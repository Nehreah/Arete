package com.renea.arete_social.data.local.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.renea.arete_social.data.local.room.entity.EventEntity
import com.renea.arete_social.data.local.room.entity.EventParticipantEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEvent(event: EventEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertParticipantes(participantes: List<EventParticipantEntity>)

    @Query("DELETE FROM local_event_participant WHERE evento_id = :id")
    suspend fun limpiarParticipantes(id: String)

    @Transaction
    suspend fun guardarEventoConParticipantes(evento: EventEntity, participantes: List<EventParticipantEntity>) {
        upsertEvent(evento)
        limpiarParticipantes(evento.id)
        upsertParticipantes(participantes)
    }

    @Transaction
    suspend fun guardarRevision(
        evento: EventEntity,
        revisionAnterior: Long,
        participantes: List<EventParticipantEntity>?
    ): Boolean {
        if (getEvent(evento.id)?.version != revisionAnterior) return false
        if (participantes == null) {
            upsertEvent(evento)
        } else {
            guardarEventoConParticipantes(evento, participantes)
        }
        return true
    }

    @Query("SELECT * FROM local_event WHERE id = :id")
    suspend fun getEvent(id: String): EventEntity?

    @Query("UPDATE local_event SET foto_url = :ruta WHERE id = :id AND version = :version AND foto_hash = :hash AND is_cancelled = 0")
    suspend fun guardarRutaPortadaVigente(id: String, version: Long, hash: String, ruta: String): Int

    @Query("SELECT * FROM local_event WHERE is_cancelled = 0 AND date_time_ms >= :afterTimeMs ORDER BY date_time_ms ASC")
    fun observeUpcomingEvents(afterTimeMs: Long): Flow<List<EventEntity>>

    @Query("SELECT * FROM local_event WHERE community_id_hex = :communityIdHex AND is_cancelled = 0 ORDER BY date_time_ms ASC")
    suspend fun getEventsForCommunity(communityIdHex: String): List<EventEntity>

    @Query("UPDATE local_event SET is_cancelled = 1, version = version + 1, updated_at_ms = :updatedAtMs WHERE id = :id")
    suspend fun cancelEvent(id: String, updatedAtMs: Long = System.currentTimeMillis())

    @Query("SELECT * FROM local_event WHERE is_cancelled = 0 ORDER BY date_time_ms ASC")
    suspend fun getAllEvents(): List<EventEntity>

    @Query("SELECT * FROM local_event WHERE is_cancelled = 0 AND organizer_ik_hex = :organizerIkHex ORDER BY date_time_ms ASC")
    suspend fun getEventsByOrganizer(organizerIkHex: String): List<EventEntity>

    @Query("DELETE FROM local_event WHERE id = :id")
    suspend fun deleteEvent(id: String)

    @Query("SELECT * FROM local_event WHERE (privacy = 'PUBLIC' OR privacy = 'PUBLICO') AND is_cancelled = 0 ORDER BY updated_at_ms DESC")
    suspend fun getPublicEvents(): List<EventEntity>

    @Query("SELECT * FROM local_event WHERE updated_at_ms > :sinceMs ORDER BY updated_at_ms ASC")
    suspend fun getEventsModifiedSince(sinceMs: Long): List<EventEntity>

    @Query("SELECT * FROM local_event WHERE id = :id")
    fun observeEvent(id: String): Flow<EventEntity?>

    @Query("SELECT * FROM local_event ORDER BY date_time_ms ASC")
    suspend fun getAllEventsIncludingCancelled(): List<EventEntity>

    @Query("SELECT * FROM local_event WHERE is_cancelled = 0 AND organizer_ik_hex IN (:organizerIds) ORDER BY date_time_ms ASC")
    suspend fun getEventsByOrganizerIds(organizerIds: List<String>): List<EventEntity>

    @Query("SELECT * FROM local_event WHERE is_cancelled = 0 AND (organizer_ik_hex IN (:organizerIds) OR id IN (SELECT evento_id FROM local_event_participant WHERE usuario_id IN (:userIds) AND rol IN ('ADMIN', 'ASISTENTE'))) ORDER BY date_time_ms ASC")
    suspend fun getEventsForOrganizerOrParticipants(organizerIds: List<String>, userIds: List<String>): List<EventEntity>
}
