package ru.tinyops.android.multiverse.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Adds the seen flag used by the unread indicator on library cards. */
internal val MIGRATION_1_2 =
    object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloaded_media ADD COLUMN seen INTEGER NOT NULL DEFAULT 0")
        }
    }

/** Adds the post text to library items and the title to download jobs. */
internal val MIGRATION_2_3 =
    object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE downloaded_media ADD COLUMN description TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE download_jobs ADD COLUMN title TEXT NOT NULL DEFAULT ''")
        }
    }

/** Adds saved playback positions of library items. */
internal val MIGRATION_3_4 =
    object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `playback_positions` (
                    `media_id` TEXT NOT NULL,
                    `position_ms` INTEGER NOT NULL,
                    `updated_at` INTEGER NOT NULL,
                    PRIMARY KEY(`media_id`),
                    FOREIGN KEY(`media_id`) REFERENCES `downloaded_media`(`id`)
                        ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
        }
    }
