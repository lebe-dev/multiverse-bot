package ru.tinyops.android.multiverse.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/** Saved playback position of a library item. */
@Entity(
    tableName = "playback_positions",
    foreignKeys = [
        ForeignKey(
            entity = DownloadedMediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["media_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PlaybackPositionEntity(
    @PrimaryKey
    @ColumnInfo(name = "media_id")
    val mediaId: String,
    @ColumnInfo(name = "position_ms")
    val positionMs: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
