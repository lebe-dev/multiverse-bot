package ru.tinyops.android.multiverse.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Encrypted Netscape cookies of one platform. */
@Entity(tableName = "cookies")
data class CookieEntity(
    @PrimaryKey
    @ColumnInfo(name = "platform")
    val platform: String,
    @ColumnInfo(name = "encrypted_data")
    val encryptedData: ByteArray,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CookieEntity) return false
        return platform == other.platform &&
            encryptedData.contentEquals(other.encryptedData) &&
            updatedAt == other.updatedAt
    }

    override fun hashCode(): Int {
        var result = platform.hashCode()
        result = 31 * result + encryptedData.contentHashCode()
        result = 31 * result + updatedAt.hashCode()
        return result
    }
}
