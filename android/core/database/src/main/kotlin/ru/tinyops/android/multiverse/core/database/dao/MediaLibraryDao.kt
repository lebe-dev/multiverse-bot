package ru.tinyops.android.multiverse.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import ru.tinyops.android.multiverse.core.database.entity.DownloadedMediaEntity

@Dao
interface MediaLibraryDao {
    @Query("SELECT * FROM downloaded_media ORDER BY created_at DESC, id")
    fun observeAll(): Flow<List<DownloadedMediaEntity>>

    @Query("SELECT * FROM downloaded_media ORDER BY created_at DESC, id")
    suspend fun all(): List<DownloadedMediaEntity>

    @Query("SELECT * FROM downloaded_media WHERE id = :id")
    suspend fun get(id: String): DownloadedMediaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(media: DownloadedMediaEntity)

    @Query("DELETE FROM downloaded_media WHERE id = :id")
    suspend fun delete(id: String): Int

    @Query("UPDATE downloaded_media SET pinned = :pinned WHERE id = :id")
    suspend fun setPinned(
        id: String,
        pinned: Boolean,
    ): Int

    @Query("UPDATE downloaded_media SET exported_to_gallery = 1 WHERE id = :id")
    suspend fun markExportedToGallery(id: String): Int

    @Query("UPDATE downloaded_media SET seen = 1 WHERE id = :id")
    suspend fun markSeen(id: String): Int

    @Query(
        "DELETE FROM downloaded_media WHERE pinned = 0 AND expires_at IS NOT NULL AND expires_at <= :now",
    )
    suspend fun deleteExpired(now: Long): Int

    @Query("SELECT COALESCE(SUM(size_bytes), 0) FROM downloaded_media")
    suspend fun usedBytes(): Long

    @Query("DELETE FROM downloaded_media")
    suspend fun deleteAll(): Int

    @Query("DELETE FROM downloaded_media WHERE pinned = 0")
    suspend fun deleteAllUnpinned(): Int
}
