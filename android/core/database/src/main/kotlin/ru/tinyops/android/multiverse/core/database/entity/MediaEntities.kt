package ru.tinyops.android.multiverse.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** A media item kept in the temporary library. */
@Entity(tableName = "downloaded_media")
data class DownloadedMediaEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "group_id")
    val groupId: String?,
    @ColumnInfo(name = "source_url")
    val sourceUrl: String,
    val platform: String,
    val title: String,
    val description: String,
    @ColumnInfo(name = "media_type")
    val mediaType: String,
    @ColumnInfo(name = "file_path")
    val filePath: String,
    @ColumnInfo(name = "thumb_path")
    val thumbPath: String?,
    @ColumnInfo(name = "mime_type")
    val mimeType: String?,
    @ColumnInfo(name = "size_bytes")
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "expires_at")
    val expiresAt: Long?,
    val pinned: Boolean,
    @ColumnInfo(name = "exported_to_gallery")
    val exportedToGallery: Boolean,
    @ColumnInfo(name = "seen", defaultValue = "0")
    val seen: Boolean,
)

/** A queued or finished download. */
@Entity(tableName = "download_jobs")
data class DownloadJobEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "source_url")
    val sourceUrl: String,
    val platform: String,
    val mode: String,
    val quality: String,
    val status: String,
    val title: String,
    val progress: Int,
    @ColumnInfo(name = "error_kind")
    val errorKind: String?,
    @ColumnInfo(name = "error_message")
    val errorMessage: String?,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
