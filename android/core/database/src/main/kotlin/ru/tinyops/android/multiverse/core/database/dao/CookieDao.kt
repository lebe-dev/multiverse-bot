package ru.tinyops.android.multiverse.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import ru.tinyops.android.multiverse.core.database.entity.CookieEntity

@Dao
interface CookieDao {
    @Query("SELECT * FROM cookies WHERE platform = :platform")
    suspend fun get(platform: String): CookieEntity?

    @Query("SELECT platform FROM cookies ORDER BY platform")
    suspend fun platforms(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(cookie: CookieEntity)

    @Query("DELETE FROM cookies WHERE platform = :platform")
    suspend fun delete(platform: String): Int
}
