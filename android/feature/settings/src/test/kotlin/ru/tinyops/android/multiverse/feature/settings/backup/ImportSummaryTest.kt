package ru.tinyops.android.multiverse.feature.settings.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.tinyops.android.multiverse.core.domain.ImportResult

class ImportSummaryTest {
    @Test
    fun `empty result has no rows`() {
        assertTrue(summarizeImport(ImportResult()).isEmpty())
    }

    @Test
    fun `rows carry the counters of each category`() {
        val result =
            ImportResult(
                youtubeAdded = 2,
                youtubeSkipped = 1,
                storiesFailed = 3,
                postsAdded = 1,
                settingsApplied = true,
            )

        val rows = summarizeImport(result)

        assertEquals(
            listOf(
                BackupImportSummaryRow(BackupImportCategory.YOUTUBE, added = 2, skipped = 1, failed = 0),
                BackupImportSummaryRow(BackupImportCategory.INSTAGRAM_STORIES, added = 0, skipped = 0, failed = 3),
                BackupImportSummaryRow(BackupImportCategory.INSTAGRAM_POSTS, added = 1, skipped = 0, failed = 0),
            ),
            rows,
        )
    }

    @Test
    fun `skipped and failed only counts still produce a row`() {
        val rows = summarizeImport(ImportResult(postsSkipped = 4, postsFailed = 1))

        assertEquals(1, rows.size)
        assertEquals(BackupImportCategory.INSTAGRAM_POSTS, rows.single().category)
    }
}
