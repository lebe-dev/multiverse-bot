package ru.tinyops.android.multiverse.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.tinyops.android.multiverse.core.database.entity.PlaybackPositionEntity

@RunWith(RobolectricTestRunner::class)
class MigrationsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "migration-test.db"

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun `migration 1 to 4 preserves rows and applies defaults`() =
        runTest {
            createVersion1Database().close()

            val migrated =
                Room.databaseBuilder(context, MultiverseDatabase::class.java, dbName)
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .allowMainThreadQueries()
                    .build()
            try {
                val media = migrated.mediaLibraryDao().get("media-1")
                assertNotNull(media)
                assertEquals("Video", media!!.title)
                assertFalse(media.seen)
                assertEquals("", media.description)

                val job = migrated.downloadJobDao().active().single()
                assertEquals("job-1", job.id)
                assertEquals("", job.title)

                migrated.playbackPositionDao().upsert(
                    PlaybackPositionEntity(mediaId = "media-1", positionMs = 42_000, updatedAt = 1),
                )
                assertEquals(42_000L, migrated.playbackPositionDao().position("media-1"))
            } finally {
                migrated.close()
            }
        }

    private fun createVersion1Database(): SupportSQLiteDatabase {
        context.deleteDatabase(dbName)
        val callback =
            object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `cookies` (
                            `platform` TEXT NOT NULL,
                            `encrypted_data` BLOB NOT NULL,
                            `updated_at` INTEGER NOT NULL,
                            PRIMARY KEY(`platform`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `youtube_subscriptions` (
                            `channel_id` TEXT NOT NULL,
                            `channel_name` TEXT NOT NULL,
                            `created_at` INTEGER NOT NULL,
                            PRIMARY KEY(`channel_id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `seen_videos` (
                            `channel_id` TEXT NOT NULL,
                            `video_id` TEXT NOT NULL,
                            `seen_at` INTEGER NOT NULL,
                            PRIMARY KEY(`channel_id`, `video_id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `instagram_story_subscriptions` (
                            `username` TEXT NOT NULL,
                            `created_at` INTEGER NOT NULL,
                            PRIMARY KEY(`username`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `seen_stories` (
                            `username` TEXT NOT NULL,
                            `story_id` TEXT NOT NULL,
                            `seen_at` INTEGER NOT NULL,
                            PRIMARY KEY(`username`, `story_id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `instagram_post_subscriptions` (
                            `username` TEXT NOT NULL,
                            `created_at` INTEGER NOT NULL,
                            PRIMARY KEY(`username`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `seen_posts` (
                            `username` TEXT NOT NULL,
                            `post_id` TEXT NOT NULL,
                            `seen_at` INTEGER NOT NULL,
                            PRIMARY KEY(`username`, `post_id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `downloaded_media` (
                            `id` TEXT NOT NULL,
                            `group_id` TEXT,
                            `source_url` TEXT NOT NULL,
                            `platform` TEXT NOT NULL,
                            `title` TEXT NOT NULL,
                            `media_type` TEXT NOT NULL,
                            `file_path` TEXT NOT NULL,
                            `thumb_path` TEXT,
                            `mime_type` TEXT,
                            `size_bytes` INTEGER NOT NULL,
                            `width` INTEGER NOT NULL,
                            `height` INTEGER NOT NULL,
                            `duration_ms` INTEGER NOT NULL,
                            `created_at` INTEGER NOT NULL,
                            `expires_at` INTEGER,
                            `pinned` INTEGER NOT NULL,
                            `exported_to_gallery` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `download_jobs` (
                            `id` TEXT NOT NULL,
                            `source_url` TEXT NOT NULL,
                            `platform` TEXT NOT NULL,
                            `mode` TEXT NOT NULL,
                            `quality` TEXT NOT NULL,
                            `status` TEXT NOT NULL,
                            `progress` INTEGER NOT NULL,
                            `error_kind` TEXT,
                            `error_message` TEXT,
                            `created_at` INTEGER NOT NULL,
                            `updated_at` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        INSERT INTO downloaded_media (
                            id, group_id, source_url, platform, title, media_type, file_path,
                            thumb_path, mime_type, size_bytes, width, height, duration_ms,
                            created_at, expires_at, pinned, exported_to_gallery
                        ) VALUES (
                            'media-1', NULL, 'https://example.com/v', 'youtube', 'Video', 'VIDEO',
                            '/tmp/v.mp4', NULL, 'video/mp4', 100, 1280, 720, 5000, 1000, NULL, 0, 0
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        INSERT INTO download_jobs (
                            id, source_url, platform, mode, quality, status, progress,
                            error_kind, error_message, created_at, updated_at
                        ) VALUES (
                            'job-1', 'https://example.com/v', 'youtube', 'VIDEO', '720p',
                            'RUNNING', 40, NULL, NULL, 1000, 1000
                        )
                        """.trimIndent(),
                    )
                }

                override fun onUpgrade(
                    db: SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) = Unit
            }
        val config =
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase
        // Ensure SQLiteDatabase version is committed before Room opens it.
        assertEquals(1, db.version)
        assertEquals(SQLiteDatabase.OPEN_READWRITE, SQLiteDatabase.OPEN_READWRITE)
        return db
    }
}
