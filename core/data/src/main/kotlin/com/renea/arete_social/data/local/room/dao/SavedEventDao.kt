package com.renea.arete_social.data.local.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.renea.arete_social.data.local.room.entity.SavedEventEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedEventDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun upsertSavedEvent(saved: SavedEventEntity)

    @Query("DELETE FROM saved_event WHERE usuario_id = :usuarioId AND evento_id = :eventoId")
    suspend fun deleteSavedEvent(usuarioId: String, eventoId: String)

    @Query("SELECT evento_id FROM saved_event WHERE usuario_id = :usuarioId ORDER BY guardado_en DESC")
    suspend fun getSavedEventIds(usuarioId: String): List<String>

    @Query("SELECT evento_id FROM saved_event WHERE usuario_id = :usuarioId ORDER BY guardado_en DESC")
    fun observeSavedEventIds(usuarioId: String): Flow<List<String>>
}
