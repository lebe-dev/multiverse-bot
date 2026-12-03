package ru.tinyops.android.multiverse.feature.settings.backup

import ru.tinyops.android.multiverse.core.domain.ImportResult

/** Subscription category shown in the import summary. */
enum class BackupImportCategory {
    YOUTUBE,
    INSTAGRAM_STORIES,
    INSTAGRAM_POSTS,
}

/** Counters of one imported category. */
data class BackupImportSummaryRow(
    val category: BackupImportCategory,
    val added: Int,
    val skipped: Int,
    val failed: Int,
) {
    val isEmpty: Boolean
        get() = added == 0 && skipped == 0 && failed == 0
}

/** Non-empty summary rows, in the order the importer processes the categories. */
fun summarizeImport(result: ImportResult): List<BackupImportSummaryRow> =
    listOf(
        BackupImportSummaryRow(
            BackupImportCategory.YOUTUBE,
            result.youtubeAdded,
            result.youtubeSkipped,
            result.youtubeFailed,
        ),
        BackupImportSummaryRow(
            BackupImportCategory.INSTAGRAM_STORIES,
            result.storiesAdded,
            result.storiesSkipped,
            result.storiesFailed,
        ),
        BackupImportSummaryRow(
            BackupImportCategory.INSTAGRAM_POSTS,
            result.postsAdded,
            result.postsSkipped,
            result.postsFailed,
        ),
    ).filterNot { it.isEmpty }
