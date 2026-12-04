package ru.tinyops.android.multiverse.feature.watchers.instagram

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import ru.tinyops.android.multiverse.core.domain.PostItem
import ru.tinyops.android.multiverse.core.domain.StoryItem
import java.time.Instant

/** A single story item of the Instagram REST API response. */
internal data class ReelsItem(
    val id: String,
    val pk: String,
    val reshareUsername: String?,
    val reshareStoryId: String?,
)

/** Parsers of the payloads returned by yt-dlp and the Instagram REST API. */
internal object InstagramJson {
    fun parseStoryPlaylist(
        json: String,
        username: String,
    ): List<StoryItem> =
        entries(json).mapNotNull { entry ->
            val id = entry.string("id") ?: return@mapNotNull null
            StoryItem(
                storyId = id,
                username = username,
                timestamp = entry.timestamp(),
            )
        }

    fun parsePostPlaylist(
        json: String,
        username: String,
    ): List<PostItem> =
        entries(json).mapNotNull { entry ->
            val id = entry.string("id") ?: return@mapNotNull null
            PostItem(
                postId = id,
                username = username,
                title = entry.string("title").orEmpty(),
                url = entry.string("url")?.takeIf { it.isNotBlank() } ?: "https://www.instagram.com/p/$id/",
                timestamp = entry.timestamp(),
            )
        }

    fun parseUserId(json: String): String {
        val id = root(json).obj("data")?.obj("user")?.string("id")
        require(!id.isNullOrEmpty()) { "user id not found in profile response" }
        return id
    }

    fun parseReelsMedia(json: String): List<ReelsItem> {
        val media = root(json)["reels_media"] as? JsonArray ?: return emptyList()
        val items = (media.firstOrNull() as? JsonObject)?.get("items") as? JsonArray ?: return emptyList()
        return items.mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val id = item.string("id") ?: return@mapNotNull null
            val pk = (item["pk"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val reshare = item.obj("story_reshares")?.obj("reshared_story")
            ReelsItem(
                id = id,
                pk = pk,
                reshareUsername = reshare?.obj("user")?.string("username")?.takeIf { it.isNotBlank() },
                reshareStoryId = reshare?.string("id"),
            )
        }
    }

    fun matchStoryId(
        item: ReelsItem,
        storyId: String,
    ): Boolean {
        if (item.id == storyId) return true
        if (item.pk == storyId) return true
        if (item.pk.isNotEmpty() && storyId.startsWith("${item.pk}_")) return true
        if (item.id.startsWith("${storyId}_") || storyId.startsWith("${item.id}_")) return true
        return false
    }

    private fun entries(json: String): List<JsonObject> {
        val parsed = root(json)
        return (parsed["entries"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    }

    private fun root(json: String): JsonObject = Json.parseToJsonElement(json).jsonObject

    private fun JsonObject.string(name: String): String? =
        (this[name] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }

    private fun JsonObject.timestamp(): Instant {
        val seconds = (this["timestamp"] as? JsonPrimitive)?.doubleOrNull ?: return Instant.EPOCH
        if (seconds <= 0) return Instant.EPOCH
        return Instant.ofEpochSecond(seconds.toLong())
    }

    private fun JsonObject.obj(name: String): JsonObject? = this[name] as? JsonObject
}
