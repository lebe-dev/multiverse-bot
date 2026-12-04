package ru.tinyops.android.multiverse.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ru.tinyops.android.multiverse.core.database.entity.PlaybackPositionEntity

@Dao
interface PlaybackPositionDao {
    @Query("SELECT position_ms FROM playback_positions WHERE media_id = :mediaId")
    suspend fun position(mediaId: String): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(position: PlaybackPositionEntity)

    @Query("DELETE FROM playback_positions WHERE media_id = :mediaId")
    suspend fun delete(mediaId: String)
}
