package ru.tinyops.android.multiverse.feature.downloader.reddit

import org.w3c.dom.Element
import org.w3c.dom.NodeList
import java.io.ByteArrayInputStream
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory

internal const val DEFAULT_MAX_VIDEO_RES = 720

/** Selects video and audio tracks from a v.redd.it DASH manifest. */
internal object RedditDash {
    data class Streams(
        val videoUrl: String,
        val audioUrl: String?,
    )

    private data class Track(
        val url: String,
        val codecs: String,
        val width: Int,
        val height: Int,
        val bandwidth: Int,
    )

    @Suppress("NestedBlockDepth", "LoopWithTooManyJumpStatements")
    fun parse(
        data: ByteArray,
        manifestUrl: String,
        maxRes: Int = DEFAULT_MAX_VIDEO_RES,
    ): Streams {
        val cap = if (maxRes <= 0) DEFAULT_MAX_VIDEO_RES else maxRes
        val base = URI(manifestUrl)
        val document = documentBuilderFactory().newDocumentBuilder().parse(ByteArrayInputStream(data))
        val videos = mutableListOf<Track>()
        val audios = mutableListOf<Track>()

        for (period in document.getElementsByTagName("Period").elements()) {
            for (set in period.childElements("AdaptationSet")) {
                val setKind = classifyAdaptationSet(set.attribute("contentType"), set.attribute("mimeType"))
                for (representation in set.childElements("Representation")) {
                    val reference = representation.childText("BaseURL").ifEmpty { set.childText("BaseURL") }.trim()
                    if (reference.isEmpty()) {
                        continue
                    }
                    val resolved = resolve(base, reference) ?: continue
                    val kind =
                        setKind
                            .ifEmpty { classifyAdaptationSet("", representation.attribute("mimeType")) }
                            .ifEmpty { classifyByFilename(reference) }
                    val track =
                        Track(
                            url = resolved,
                            codecs = representation.attribute("codecs").lowercase(),
                            width = representation.attribute("width").toIntOrNull() ?: 0,
                            height = representation.attribute("height").toIntOrNull() ?: 0,
                            bandwidth = representation.attribute("bandwidth").toIntOrNull() ?: 0,
                        )
                    when (kind) {
                        "video" -> videos += track
                        "audio" -> audios += track
                    }
                }
            }
        }

        if (videos.isEmpty()) {
            error("DASH manifest contains no video tracks")
        }
        return Streams(
            videoUrl = pickBestVideo(videos, cap).url,
            audioUrl = pickBestAudio(audios)?.url,
        )
    }

    @Suppress("NestedBlockDepth", "LoopWithTooManyJumpStatements")
    private fun pickBestVideo(
        items: List<Track>,
        maxRes: Int,
    ): Track {
        var best = items.first()
        for (candidate in items.drop(1)) {
            val candidateShort = shortDimension(candidate.width, candidate.height)
            val bestShort = shortDimension(best.width, best.height)
            val candidateWithinCap = candidateShort == 0 || candidateShort <= maxRes
            val bestWithinCap = bestShort == 0 || bestShort <= maxRes
            val candidateAvc = candidate.codecs.isEmpty() || candidate.codecs.startsWith("avc1")
            val bestAvc = best.codecs.isEmpty() || best.codecs.startsWith("avc1")

            if (candidateWithinCap != bestWithinCap) {
                if (candidateWithinCap) {
                    best = candidate
                }
                continue
            }
            if (!candidateWithinCap) {
                if (candidateShort != bestShort) {
                    if (candidateShort < bestShort) {
                        best = candidate
                    }
                    continue
                }
                if (candidateAvc != bestAvc) {
                    if (candidateAvc) {
                        best = candidate
                    }
                    continue
                }
                if (candidate.bandwidth < best.bandwidth) {
                    best = candidate
                }
                continue
            }
            if (candidateAvc != bestAvc) {
                if (candidateAvc) {
                    best = candidate
                }
                continue
            }
            if (candidateShort != bestShort) {
                if (candidateShort > bestShort) {
                    best = candidate
                }
                continue
            }
            if (candidate.bandwidth > best.bandwidth) {
                best = candidate
            }
        }
        return best
    }

    private fun pickBestAudio(items: List<Track>): Track? {
        if (items.isEmpty()) {
            return null
        }
        var best = items.first()
        for (candidate in items.drop(1)) {
            val bestIsAac = best.codecs.startsWith("mp4a")
            val candidateIsAac = candidate.codecs.startsWith("mp4a")
            if (candidateIsAac != bestIsAac) {
                if (candidateIsAac) {
                    best = candidate
                }
                continue
            }
            if (candidate.bandwidth > best.bandwidth) {
                best = candidate
            }
        }
        return best
    }

    private fun shortDimension(
        width: Int,
        height: Int,
    ): Int =
        when {
            width > 0 && height > 0 -> minOf(width, height)
            height > 0 -> height
            else -> width
        }

    private fun classifyAdaptationSet(
        contentType: String,
        mimeType: String,
    ): String {
        val type = contentType.trim().lowercase()
        if (type == "video" || type == "audio") {
            return type
        }
        val mime = mimeType.trim().lowercase()
        return when {
            mime.startsWith("video/") -> "video"
            mime.startsWith("audio/") -> "audio"
            else -> ""
        }
    }

    private fun classifyByFilename(reference: String): String {
        val value = reference.lowercase()
        if ("audio" in value) {
            return "audio"
        }
        if (value.endsWith(".mp4") || ".mp4?" in value) {
            return "video"
        }
        return ""
    }

    private fun resolve(
        base: URI,
        reference: String,
    ): String? =
        try {
            base.resolve(URI(RedditHtml.unescape(reference))).toString()
        } catch (_: Exception) {
            null
        }

    private fun documentBuilderFactory(): DocumentBuilderFactory =
        DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }

    private fun Element.attribute(name: String): String = getAttribute(name).orEmpty()

    private fun Element.childText(tag: String): String = childElements(tag).firstOrNull()?.textContent?.trim().orEmpty()

    private fun Element.childElements(tag: String): List<Element> {
        val result = mutableListOf<Element>()
        val nodes = childNodes
        for (index in 0 until nodes.length) {
            val node = nodes.item(index)
            if (node is Element && node.tagName == tag) {
                result += node
            }
        }
        return result
    }

    private fun NodeList.elements(): List<Element> {
        val result = mutableListOf<Element>()
        for (index in 0 until length) {
            val node = item(index)
            if (node is Element) {
                result += node
            }
        }
        return result
    }
}
