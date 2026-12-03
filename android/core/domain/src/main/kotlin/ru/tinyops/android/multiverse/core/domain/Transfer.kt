package ru.tinyops.android.multiverse.core.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Portable export of subscriptions and settings. */
@Serializable
data class ExportData(
    val version: Int = CURRENT_EXPORT_VERSION,
    @SerialName("exported_at")
    val exportedAt: String,
    @SerialName("youtube_subscriptions")
    val youtubeSubscriptions: List<YoutubeSubExport> = emptyList(),
    @SerialName("instagram_story_subscriptions")
    val instagramStorySubscriptions: List<InstagramSubExport> = emptyList(),
    @SerialName("instagram_post_subscriptions")
    val instagramPostSubscriptions: List<InstagramSubExport> = emptyList(),
    val settings: SettingsExport? = null,
)

@Serializable
data class YoutubeSubExport(
    @SerialName("channel_id")
    val channelId: String,
    @SerialName("channel_name")
    val channelName: String,
)

@Serializable
data class InstagramSubExport(
    val username: String,
)

@Serializable
data class SettingsExport(
    val quality: String,
    val caption: Boolean,
)

/** Outcome counters of an import run. */
data class ImportResult(
    val youtubeAdded: Int = 0,
    val youtubeSkipped: Int = 0,
    val youtubeFailed: Int = 0,
    val storiesAdded: Int = 0,
    val storiesSkipped: Int = 0,
    val storiesFailed: Int = 0,
    val postsAdded: Int = 0,
    val postsSkipped: Int = 0,
    val postsFailed: Int = 0,
    val settingsApplied: Boolean = false,
)

/** Thrown when an export file uses an unsupported schema version. */
class UnsupportedExportVersionException(version: Int) :
    Exception("unsupported export version: $version")

const val CURRENT_EXPORT_VERSION: Int = 1

/** JSON codec for the portable export format. */
object ExportCodec {
    val json: Json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
            prettyPrint = true
        }

    fun encode(data: ExportData): String = json.encodeToString(ExportData.serializer(), data)

    fun decode(raw: String): ExportData = json.decodeFromString(ExportData.serializer(), raw)
}
