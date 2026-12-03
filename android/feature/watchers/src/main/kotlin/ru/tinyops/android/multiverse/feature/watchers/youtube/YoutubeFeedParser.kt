package ru.tinyops.android.multiverse.feature.watchers.youtube

import org.w3c.dom.Element
import org.xml.sax.InputSource
import ru.tinyops.android.multiverse.core.domain.FeedVideo
import java.io.StringReader
import java.time.Instant
import java.time.OffsetDateTime
import javax.xml.parsers.DocumentBuilderFactory

/** Parses the YouTube Atom feed into videos. */
object YoutubeFeedParser {
    private const val NS_ATOM = "http://www.w3.org/2005/Atom"
    private const val NS_YT = "http://www.youtube.com/xml/schemas/2015"

    fun parse(xml: String): List<FeedVideo> {
        val factory =
            DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }
        val document = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        val entries = document.getElementsByTagNameNS(NS_ATOM, "entry")

        return (0 until entries.length).mapNotNull { index ->
            val entry = entries.item(index) as? Element ?: return@mapNotNull null
            val videoId = entry.text(NS_YT, "videoId") ?: return@mapNotNull null
            val channelId = entry.text(NS_YT, "channelId").orEmpty()

            FeedVideo(
                videoId = videoId,
                channelId = channelId,
                channelName = entry.childText(NS_ATOM, "author", NS_ATOM, "name").orEmpty(),
                title = entry.text(NS_ATOM, "title").orEmpty(),
                url = alternateLink(entry) ?: "https://www.youtube.com/watch?v=$videoId",
                publishedAt = parseTimestamp(entry.text(NS_ATOM, "published")),
            )
        }
    }

    private fun alternateLink(entry: Element): String? {
        val links = entry.getElementsByTagNameNS(NS_ATOM, "link")
        for (index in 0 until links.length) {
            val link = links.item(index) as? Element ?: continue
            if (link.getAttribute("rel") == "alternate") {
                val href = link.getAttribute("href")
                if (href.isNotBlank()) return href
            }
        }
        return null
    }

    private fun Element.text(
        namespace: String,
        tag: String,
    ): String? =
        (getElementsByTagNameNS(namespace, tag).item(0)?.textContent)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

    private fun Element.childText(
        namespace: String,
        parentTag: String,
        childNamespace: String,
        childTag: String,
    ): String? {
        val parent = getElementsByTagNameNS(namespace, parentTag).item(0) as? Element ?: return null
        return (parent.getElementsByTagNameNS(childNamespace, childTag).item(0)?.textContent)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    private fun parseTimestamp(value: String?): Instant {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return Instant.EPOCH
        return runCatching { OffsetDateTime.parse(text).toInstant() }
            .recoverCatching { Instant.parse(text) }
            .getOrDefault(Instant.EPOCH)
    }
}
