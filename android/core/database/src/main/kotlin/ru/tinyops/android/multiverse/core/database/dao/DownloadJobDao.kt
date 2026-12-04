package ru.tinyops.android.multiverse.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import ru.tinyops.android.multiverse.core.database.entity.DownloadJobEntity

@Dao
interface DownloadJobDao {
    @Query("SELECT * FROM download_jobs WHERE status IN ('QUEUED', 'RUNNING') ORDER BY created_at")
    fun observeActive(): Flow<List<DownloadJobEntity>>

    @Query("SELECT * FROM download_jobs ORDER BY created_at DESC, id")
    fun observeAll(): Flow<List<DownloadJobEntity>>

    @Query("SELECT * FROM download_jobs WHERE status IN ('QUEUED', 'RUNNING') ORDER BY created_at")
    suspend fun active(): List<DownloadJobEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(job: DownloadJobEntity)

    @Query("UPDATE download_jobs SET progress = :progress, status = :status, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateProgress(
        id: String,
        progress: Int,
        status: String,
        updatedAt: Long,
    ): Int

    @Query("DELETE FROM download_jobs WHERE id = :id")
    suspend fun delete(id: String): Int

    @Query("DELETE FROM download_jobs WHERE status = 'COMPLETED'")
    suspend fun deleteCompleted(): Int
}
