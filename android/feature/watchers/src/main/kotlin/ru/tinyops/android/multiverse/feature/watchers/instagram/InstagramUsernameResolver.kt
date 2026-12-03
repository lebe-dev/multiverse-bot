package ru.tinyops.android.multiverse.feature.watchers.instagram

import ru.tinyops.android.multiverse.core.domain.StoryResolver
import ru.tinyops.android.multiverse.core.usecase.watch.WatchError

/** Extracts an Instagram profile name from a URL, handle, or bare username. */
internal object InstagramUsernameInput {
    private val profileUrl = Regex("""(?i)instagram\.com/([a-zA-Z0-9_.]+)/?$""")
    private val username = Regex("""^@?([a-zA-Z0-9_.]{1,30})$""")

    val reserved: Set<String> =
        setOf(
            "p",
            "reel",
            "reels",
            "tv",
            "stories",
            "explore",
            "accounts",
            "direct",
            "about",
        )

    fun extract(input: String): String {
        val value = input.trim().substringBefore('?')
        val fromUrl = profileUrl.find(value)?.groupValues?.get(1)
        if (!fromUrl.isNullOrEmpty()) return fromUrl
        return username.find(value)?.groupValues?.get(1).orEmpty()
    }
}

/** Validates Instagram profile input and rejects post and reserved paths. */
class InstagramUsernameResolver : StoryResolver {
    override suspend fun resolve(input: String): String {
        val username = InstagramUsernameInput.extract(input)
        if (username.isEmpty()) throw WatchError.UsernameNotFound()
        if (username.lowercase() in InstagramUsernameInput.reserved) throw WatchError.UsernameNotFound()
        return username
    }
}
